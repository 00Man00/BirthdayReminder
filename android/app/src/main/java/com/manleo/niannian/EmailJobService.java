package com.manleo.niannian;

import android.app.job.JobParameters;
import android.app.job.JobService;

import java.time.LocalDate;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class EmailJobService extends JobService {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @Override
    public boolean onStartJob(JobParameters params) {
        executor.execute(() -> runJob(params));
        return true;
    }

    private void runJob(JobParameters params) {
        String personId = params.getExtras().getString(ReminderScheduler.EXTRA_PERSON_ID, "");
        String occurrenceDate = params.getExtras().getString(ReminderScheduler.EXTRA_OCCURRENCE_DATE, "");
        int leadDays = params.getExtras().getInt(ReminderScheduler.EXTRA_LEAD_DAYS, 0);
        try (BirthdayDatabase db = new BirthdayDatabase(this)) {
            Person person = db.getPerson(personId);
            AppSettings settings = db.getSettings();
            LocalDate birthday = LocalDate.parse(occurrenceDate);
            if (person == null || !person.active || !settings.emailEnabled || !person.reminderDays.contains(leadDays)
                    || ReminderPlan.occurrenceOn(person, birthday) == null || db.isBirthdayWished(personId, birthday)
                    || db.wasEmailSent(personId, occurrenceDate, leadDays)) {
                jobFinished(params, false);
                return;
            }
            try {
                String subject = leadDays == 0 ? "今天是" + person.name + "的生日" : person.name + "的生日还有 " + leadDays + " 天";
                String body = "念念提醒你：\n\n" + subject + "\n生日日期：" + birthday +
                        "\n关系：" + person.relationship + (person.notes.isBlank() ? "" : "\n备注：" + person.notes) + "\n\n此邮件由手机上的念念离线版自动发送。";
                SmtpClient.send(settings, new SecretStore(this).get("smtp_authorization_code"), subject, body);
                db.recordEmailResult(personId, occurrenceDate, leadDays, true, null);
                jobFinished(params, false);
            } catch (Exception error) {
                db.recordEmailResult(personId, occurrenceDate, leadDays, false, error.getMessage());
                jobFinished(params, true);
            }
        } catch (java.time.format.DateTimeParseException invalidDate) {
            jobFinished(params, false);
        }
    }

    @Override
    public boolean onStopJob(JobParameters params) { return true; }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }
}
