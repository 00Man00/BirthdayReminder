package com.manleo.niannian;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

public class BirthdayCalculatorTest {
    @Test
    public void solarBirthdayMovesToNextYear() {
        Person person = solar(8, 28);
        assertEquals(LocalDate.of(2026, 8, 28), BirthdayCalculator.nextOccurrence(person, LocalDate.of(2026, 8, 28)).date);
        assertEquals(LocalDate.of(2027, 8, 28), BirthdayCalculator.nextOccurrence(person, LocalDate.of(2026, 8, 29)).date);
    }

    @Test
    public void feb29PoliciesArePreserved() {
        Person person = solar(2, 29);
        person.feb29Policy = "feb_28";
        assertEquals(LocalDate.of(2023, 2, 28), BirthdayCalculator.nextOccurrence(person, LocalDate.of(2023, 1, 1)).date);
        person.feb29Policy = "mar_01";
        assertEquals(LocalDate.of(2023, 3, 1), BirthdayCalculator.nextOccurrence(person, LocalDate.of(2023, 1, 1)).date);
        person.feb29Policy = "leap_years_only";
        assertEquals(LocalDate.of(2024, 2, 29), BirthdayCalculator.nextOccurrence(person, LocalDate.of(2023, 1, 1)).date);
    }

    @Test
    public void lunarBirthdayConvertsOffline() {
        Person person = lunar(4, 1);
        assertEquals(LocalDate.of(2020, 4, 23), BirthdayCalculator.nextOccurrence(person, LocalDate.of(2020, 4, 1)).date);
    }

    @Test
    public void lunarShortMonthCanUseMonthEnd() {
        Person person = lunar(1, 30);
        person.shortMonthPolicy = "last_day";
        assertEquals(LocalDate.of(2023, 2, 19), BirthdayCalculator.nextOccurrence(person, LocalDate.of(2023, 1, 1)).date);
    }

    @Test
    public void nextUpcomingSkipsPausedPeopleAndComparesBothCalendars() {
        Person paused = solar(4, 21);
        paused.active = false;
        Person next = lunar(4, 1);
        Person invalid = solar(4, 31);
        LocalDate today = LocalDate.of(2020, 4, 21);
        BirthdayCalculator.Upcoming result = BirthdayCalculator.nextUpcoming(
                List.of(paused, invalid, solar(4, 26), next), today);
        assertEquals(next, result.person);
        assertEquals(LocalDate.of(2020, 4, 23), result.occurrence.date);
    }

    @Test
    public void monthViewOrdersBirthdaysAndSkipsDatesBeforeBirth() {
        Person solar = solar(4, 26);
        Person lunar = lunar(4, 1);
        Person notBornYet = solar(4, 2);
        notBornYet.birthYear = 2022;
        Person nextMonth = solar(5, 1);
        List<BirthdayCalculator.Upcoming> birthdays = BirthdayCalculator.inMonth(
                List.of(solar, nextMonth, notBornYet, lunar), YearMonth.of(2020, 4));
        assertEquals(2, birthdays.size());
        assertEquals(LocalDate.of(2020, 4, 23), birthdays.get(0).occurrence.date);
        assertEquals(LocalDate.of(2020, 4, 26), birthdays.get(1).occurrence.date);
    }

    @Test
    public void lunarBirthdayMovedToNewYearKeepsItsOriginalLunarAge() {
        Person person = lunar(12, 30);
        person.birthYear = 1990;
        person.shortMonthPolicy = "next_month_first";
        LocalDate newYear = LocalDate.of(2022, 2, 1);
        BirthdayCalculator.Upcoming birthday = BirthdayCalculator.inMonth(
                List.of(person), YearMonth.from(newYear)).get(0);
        assertEquals(newYear, birthday.occurrence.date);
        assertEquals(newYear, BirthdayCalculator.nextOccurrence(person, newYear).date);
        assertEquals(Integer.valueOf(31), birthday.ageAtBirthday());
    }

    @Test
    public void reminderDaysAreUniqueAndDescending() {
        assertEquals(List.of(7, 3, 0), Person.normalizeReminderDays(List.of(0, 7, 3, 7, -1, 61)));
    }

    private static Person solar(int month, int day) {
        Person person = new Person();
        person.calendarType = "solar";
        person.month = month;
        person.day = day;
        return person;
    }

    private static Person lunar(int month, int day) {
        Person person = new Person();
        person.calendarType = "lunar";
        person.month = month;
        person.day = day;
        return person;
    }
}
