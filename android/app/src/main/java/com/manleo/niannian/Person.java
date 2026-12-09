package com.manleo.niannian;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class Person {
    String id = UUID.randomUUID().toString();
    String name = "";
    String relationship = "朋友";
    String groupId;
    String calendarType = "solar";
    int month = 1;
    int day = 1;
    Integer birthYear;
    boolean leapMonth;
    String leapMonthPolicy = "leap_if_exists_else_regular";
    String shortMonthPolicy = "last_day";
    String feb29Policy = "feb_28";
    List<Integer> reminderDays = new ArrayList<>(List.of(7, 0));
    String notes = "";
    boolean active = true;
    long createdAt = System.currentTimeMillis();
    long updatedAt = createdAt;

    Person copy() {
        Person value = new Person();
        value.id = id;
        value.name = name;
        value.relationship = relationship;
        value.groupId = groupId;
        value.calendarType = calendarType;
        value.month = month;
        value.day = day;
        value.birthYear = birthYear;
        value.leapMonth = leapMonth;
        value.leapMonthPolicy = leapMonthPolicy;
        value.shortMonthPolicy = shortMonthPolicy;
        value.feb29Policy = feb29Policy;
        value.reminderDays = new ArrayList<>(reminderDays);
        value.notes = notes;
        value.active = active;
        value.createdAt = createdAt;
        value.updatedAt = updatedAt;
        return value;
    }

    void validate() {
        name = name == null ? "" : name.trim();
        relationship = relationship == null ? "" : relationship.trim();
        notes = notes == null ? "" : notes.trim();
        if (name.isEmpty() || name.length() > 80) throw new IllegalArgumentException("姓名需为 1 到 80 个字符");
        if (relationship.length() > 80) throw new IllegalArgumentException("关系不能超过 80 个字符");
        if (!calendarType.equals("solar") && !calendarType.equals("lunar")) {
            throw new IllegalArgumentException("日历类型无效");
        }
        if (month < 1 || month > 12) throw new IllegalArgumentException("月份需为 1 到 12");
        int maximumDay = calendarType.equals("lunar") ? 30 : 31;
        if (day < 1 || day > maximumDay) throw new IllegalArgumentException("日期超出范围");
        if (birthYear != null && (birthYear < 1900 || birthYear > 2200)) {
            throw new IllegalArgumentException("出生年份需在 1900 到 2200 之间");
        }
        reminderDays = normalizeReminderDays(reminderDays);
        BirthdayCalculator.nextOccurrence(this, java.time.LocalDate.now());
    }

    String birthdayLabel() {
        if (calendarType.equals("solar")) return "公历 " + month + "月" + day + "日";
        String[] months = {"正月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "十一月", "十二月"};
        String[] days = {"初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十", "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十", "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"};
        return "农历 " + (leapMonth ? "闰" : "") + months[month - 1] + days[day - 1];
    }

    JSONObject toJson() throws JSONException {
        JSONObject value = new JSONObject();
        value.put("id", id);
        value.put("name", name);
        value.put("relationship", relationship);
        value.put("calendarType", calendarType);
        value.put("month", month);
        value.put("day", day);
        value.put("birthYear", birthYear == null ? JSONObject.NULL : birthYear);
        value.put("isLeapMonth", leapMonth);
        value.put("leapMonthPolicy", leapMonthPolicy);
        value.put("shortMonthPolicy", shortMonthPolicy);
        value.put("feb29Policy", feb29Policy);
        value.put("reminderDays", new JSONArray(reminderDays));
        value.put("notes", notes);
        value.put("active", active);
        value.put("createdAt", createdAt);
        value.put("updatedAt", updatedAt);
        return value;
    }

    static Person fromJson(JSONObject value) throws JSONException {
        Person person = new Person();
        person.id = value.optString("id", UUID.randomUUID().toString());
        person.name = value.getString("name");
        person.relationship = value.optString("relationship", "");
        person.calendarType = value.optString("calendarType", value.optString("calendar_type", "solar"));
        person.month = value.getInt("month");
        person.day = value.getInt("day");
        if (!value.isNull("birthYear")) person.birthYear = value.optInt("birthYear");
        else if (!value.isNull("birth_year")) person.birthYear = value.optInt("birth_year");
        person.leapMonth = value.optBoolean("isLeapMonth", value.optBoolean("is_leap_month", false));
        person.leapMonthPolicy = value.optString("leapMonthPolicy", value.optString("leap_month_policy", person.leapMonthPolicy));
        person.shortMonthPolicy = value.optString("shortMonthPolicy", value.optString("short_month_policy", person.shortMonthPolicy));
        person.feb29Policy = value.optString("feb29Policy", value.optString("feb29_policy", person.feb29Policy));
        JSONArray reminders = value.optJSONArray("reminderDays");
        if (reminders == null) reminders = value.optJSONArray("reminder_days");
        List<Integer> days = new ArrayList<>();
        if (reminders != null) for (int i = 0; i < reminders.length(); i++) days.add(reminders.optInt(i, -1));
        person.reminderDays = normalizeReminderDays(days);
        person.notes = value.optString("notes", "");
        person.active = value.optBoolean("active", true);
        person.createdAt = parseTimestamp(value.opt("createdAt"), System.currentTimeMillis());
        person.updatedAt = parseTimestamp(value.opt("updatedAt"), person.createdAt);
        person.validate();
        return person;
    }

    static List<Integer> normalizeReminderDays(List<Integer> input) {
        Set<Integer> unique = new LinkedHashSet<>();
        if (input != null) for (Integer day : input) if (day != null && day >= 0 && day <= 60) unique.add(day);
        if (unique.isEmpty()) unique.add(0);
        List<Integer> result = new ArrayList<>(unique);
        result.sort((a, b) -> Integer.compare(b, a));
        return result;
    }

    private static long parseTimestamp(Object value, long fallback) {
        if (value instanceof Number) return ((Number) value).longValue();
        if (value instanceof String) {
            try { return java.time.Instant.parse((String) value).toEpochMilli(); }
            catch (RuntimeException ignored) { }
        }
        return fallback;
    }
}
