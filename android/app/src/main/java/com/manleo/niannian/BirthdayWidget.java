package com.manleo.niannian;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class BirthdayWidget extends AppWidgetProvider {
    private static final String REFRESH = "com.manleo.niannian.action.REFRESH_BIRTHDAY_WIDGET";
    static final ZoneId CHINA_ZONE = ZoneId.of("Asia/Shanghai");
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    static void requestRefresh(Context context) {
        if (AppWidgetManager.getInstance(context).getAppWidgetIds(provider(context)).length > 0) {
            context.sendBroadcast(new Intent(context, BirthdayWidget.class).setAction(REFRESH));
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (REFRESH.equals(intent.getAction())) {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            onUpdate(context, manager, manager.getAppWidgetIds(provider(context)));
            return;
        }
        super.onReceive(context, intent);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        if (ids.length == 0) return;
        PendingResult pending = goAsync();
        Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            try {
                updateWidgets(app, manager, ids);
            } catch (RuntimeException error) {
                Log.w("BirthdayWidget", "Could not refresh birthday widget", error);
            } finally {
                pending.finish();
            }
        });
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        onUpdate(context, manager, new int[]{id});
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        PendingResult pending = goAsync();
        Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            try {
                for (int id : ids) WidgetBackground.remove(app, id);
            } finally {
                pending.finish();
            }
        });
    }

    static void runInBackground(Runnable task) {
        WORKER.execute(task);
    }

    static void updateWidgets(Context context, AppWidgetManager manager, int[] ids) {
        try (BirthdayDatabase database = new BirthdayDatabase(context)) {
            LocalDate today = LocalDate.now(CHINA_ZONE);
            BirthdayCalculator.Upcoming next = BirthdayCalculator.nextUpcoming(database.listPeople(), today);
            Intent open = new Intent(context, MainActivity.class)
                    .setAction(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent openApp = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE);
            for (int id : ids) {
                LayoutSize size = layoutSize(context, manager.getAppWidgetOptions(id));
                Bitmap photo = WidgetBackground.forWidget(context, id, size.widthDp, size.heightDp);
                RemoteViews views = buildViews(context, next, today, size, photo);
                views.setOnClickPendingIntent(R.id.widget_card, openApp);
                manager.updateAppWidget(id, views);
            }
        }
    }

    static RemoteViews buildViews(Context context, BirthdayCalculator.Upcoming next, LocalDate today, LayoutSize size, Bitmap photo) {
        boolean compact = size.compact;
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.birthday_widget);
        views.setViewVisibility(R.id.widget_label, compact ? View.GONE : View.VISIBLE);
        views.setViewVisibility(R.id.widget_mark, compact ? View.GONE : View.VISIBLE);
        views.setTextViewTextSize(R.id.widget_countdown, TypedValue.COMPLEX_UNIT_SP, compact ? 17 : 24);
        boolean hasPhoto = photo != null;
        views.setImageViewBitmap(R.id.widget_photo, photo);
        views.setViewVisibility(R.id.widget_photo, hasPhoto ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_shade, hasPhoto ? View.VISIBLE : View.GONE);
        views.setTextColor(R.id.widget_label, hasPhoto ? Color.WHITE : context.getColor(R.color.amber));
        views.setTextColor(R.id.widget_countdown, hasPhoto ? Color.WHITE : context.getColor(R.color.on_brand));
        views.setTextColor(R.id.widget_detail, hasPhoto ? Color.WHITE : context.getColor(R.color.on_brand_muted));
        if (next != null) {
            LocalDate date = next.occurrence.date;
            long days = next.occurrence.daysFrom(today);
            views.setTextViewText(R.id.widget_countdown, days == 0
                    ? context.getString(R.string.widget_today)
                    : context.getString(R.string.widget_days_left, days));
            views.setTextViewText(R.id.widget_detail, context.getString(R.string.widget_person_and_date,
                    date.getMonthValue(), date.getDayOfMonth(), next.person.name));
        } else {
            views.setTextViewText(R.id.widget_countdown, context.getString(R.string.widget_empty));
            views.setTextViewText(R.id.widget_detail, context.getString(R.string.widget_open));
        }
        return views;
    }

    static LayoutSize layoutSize(Context context, Bundle options) {
        int width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
        boolean compact = height < 78;
        // The launcher may report different bounds for portrait and landscape.
        if (context.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            width = Math.max(width, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH));
        } else {
            height = Math.max(height, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT));
        }
        return new LayoutSize(width > 0 ? width : 100, height > 0 ? height : 42, compact);
    }

    static final class LayoutSize {
        final int widthDp;
        final int heightDp;
        final boolean compact;

        LayoutSize(int widthDp, int heightDp, boolean compact) {
            this.widthDp = widthDp;
            this.heightDp = heightDp;
            this.compact = compact;
        }
    }

    private static ComponentName provider(Context context) {
        return new ComponentName(context, BirthdayWidget.class);
    }
}
