package com.manleo.niannian;

import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class ReminderPlanTest {
    @Test
    public void retainsTodaysPendingReminderAtConfiguredChinaTime() {
        LocalDate today = LocalDate.of(2026, 12, 4);
        ReminderPlan plan = ReminderPlan.next(solarBirthday(12, 11), 7, 9, today, date -> false);
        assertEquals(LocalDate.of(2026, 12, 11), plan.birthday);
        assertEquals(Instant.parse("2026-12-04T01:00:00Z"), plan.triggerAt);
    }

    @Test
    public void skipsAHandledOccurrenceAndKeepsFollowingYear() {
        LocalDate today = LocalDate.of(2026, 12, 4);
        Set<LocalDate> handled = Set.of(today);
        ReminderPlan plan = ReminderPlan.next(solarBirthday(12, 4), 0, 9, today, handled::contains);
        assertEquals(LocalDate.of(2027, 12, 4), plan.birthday);
    }

    @Test
    public void findsNextYearAfterAnAdvanceReminderDateHasPassed() {
        LocalDate today = LocalDate.of(2026, 12, 5);
        ReminderPlan plan = ReminderPlan.next(solarBirthday(12, 11), 7, 9, today, date -> false);
        assertEquals(LocalDate.of(2027, 12, 11), plan.birthday);
    }

    @Test
    public void onlyAcceptsActualOccurrenceDatesForExistingNotifications() {
        Person person = solarBirthday(2, 29);
        person.feb29Policy = "mar_01";
        assertNotNull(ReminderPlan.occurrenceOn(person, LocalDate.of(2027, 3, 1)));
        assertNull(ReminderPlan.occurrenceOn(person, LocalDate.of(2027, 2, 28)));
        assertNotNull(ReminderPlan.occurrenceOn(person, LocalDate.of(2028, 2, 29)));
    }

    private Person solarBirthday(int month, int day) {
        Person person = new Person();
        person.month = month;
        person.day = day;
        return person;
    }
}
