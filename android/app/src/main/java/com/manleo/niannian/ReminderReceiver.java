package com.manleo.niannian;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.service.notification.StatusBarNotification;

import java.time.LocalDate;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ReminderReceiver extends BroadcastReceiver {
    static final String CHANNEL_ID = "birthday-reminders";
    static final String ACTION_OPEN_BIRTHDAY = "com.manleo.niannian.OPEN_BIRTHDAY";
    static final String ACTION_OPEN_REMINDER_SETTINGS = "com.manleo.niannian.OPEN_REMINDER_SETTINGS";
    private static final int TEST_NOTIFICATION_ID = 1;
    private static final int SNOOZE_NOTIFICATION_ID = -1;
    private static final ExecutorService DISPATCH = Executors.newSingleThreadExecutor();

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ReminderScheduler.ACTION_TEST.equals(intent.getAction())) {
            Intent open = openActivity(context, ACTION_OPEN_REMINDER_SETTINGS);
            post(context, null, TEST_NOTIFICATION_ID, "念念 · 测试提醒", "你的手机已显示念念的测试通知。", open);
        } else if (ReminderScheduler.ACTION_REMIND.equals(intent.getAction())) {
            PendingResult pending = goAsync();
            Context app = context.getApplicationContext();
            DISPATCH.execute(() -> {
                try { ReminderScheduler.dispatchDue(app); }
                finally { pending.finish(); }
            });
        }
    }

    static boolean canPostNotifications(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = birthdayChannel(manager);
        return manager.areNotificationsEnabled() && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static void showBirthdayNotification(Context context, ReminderPlan plan) {
        String tag = birthdayTag(plan.person.id, plan.birthday);
        Intent open = openActivity(context, ACTION_OPEN_BIRTHDAY)
                .setData(Uri.parse(tag))
                .putExtra(ReminderScheduler.EXTRA_PERSON_ID, plan.person.id)
                .putExtra(ReminderScheduler.EXTRA_OCCURRENCE_DATE, plan.birthday.toString());
        int id = plan.leadDays == null ? SNOOZE_NOTIFICATION_ID : plan.leadDays;
        String message;
        if (plan.leadDays == null) {
            message = "提醒你给" + plan.person.name + "送上生日祝福";
        } else if (plan.leadDays == 0) {
            message = "今天是" + plan.person.name + "的生日";
        } else {
            message = plan.person.name + "的生日还有 " + plan.leadDays + " 天（" + plan.birthday + "）";
        }
        post(context, tag, id, "念念 · 生日提醒", message, open);
    }

    static void clearBirthdayNotifications(Context context, String personId, LocalDate birthday) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        String tag = birthdayTag(personId, birthday);
        for (StatusBarNotification notification : manager.getActiveNotifications()) {
            if (tag.equals(notification.getTag())) manager.cancel(tag, notification.getId());
        }
    }

    private static NotificationChannel birthdayChannel(NotificationManager manager) {
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL_ID);
        if (channel == null) {
            channel = new NotificationChannel(CHANNEL_ID, "生日提醒", NotificationManager.IMPORTANCE_HIGH);
            manager.createNotificationChannel(channel);
        }
        return channel;
    }

    private static String birthdayTag(String personId, LocalDate birthday) {
        return new Uri.Builder().scheme("niannian").authority("birthday")
                .appendPath(personId).appendPath(birthday.toString()).build().toString();
    }

    private static Intent openActivity(Context context, String action) {
        return new Intent(context, MainActivity.class).setAction(action)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    private static void post(Context context, String tag, int id, String title, String message, Intent open) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;
        if (!canPostNotifications(context)) return;
        PendingIntent tap = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(new Notification.BigTextStyle().bigText(message))
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build();
        context.getSystemService(NotificationManager.class).notify(tag, id, notification);
    }
}
