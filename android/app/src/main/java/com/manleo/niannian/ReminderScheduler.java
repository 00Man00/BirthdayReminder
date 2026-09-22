package com.manleo.niannian;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PersistableBundle;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

final class ReminderScheduler {
    static final String EXTRA_PERSON_ID = "person_id";
    static final String EXTRA_OCCURRENCE_DATE = "occurrence_date";
    static final String EXTRA_LEAD_DAYS = "lead_days";
    private static final ZoneId CHINA_ZONE = ZoneId.of("Asia/Shanghai");

    private ReminderScheduler() { }

    static void scheduleAll(Context context) {
        BirthdayDatabase db = new BirthdayDatabase(context);
        AppSettings settings = db.getSettings();
        List<Person> people = db.listPeople();
        LocalDate today = LocalDate.now(CHINA_ZONE);
        for (Person person : people) {
            if (!person.active) continue;
            for (int leadDays : person.reminderDays) scheduleNext(context, person, leadDays, settings.reminderHour, today);
        }
    }

    private static void scheduleNext(Context context, Person person, int leadDays, int hour, LocalDate today) {
        BirthdayCalculator.Occurrence occurrence = BirthdayCalculator.nextOccurrence(person, today);
        LocalDate reminderDate = occurrence.date.minusDays(leadDays);
        long trigger = LocalDateTime.of(reminderDate, java.time.LocalTime.of(hour, 0)).atZone(CHINA_ZONE).toInstant().toEpochMilli();
        if (trigger <= System.currentTimeMillis()) {
            occurrence = BirthdayCalculator.nextOccurrence(person, occurrence.date.plusDays(1));
            reminderDate = occurrence.date.minusDays(leadDays);
            trigger = LocalDateTime.of(reminderDate, java.time.LocalTime.of(hour, 0)).atZone(CHINA_ZONE).toInstant().toEpochMilli();
        }
        Intent intent = new Intent(context, ReminderReceiver.class)
                .setAction("com.manleo.niannian.REMIND")
                .putExtra(EXTRA_PERSON_ID, person.id)
                .putExtra(EXTRA_OCCURRENCE_DATE, occurrence.date.toString())
                .putExtra(EXTRA_LEAD_DAYS, leadDays);
        PendingIntent pending = PendingIntent.getBroadcast(context, requestCode(person.id, occurrence.date.toString(), leadDays), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending);
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending);
        }
    }

    static void scheduleEmail(Context context, String personId, String occurrenceDate, int leadDays) {
        PersistableBundle extras = new PersistableBundle();
        extras.putString(EXTRA_PERSON_ID, personId);
        extras.putString(EXTRA_OCCURRENCE_DATE, occurrenceDate);
        extras.putInt(EXTRA_LEAD_DAYS, leadDays);
        JobInfo job = new JobInfo.Builder(requestCode(personId, occurrenceDate, leadDays),
                new ComponentName(context, EmailJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(15 * 60 * 1000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .setExtras(extras)
                .build();
        ((JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE)).schedule(job);
    }

    static int requestCode(String personId, String date, int leadDays) {
        return Objects.hash(personId, date, leadDays) & 0x7fffffff;
    }
}

