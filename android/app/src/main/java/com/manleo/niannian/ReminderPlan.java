package com.manleo.niannian;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.function.Predicate;

final class ReminderPlan {
    static final ZoneId CHINA_ZONE = ZoneId.of("Asia/Shanghai");

    final Person person;
    final LocalDate birthday;
    final Integer leadDays;
    final Instant triggerAt;

    ReminderPlan(Person person, LocalDate birthday, Integer leadDays, Instant triggerAt) {
        this.person = person;
        this.birthday = birthday;
        this.leadDays = leadDays;
        this.triggerAt = triggerAt;
    }

    static ReminderPlan next(Person person, int leadDays, int hour, LocalDate today,
                             Predicate<LocalDate> alreadyHandled) {
        LocalDate from = today.plusDays(leadDays);
        while (true) {
            LocalDate birthday = BirthdayCalculator.nextOccurrence(person, from).date;
            if (!alreadyHandled.test(birthday)) {
                Instant trigger = birthday.minusDays(leadDays).atTime(hour, 0).atZone(CHINA_ZONE).toInstant();
                return new ReminderPlan(person, birthday, leadDays, trigger);
            }
            from = birthday.plusDays(1);
        }
    }

    static BirthdayCalculator.Occurrence occurrenceOn(Person person, LocalDate birthday) {
        try {
            BirthdayCalculator.Occurrence occurrence = BirthdayCalculator.nextOccurrence(person, birthday);
            return occurrence.date.equals(birthday) ? occurrence : null;
        } catch (IllegalArgumentException error) {
            return null;
        }
    }
}
