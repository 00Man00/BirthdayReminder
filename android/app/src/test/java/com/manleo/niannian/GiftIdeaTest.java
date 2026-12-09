package com.manleo.niannian;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

public class GiftIdeaTest {
    @Test
    public void nameIsEnoughAndUnassignedIsValid() {
        GiftIdea idea = new GiftIdea("id", "  相册  ", null, "", "", null, "", 1,
                GiftIdea.Status.CONSIDERING, false, null);

        assertEquals("相册", idea.name());
        assertNull(idea.personId());
        assertNull(idea.priceFen());
        assertEquals("待考虑", idea.status().label);
        assertThrows(IllegalArgumentException.class, () -> new GiftIdea("id", "  ", null, "", "", null,
                "", 1, GiftIdea.Status.CONSIDERING, false, null));
    }

    @Test
    public void conversionUsesActualAmountAndKeepsTheGiftDetails() {
        GiftIdea idea = new GiftIdea("id", "相册", 12990L, " https://example.com/album ", " 手作店 ",
                null, " 米色 ", 1, GiftIdea.Status.GIVEN, true, null);
        BirthdayGift gift = idea.toGift("friend", 2025, 11680L, 2);

        assertEquals(GiftIdea.historyId(idea.id()), gift.id);
        assertEquals(gift.id, idea.toGift("another-person", 2026, null, 3).id);
        assertEquals("friend", gift.personId);
        assertEquals(2025, gift.year);
        assertEquals("116.80", gift.priceYuan());
        assertEquals("129.90", idea.priceYuan());
        assertEquals("相册", gift.name);
        assertEquals("https://example.com/album", gift.productLink);
        assertEquals("手作店", gift.purchaseSource);
        assertEquals("米色", gift.notes);
        assertEquals(2, gift.recordedAt);
    }
}
