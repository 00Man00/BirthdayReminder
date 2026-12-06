package com.manleo.niannian;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

public class BirthdayGiftTest {
    @Test
    public void distinguishesUnknownPriceFromFreeGift() {
        assertNull(BirthdayGift.parsePriceFen("  "));
        assertEquals(Long.valueOf(0), BirthdayGift.parsePriceFen("0"));
    }

    @Test
    public void keepsCentsExactWhenEditing() {
        Long price = BirthdayGift.parsePriceFen(" 129.90 ");
        BirthdayGift gift = new BirthdayGift("gift", "person", 2025, " 相册 ", price, "", "", "", 0);
        assertEquals(Long.valueOf(12990), gift.priceFen);
        assertEquals("129.90", gift.priceYuan());
        assertEquals("相册", gift.name);
    }

    @Test
    public void rejectsInvalidPricesWithoutRounding() {
        assertThrows(IllegalArgumentException.class, () -> BirthdayGift.parsePriceFen("-1"));
        assertThrows(IllegalArgumentException.class, () -> BirthdayGift.parsePriceFen("1.005"));
        assertThrows(IllegalArgumentException.class, () -> BirthdayGift.parsePriceFen("1e2"));
        assertThrows(IllegalArgumentException.class, () -> BirthdayGift.parsePriceFen("92233720368547758.08"));
    }
}
