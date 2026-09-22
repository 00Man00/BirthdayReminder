package com.manleo.niannian;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import java.time.LocalDate;

public final class ReminderReceiver extends BroadcastReceiver {
    private static final String CHANNEL_ID = "birthday-reminders";

    @Override
    public void onReceive(Context context, Intent intent) {
        String personId = intent.getStringExtra(ReminderScheduler.EXTRA_PERSON_ID);
        String occurrenceDate = intent.getStringExtra(ReminderScheduler.EXTRA_OCCURRENCE_DATE);
        int leadDays = intent.getIntExtra(ReminderScheduler.EXTRA_LEAD_DAYS, 0);
        if (personId == null || occurrenceDate == null) return;
        BirthdayDatabase db = new BirthdayDatabase(context);
        Person person = db.getPerson(personId);
        AppSettings settings = db.getSettings();
        if (person == null || !person.active) return;
        String message = leadDays == 0
                ? "今天是" + person.name + "的生日"
                : person.name + "的生日还有 " + leadDays + " 天（" + LocalDate.parse(occurrenceDate) + "）";
        if (settings.notificationsEnabled) showNotification(context, person, occurrenceDate, leadDays, message);
        if (settings.emailEnabled && !db.wasEmailSent(personId, occurrenceDate, leadDays)) {
            ReminderScheduler.scheduleEmail(context, personId, occurrenceDate, leadDays);
        }
        ReminderScheduler.scheduleAll(context);
    }

    static void showNotification(Context context, Person person, String occurrenceDate, int leadDays, String message) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID, "生日提醒", NotificationManager.IMPORTANCE_HIGH));
        }
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        PendingIntent open = PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        android.app.Notification notification = new android.app.Notification.Builder(context, Build.VERSION.SDK_INT >= 26 ? CHANNEL_ID : null)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("念念 · 生日提醒")
                .setContentText(message)
                .setStyle(new android.app.Notification.BigTextStyle().bigText(message))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        manager.notify(ReminderScheduler.requestCode(person.id, occurrenceDate, leadDays), notification);
    }
}
