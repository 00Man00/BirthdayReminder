package com.manleo.niannian;

import java.time.LocalDate;

record ContactNote(String id, String personId, String text, LocalDate date, long createdAt, boolean hasPhoto) {
    record Snapshot(ContactNote note, byte[] photo) { }

    ContactNote {
        text = text.trim();
        if (id.isBlank() || personId.isBlank() || date == null || createdAt < 0) {
            throw new IllegalArgumentException("随手记日期或标识无效");
        }
        if (date.getYear() < 1900 || date.getYear() > 2100) {
            throw new IllegalArgumentException("记录日期需在 1900 到 2100 年之间");
        }
        if (text.isEmpty() || text.length() > BirthdayGift.MAX_NOTES) {
            throw new IllegalArgumentException("随手记需为 1 到 " + BirthdayGift.MAX_NOTES + " 个字符");
        }
    }
}
