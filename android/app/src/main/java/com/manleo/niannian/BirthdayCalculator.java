package com.manleo.niannian;

import com.nlf.calendar.Lunar;
import com.nlf.calendar.LunarMonth;
import com.nlf.calendar.LunarYear;
import com.nlf.calendar.Solar;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

final class BirthdayCalculator {
    static final class Occurrence {
        final LocalDate date;
        final int sourceYear;
        final boolean adjusted;

        Occurrence(LocalDate date, int sourceYear, boolean adjusted) {
            this.date = date;
            this.sourceYear = sourceYear;
            this.adjusted = adjusted;
        }

        long daysFrom(LocalDate from) {
            return ChronoUnit.DAYS.between(from, date);
        }
    }

    private BirthdayCalculator() { }

    static Occurrence nextOccurrence(Person person, LocalDate onOrAfter) {
        if (person.calendarType.equals("solar")) return nextSolar(person, onOrAfter);
        return nextLunar(person, onOrAfter);
    }

    private static Occurrence nextSolar(Person person, LocalDate from) {
        for (int year = from.getYear(); year <= from.getYear() + 12; year++) {
            int month = person.month;
            int day = person.day;
            boolean adjusted = false;
            if (month == 2 && day == 29 && !java.time.Year.isLeap(year)) {
                if (person.feb29Policy.equals("leap_years_only")) continue;
                adjusted = true;
                if (person.feb29Policy.equals("mar_01")) { month = 3; day = 1; }
                else day = 28;
            }
            try {
                LocalDate date = LocalDate.of(year, month, day);
                if (!date.isBefore(from)) return new Occurrence(date, year, adjusted);
            } catch (java.time.DateTimeException error) {
                throw new IllegalArgumentException("公历日期无效", error);
            }
        }
        throw new IllegalArgumentException("无法计算下一次公历生日");
    }

    private static Occurrence nextLunar(Person person, LocalDate from) {
        Solar start = Solar.fromYmd(from.getYear(), from.getMonthValue(), from.getDayOfMonth());
        int firstLunarYear = start.getLunar().getYear();
        for (int lunarYear = firstLunarYear; lunarYear <= firstLunarYear + 40; lunarYear++) {
            int month = person.month;
            if (person.leapMonth) {
                boolean matchingLeapMonth = LunarYear.fromYear(lunarYear).getLeapMonth() == person.month;
                if (person.leapMonthPolicy.equals("regular_every_year")) month = person.month;
                else if (matchingLeapMonth) month = -person.month;
                else if (person.leapMonthPolicy.equals("same_leap_month_only")) continue;
            }
            try {
                LunarMonth lunarMonth = LunarMonth.fromYm(lunarYear, month);
                int day = person.day;
                boolean adjusted = false;
                if (day > lunarMonth.getDayCount()) {
                    if (person.shortMonthPolicy.equals("skip_year")) continue;
                    adjusted = true;
                    if (person.shortMonthPolicy.equals("next_month_first")) {
                        Solar solar = Lunar.fromYmd(lunarYear, month, lunarMonth.getDayCount()).getSolar().next(1);
                        LocalDate date = LocalDate.of(solar.getYear(), solar.getMonth(), solar.getDay());
                        if (!date.isBefore(from)) return new Occurrence(date, lunarYear, true);
                        continue;
                    }
                    day = lunarMonth.getDayCount();
                }
                Solar solar = Lunar.fromYmd(lunarYear, month, day).getSolar();
                LocalDate date = LocalDate.of(solar.getYear(), solar.getMonth(), solar.getDay());
                if (!date.isBefore(from)) return new Occurrence(date, lunarYear, adjusted);
            } catch (RuntimeException error) {
                if (person.birthYear != null && lunarYear == person.birthYear) {
                    throw new IllegalArgumentException("该出生年份中不存在这个农历日期或闰月", error);
                }
            }
        }
        throw new IllegalArgumentException("无法计算下一次农历生日");
    }
}
