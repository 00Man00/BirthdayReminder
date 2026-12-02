package com.manleo.niannian;

import org.junit.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class BirthdayWishesTest {
    @Test
    public void matchesCommonRelationshipsAndSafelyFallsBackForCustomOnes() {
        assertEquals(BirthdayWishes.Relationship.FAMILY, BirthdayWishes.Relationship.forContact(" 妈妈 "));
        assertEquals(BirthdayWishes.Relationship.CLOSE_FRIEND, BirthdayWishes.Relationship.forContact("闺蜜"));
        assertEquals(BirthdayWishes.Relationship.CLIENT, BirthdayWishes.Relationship.forContact("客户"));
        assertEquals(BirthdayWishes.Relationship.GENERAL, BirthdayWishes.Relationship.forContact("旅行搭子"));
        assertEquals(BirthdayWishes.Relationship.GENERAL, BirthdayWishes.Relationship.forContact(null));
    }

    @Test
    public void seasonFollowsTheActualOccurrenceDateAcrossYearEnd() {
        assertEquals(BirthdayWishes.Season.WINTER, BirthdayWishes.Season.forBirthday(LocalDate.of(2026, 12, 23)));
        assertEquals(BirthdayWishes.Season.WINTER, BirthdayWishes.Season.forBirthday(LocalDate.of(2027, 1, 6)));
        assertEquals(BirthdayWishes.Season.SPRING, BirthdayWishes.Season.forBirthday(LocalDate.of(2027, 3, 1)));
        assertEquals(BirthdayWishes.Season.SUMMER, BirthdayWishes.Season.forBirthday(LocalDate.of(2027, 6, 1)));
        assertEquals(BirthdayWishes.Season.AUTUMN, BirthdayWishes.Season.forBirthday(LocalDate.of(2027, 9, 1)));
    }

    @Test
    public void eachSelectionHasTwoDifferentWishesAndToneAndSeasonChangeTheResult() {
        for (BirthdayWishes.Relationship relationship : BirthdayWishes.Relationship.values()) {
            for (BirthdayWishes.Season season : BirthdayWishes.Season.values()) {
                for (BirthdayWishes.Tone tone : BirthdayWishes.Tone.values()) {
                    List<String> results = BirthdayWishes.forSelection(relationship, season, tone);
                    assertEquals(2, results.size());
                    assertTrue(results.stream().allMatch(wish -> wish.contains("生日")));
                    assertNotEquals(results.get(0), results.get(1));
                }
            }
        }
        List<String> winter = BirthdayWishes.forSelection(BirthdayWishes.Relationship.FRIEND,
                BirthdayWishes.Season.WINTER, BirthdayWishes.Tone.WARM);
        List<String> allYear = BirthdayWishes.forSelection(BirthdayWishes.Relationship.FRIEND,
                BirthdayWishes.Season.ANY, BirthdayWishes.Tone.WARM);
        assertTrue(winter.get(0).contains("冬天"));
        assertFalse(allYear.get(0).contains("冬天"));
        assertNotEquals(allYear, BirthdayWishes.forSelection(BirthdayWishes.Relationship.FRIEND,
                BirthdayWishes.Season.ANY, BirthdayWishes.Tone.LIGHT));
    }

    @Test
    public void matchingSeasonalWishesKeepThePoliteFormForClients() {
        for (BirthdayWishes.Season season : BirthdayWishes.Season.values()) {
            for (BirthdayWishes.Tone tone : BirthdayWishes.Tone.values()) {
                for (String wish : BirthdayWishes.forSelection(BirthdayWishes.Relationship.CLIENT, season, tone)) {
                    assertTrue(wish.contains("您"));
                    assertFalse(wish.contains("你"));
                }
            }
        }
    }
}
