package com.manleo.niannian;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

final class BirthdayMonthView extends LinearLayout {
    private static final String[] WEEK = {"一", "二", "三", "四", "五", "六", "日"};
    private static final YearMonth FIRST_MONTH = YearMonth.of(1900, 1);
    private static final YearMonth LAST_MONTH = YearMonth.of(2200, 12);
    private final LocalDate today;
    private final List<Person> people;
    private final Consumer<BirthdayCalculator.Upcoming> onShowBirthday;
    private final TextView heading;
    private final Button previous;
    private final Button next;
    private final LinearLayout grid;
    private final LinearLayout agenda;
    private YearMonth month;
    private LocalDate selectedDay;
    private List<BirthdayCalculator.Upcoming> birthdays;
    private final Map<LocalDate, Integer> birthdaysByDay = new HashMap<>();

    BirthdayMonthView(Context context, List<Person> people, LocalDate today,
                      Consumer<BirthdayCalculator.Upcoming> onShowBirthday) {
        super(context);
        this.today = today;
        this.people = people;
        this.onShowBirthday = onShowBirthday;
        setOrientation(VERTICAL);
        setPadding(dp(16), dp(10), dp(16), dp(12));

        LinearLayout navigation = new LinearLayout(context);
        navigation.setGravity(Gravity.CENTER_VERTICAL);
        navigation.setPadding(dp(4), dp(3), dp(4), dp(3));
        navigation.setBackground(NiannianUi.shape(context, context.getColor(R.color.surface), 20, 0));
        previous = control("‹", "上个月");
        previous.setOnClickListener(view -> showMonth(month.minusMonths(1)));
        navigation.addView(previous, new LayoutParams(dp(48), dp(48)));
        heading = label("", 18, R.color.ink);
        heading.setGravity(Gravity.CENTER);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        navigation.addView(heading, new LayoutParams(0, dp(48), 1));
        next = control("›", "下个月");
        next.setOnClickListener(view -> showMonth(month.plusMonths(1)));
        navigation.addView(next, new LayoutParams(dp(48), dp(48)));
        addView(navigation, wide());

        LinearLayout week = new LinearLayout(context);
        week.setPadding(0, dp(8), 0, 0);
        for (String day : WEEK) {
            TextView dayName = label(day, 12, R.color.muted);
            dayName.setGravity(Gravity.CENTER);
            week.addView(dayName, new LayoutParams(0, dp(28), 1));
        }
        addView(week, wide());
        grid = new LinearLayout(context);
        grid.setOrientation(VERTICAL);
        addView(grid, wide());
        agenda = new LinearLayout(context);
        agenda.setOrientation(VERTICAL);
        agenda.setPadding(0, dp(16), 0, 0);
        addView(agenda, wide());
        showMonth(YearMonth.from(today));
    }

    private void showMonth(YearMonth newMonth) {
        if (newMonth.isBefore(FIRST_MONTH) || newMonth.isAfter(LAST_MONTH)) return;
        month = newMonth;
        selectedDay = null;
        previous.setEnabled(month.isAfter(FIRST_MONTH));
        next.setEnabled(month.isBefore(LAST_MONTH));
        heading.setText(month.getYear() + " 年 " + month.getMonthValue() + " 月");
        birthdays = BirthdayCalculator.inMonth(people, month);
        birthdaysByDay.clear();
        for (BirthdayCalculator.Upcoming birthday : birthdays) {
            birthdaysByDay.merge(birthday.occurrence.date, 1, Integer::sum);
        }
        renderDates();
        renderAgenda();
    }

    private void renderDates() {
        grid.removeAllViews();
        int offset = month.atDay(1).getDayOfWeek().getValue() - 1;
        int cells = offset + month.lengthOfMonth();
        for (int start = 0; start < cells; start += 7) {
            LinearLayout row = new LinearLayout(getContext());
            for (int column = 0; column < 7; column++) {
                int day = start + column - offset + 1;
                View cell = day > 0 && day <= month.lengthOfMonth()
                        ? dateCell(month.atDay(day)) : new View(getContext());
                LayoutParams slot = new LayoutParams(0, dp(43), 1);
                slot.setMargins(dp(2), dp(2), dp(2), dp(2));
                row.addView(cell, slot);
            }
            grid.addView(row, wide());
        }
    }

