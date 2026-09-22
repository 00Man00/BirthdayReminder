package com.manleo.niannian;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.LocalDate;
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
