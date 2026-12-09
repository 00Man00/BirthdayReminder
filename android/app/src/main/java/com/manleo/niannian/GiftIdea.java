package com.manleo.niannian;

import org.json.JSONException;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.time.LocalDate;

record GiftIdea(String id, String name, Long priceFen, String productLink, String purchaseSource,
                String personId, String notes, long createdAt, Status status, boolean hasPhoto,
                History history) {
    enum Status {
        CONSIDERING("待考虑"), DECIDED("已决定"), PURCHASED("已购买"), GIVEN("已送出");

        final String label;

        Status(String label) { this.label = label; }
    }

    static final String HISTORY_PREFIX = "idea:";

    record History(String personId, String giftId) {
        History {
            if (personId.isBlank() || giftId.isBlank()) throw new IllegalArgumentException("礼物历史缺少标识");
        }
    }

    record Snapshot(GiftIdea idea, byte[] photo) { }

    GiftIdea {
        name = name.trim();
        productLink = productLink.trim();
        purchaseSource = purchaseSource.trim();
        notes = notes.trim();
        if (id.isBlank() || personId != null && personId.isBlank() || createdAt < 0 || status == null) {
            throw new IllegalArgumentException("礼物灵感的标识、时间或状态无效");
        }
        if (history != null && !historyId(id).equals(history.giftId())) {
            throw new IllegalArgumentException("礼物灵感的历史关联无效");
        }
        BirthdayGift.validateDetails(name, priceFen, purchaseSource, productLink, notes);
    }

    String priceYuan() {
        return BirthdayGift.formatPriceFen(priceFen);
    }

    BirthdayGift toGift(String recipientId, int year, Long actualPrice, long recordedAt) {
        return toGift(recipientId, year, actualPrice, recordedAt, null);
    }

    BirthdayGift toGift(String recipientId, int year, Long actualPrice, long recordedAt, LocalDate sentOn) {
        return new BirthdayGift(historyId(id), recipientId, year, name, actualPrice, purchaseSource,
                productLink, notes, recordedAt, sentOn);
    }

    static String historyId(String ideaId) { return HISTORY_PREFIX + ideaId; }

    JSONObject toJson() throws JSONException {
        JSONObject value = new JSONObject();
        value.put("id", id);
        value.put("name", name);
        value.put("priceFen", priceFen);
        value.put("productLink", productLink);
        value.put("purchaseSource", purchaseSource);
        value.put("personId", personId);
        value.put("notes", notes);
        value.put("createdAt", createdAt);
        value.put("status", status.name());
        if (history != null) {
            JSONObject link = new JSONObject();
            link.put("personId", history.personId());
            link.put("giftId", history.giftId());
            value.put("history", link);
        }
        return value;
    }

    static GiftIdea fromJson(JSONObject value) throws JSONException {
        JSONObject link = value.isNull("history") ? null : value.getJSONObject("history");
        try {
            Long price = value.isNull("priceFen") ? null : new BigDecimal(value.getString("priceFen")).longValueExact();
            long createdAt = new BigDecimal(value.getString("createdAt")).longValueExact();
            return new GiftIdea(value.getString("id"), value.getString("name"), price,
                    value.optString("productLink", ""), value.optString("purchaseSource", ""),
                    value.isNull("personId") ? null : value.getString("personId"), value.optString("notes", ""),
                    createdAt, Status.valueOf(value.getString("status")), !value.isNull("photoJpeg"),
                    link == null ? null : new History(link.getString("personId"), link.getString("giftId")));
        } catch (ArithmeticException | NumberFormatException error) {
            throw new IllegalArgumentException("备份中的灵感时间或价格无效");
        }
    }
}
