package com.manleo.niannian;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.DialogInterface;
import android.widget.Button;

import java.time.LocalDate;
import java.time.ZoneId;

final class GiftDateField {
    final Button button;
    private LocalDate date;

    GiftDateField(Activity activity, LocalDate initial) {
        date = initial;
        button = NiannianUi.button(activity, label(), false);
        button.setContentDescription("实际送礼日期（可选）");
        button.setOnClickListener(view -> {
            LocalDate start = date == null ? LocalDate.now(ReminderPlan.CHINA_ZONE) : date;
            DatePickerDialog dialog = new DatePickerDialog(activity, (picker, year, month, day) ->
                    setDate(LocalDate.of(year, month + 1, day)), start.getYear(), start.getMonthValue() - 1, start.getDayOfMonth());
            ZoneId zone = ZoneId.systemDefault();
            dialog.getDatePicker().setMinDate(LocalDate.of(BirthdayGift.MIN_YEAR, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli());
            dialog.getDatePicker().setMaxDate(LocalDate.of(BirthdayGift.MAX_YEAR, 12, 31).atStartOfDay(zone).toInstant().toEpochMilli());
            if (date != null) dialog.setButton(DialogInterface.BUTTON_NEUTRAL, "清除日期", (ignored, which) -> setDate(null));
            dialog.show();
        });
    }

    LocalDate date() { return date; }

    private void setDate(LocalDate date) {
        this.date = date;
        button.setText(label());
    }

    private String label() { return date == null ? "选择实际送礼日期（可选）" : date.toString(); }
}
