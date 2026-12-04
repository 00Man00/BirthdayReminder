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
import android.os.SystemClock;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class ReminderScheduler {
    static final String EXTRA_PERSON_ID = "person_id";
    static final String EXTRA_OCCURRENCE_DATE = "occurrence_date";
    static final String EXTRA_LEAD_DAYS = "lead_days";
    static final String ACTION_REMIND = "com.manleo.niannian.BIRTHDAY_REMINDERS";
    static final String ACTION_TEST = "com.manleo.niannian.TEST_REMINDER";
    private static final Duration SNOOZE_GRACE = Duration.ofHours(24);

    private ReminderScheduler() { }

    static synchronized void scheduleAll(Context context) {
        try (BirthdayDatabase db = new BirthdayDatabase(context)) {
            scheduleNextAlarm(context, db);
        }
    }

    static ReminderPlan nextReminder(BirthdayDatabase db, AppSettings settings, Instant now) {
        return plans(db, settings, now).stream().min(Comparator.comparing(plan -> plan.triggerAt)).orElse(null);
    }

    private static List<ReminderPlan> plans(BirthdayDatabase db, AppSettings settings, Instant now) {
        List<ReminderPlan> result = new ArrayList<>();
        if (!settings.notificationsEnabled && !settings.emailEnabled) return result;

        LocalDate today = now.atZone(ReminderPlan.CHINA_ZONE).toLocalDate();
        Map<String, Person> activePeople = new HashMap<>();
        for (Person person : db.listPeople()) {
            if (!person.active) continue;
            activePeople.put(person.id, person);
            for (int leadDays : person.reminderDays) {
                try {
                    result.add(ReminderPlan.next(person, leadDays, settings.reminderHour, today,
                            birthday -> db.isBirthdayWished(person.id, birthday)
                                    || db.wasReminderDispatched(person.id, birthday, leadDays)));
                } catch (IllegalArgumentException ignored) {
                    // An invalid birthday must not delay reminders for other people.
                    break;
                }
            }
        }

        if (settings.notificationsEnabled) {
            for (BirthdayDatabase.Snooze snooze : db.listSnoozes()) {
                Person person = activePeople.get(snooze.personId());
                Instant trigger = Instant.ofEpochMilli(snooze.triggerAt());
                if (person != null && !trigger.isBefore(now.minus(SNOOZE_GRACE))
                        && ReminderPlan.occurrenceOn(person, snooze.birthday()) != null) {
                    result.add(new ReminderPlan(person, snooze.birthday(), null, trigger));
                }
            }
        }
        return result;
    }

    static synchronized void dispatchDue(Context context) {
        try (BirthdayDatabase db = new BirthdayDatabase(context)) {
            try {
                Instant now = Instant.now();
                AppSettings settings = db.getSettings();
                for (ReminderPlan plan : plans(db, settings, now)) {
                    if (plan.triggerAt.isAfter(now) || db.isBirthdayWished(plan.person.id, plan.birthday)) continue;
                    if (plan.leadDays == null) {
                        BirthdayDatabase.Snooze snooze = new BirthdayDatabase.Snooze(
                                plan.person.id, plan.birthday, plan.triggerAt.toEpochMilli());
                        if (db.clearSnooze(snooze)) ReminderReceiver.showBirthdayNotification(context, plan);
                    } else if (db.claimReminder(plan, now.toEpochMilli())) {
                        if (settings.notificationsEnabled) ReminderReceiver.showBirthdayNotification(context, plan);
                        if (settings.emailEnabled) scheduleEmail(context, plan.person.id, plan.birthday.toString(), plan.leadDays);
                    }
                }
            } finally { scheduleNextAlarm(context, db); }
        }
    }

    private static void scheduleNextAlarm(Context context, BirthdayDatabase db) {
        Instant now = Instant.now();
        ReminderPlan next = nextReminder(db, db.getSettings(), now);
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        PendingIntent pending = alarmIntent(context, ACTION_REMIND);
        // This one alarm is replaced whenever a birthday or its settings change.
        if (next == null) alarms.cancel(pending);
        else setAlarm(alarms, AlarmManager.RTC_WAKEUP, Math.max(next.triggerAt.toEpochMilli(), now.toEpochMilli()), pending);
    }

    static void scheduleTest(Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        setAlarm(alarms, AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 60_000,
                alarmIntent(context, ACTION_TEST));
    }

    static boolean canScheduleExact(Context context) {
        return canScheduleExact(context.getSystemService(AlarmManager.class));
    }

    private static boolean canScheduleExact(AlarmManager alarms) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms();
    }

    private static PendingIntent alarmIntent(Context context, String action) {
        Intent intent = new Intent(context, ReminderReceiver.class).setAction(action);
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }

    private static void setAlarm(AlarmManager alarms, int type, long trigger, PendingIntent pending) {
        if (canScheduleExact(alarms)) {
            try {
                alarms.setExactAndAllowWhileIdle(type, trigger, pending);
                return;
            } catch (SecurityException ignored) {
                // The user can revoke the permission between the check and scheduling.
            }
        }
        alarms.setAndAllowWhileIdle(type, trigger, pending);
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