    private View dateCell(LocalDate date) {
        int count = birthdaysByDay.getOrDefault(date, 0);
        boolean selected = date.equals(selectedDay);
        boolean isToday = date.equals(today);
        LinearLayout day = new LinearLayout(getContext());
        day.setOrientation(VERTICAL);
        day.setGravity(Gravity.CENTER);
        day.setSelected(selected);
        int foreground = selected ? R.color.on_brand : count > 0 ? R.color.brand : R.color.ink;
        TextView number = label(String.valueOf(date.getDayOfMonth()), 14, foreground);
        number.setIncludeFontPadding(false);
        number.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (selected || isToday || count > 0) number.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        day.addView(number, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (count > 0) {
            View dot = new View(getContext());
            dot.setBackground(NiannianUi.shape(getContext(), getContext().getColor(foreground), 3, 0));
            LayoutParams marker = new LayoutParams(dp(5), dp(5));
            marker.topMargin = dp(3);
            day.addView(dot, marker);
        }
        int background = selected ? R.color.primary_fill : count > 0 ? R.color.brand_gentle : R.color.paper;
        day.setBackground(NiannianUi.pressable(getContext(), getContext().getColor(background), 13,
                isToday && !selected ? getContext().getColor(R.color.brand) : 0, selected));
        day.setContentDescription(date.getMonthValue() + "月" + date.getDayOfMonth() + "日，"
                + (count == 0 ? "没有生日" : count + " 个生日"));
        day.setFocusable(true);
        day.setOnClickListener(view -> {
            selectedDay = selected ? null : date;
            renderDates();
            renderAgenda();
        });
        return day;
    }

    private void renderAgenda() {
        agenda.removeAllViews();
        String title = selectedDay == null
                ? "本月生日"
                : selectedDay.getMonthValue() + "月" + selectedDay.getDayOfMonth() + "日的生日";
        TextView titleView = label(title, 15, R.color.ink);
        titleView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (selectedDay == null) {
            agenda.addView(titleView, wide());
        } else {
            LinearLayout header = new LinearLayout(getContext());
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.addView(titleView, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            Button clear = control("查看整月", "查看整月");
            clear.setTextSize(12);
            clear.setOnClickListener(view -> {
                selectedDay = null;
                renderDates();
                renderAgenda();
            });
            header.addView(clear, new LayoutParams(dp(90), dp(42)));
            agenda.addView(header, wide());
        }
        boolean hasRows = false;
        for (BirthdayCalculator.Upcoming birthday : birthdays) {
            LocalDate date = birthday.occurrence.date;
            if (selectedDay != null && !selectedDay.equals(date)) continue;
            hasRows = true;
            String caption = date.getMonthValue() + "月" + date.getDayOfMonth() + "日  ·  " + birthday.person.name;
            if (!birthday.person.active) caption += "  ·  已暂停";
            Button row = NiannianUi.button(getContext(), caption, false);
            row.setContentDescription(caption + "，查看生日详情");
            row.setTextSize(14);
            row.setBackground(NiannianUi.pressable(getContext(), getContext().getColor(R.color.card),
                    16, getContext().getColor(R.color.line), false));
            row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setOnClickListener(view -> onShowBirthday.accept(birthday));
            LayoutParams params = wide();
            params.topMargin = dp(6);
            agenda.addView(row, params);
        }
        if (!hasRows) {
            TextView empty = label(selectedDay == null ? "这个月没有生日记录" : "这一天没有生日记录", 13, R.color.muted);
            empty.setPadding(0, dp(10), 0, dp(6));
            agenda.addView(empty, wide());
        }
    }

    private Button control(String value, String description) {
        Button button = NiannianUi.button(getContext(), value, false);
        button.setTextSize(23);
        button.setPadding(0, 0, 0, 0);
        button.setContentDescription(description);
        return button;
    }

    private TextView label(String value, int size, int color) {
        TextView text = new TextView(getContext());
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(getContext().getColor(color));
        return text;
    }

    private LayoutParams wide() {
        return new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
