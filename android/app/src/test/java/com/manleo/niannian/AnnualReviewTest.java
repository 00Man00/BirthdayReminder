package com.manleo.niannian;

import org.junit.Test;

import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AnnualReviewTest {
    @Test
    public void emptyYearHasNoInventedAmountsOrHistory() {
        AnnualReview.Data data = new AnnualReview.Data(List.of(), Map.of(), Map.of());
        assertEquals(List.of(2026), data.years(2026));
        AnnualReview.Year year = data.forYear(2026);
        assertTrue(year.isEmpty());
        assertEquals(12, year.months().size());
        assertEquals("暂无金额", year.totals().money());
        assertEquals(0, year.totals().missingPrice());
    }

    @Test
    public void civilDeliveryDateWinsAndTimestampsNeverFillMissingMonths() {
        AnnualReview.Entry wrappedBirthday = entry("wrapped", "p1", "甲", "family", "家人",
                2027, "2026-12-31", 12990L);
        AnnualReview.Entry earlyBirthday = entry("early", "p1", "甲", "family", "家人",
                2025, "2026-01-01", 0L);
        AnnualReview.Entry unknownDate = entry("unknown", "p2", "乙", null, null, 2026, null, null);
        AnnualReview.Entry actualOtherYear = entry("other", "p2", "乙", null, null, 2026, "2025-06-04", 100L);
        AnnualReview.Data data = new AnnualReview.Data(List.of(wrappedBirthday, earlyBirthday, unknownDate, actualOtherYear),
                Map.of(2026, 4, 2024, 1), Map.of(2026, 3, 2023, 1));
        AnnualReview.Year year = data.forYear(2026);

        assertEquals(List.of(2028, 2026, 2025, 2024, 2023), data.years(2028));
        assertEquals(3, year.totals().count());
        assertEquals(1, year.totals().missingPrice());
        assertEquals("¥129.90", year.totals().money());
        assertEquals(2, year.recipients().size());
        assertEquals("¥0.00", year.month(1).money());
        assertEquals(0, year.month(7).count());
        assertEquals(1, year.month(12).count());
        assertEquals(List.of(unknownDate), year.giftsIn(AnnualReview.UNKNOWN_MONTH));
        assertEquals(List.of(wrappedBirthday, earlyBirthday, unknownDate), year.gifts());
        assertEquals(2, year.groups().get(0).totals().count());
        assertEquals("未分组", year.groups().get(1).name());
        assertEquals("暂无金额", year.groups().get(1).totals().money());
        assertEquals(4, year.ideas());
        assertEquals(3, year.notes());
        assertEquals(1, data.forYear(2025).month(6).count());
        assertEquals(0, data.forYear(2024).totals().count());
    }

    @Test
    public void editsAndDeletionReaggregateFromTheCurrentGiftRows() {
        AnnualReview.Entry first = entry("first", "a", "同名", "friends", "朋友", 2026, "2026-01-01", Long.MAX_VALUE);
        AnnualReview.Entry second = entry("second", "b", "同名", null, null, 2026, "2026-01-02", Long.MAX_VALUE);
        AnnualReview.Year original = new AnnualReview.Data(List.of(first, second), Map.of(), Map.of()).forYear(2026);
        assertEquals(BigInteger.valueOf(Long.MAX_VALUE).multiply(BigInteger.valueOf(2)), original.totals().priceFen());
        assertEquals(2, original.recipients().size());

        AnnualReview.Entry edited = entry("first", "a", "同名", "family", "家人", 2026, "2026-02-06", 123L);
        AnnualReview.Year updated = new AnnualReview.Data(List.of(edited), Map.of(), Map.of()).forYear(2026);
        assertEquals(0, updated.month(1).count());
        assertEquals(1, updated.month(2).count());
        assertEquals("¥1.23", updated.totals().money());
        assertEquals("家人", updated.groups().get(0).name());
    }

    @Test
    public void cardPrivacyAndLocalIdeaYearAreExplicit() {
        AnnualReview.Entry entry = entry("gift", "p1", "Private Name", null, null, 2026, "2026-03-05", 510L);
        AnnualReview.Year year = new AnnualReview.Data(List.of(entry), Map.of(), Map.of(2026, 2)).forYear(2026);
        AnnualCardContent privateCard = AnnualCardContent.from(year, false, false);
        assertNull(privateCard.amount());
        assertNull(privateCard.names());
        assertEquals(1, privateCard.recipients());
        assertEquals(2, privateCard.notes());
        assertEquals("¥5.10", AnnualCardContent.from(year, true, false).amount());
        assertEquals("Private Name", AnnualCardContent.from(year, false, true).names());
        assertFalse(AnnualCardContent.from(year, true, true).toString().contains("2026-03-05"));
        assertEquals(2026, AnnualReview.ideaYear(Instant.parse("2025-12-31T16:10:00Z").toEpochMilli()));
    }

    private static AnnualReview.Entry entry(String id, String personId, String name, String groupId, String group,
                                           int birthdayYear, String date, Long price) {
        BirthdayGift gift = new BirthdayGift(id, personId, birthdayYear, id, price, "", "", "",
                Instant.parse("2026-07-20T10:00:00Z").toEpochMilli(), date == null ? null : LocalDate.parse(date));
        return new AnnualReview.Entry(gift, name, groupId, group, null);
    }
}
