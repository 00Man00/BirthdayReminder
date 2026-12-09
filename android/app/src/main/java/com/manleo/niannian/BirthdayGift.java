package com.manleo.niannian;

import org.json.JSONException;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

final class BirthdayGift {
    static final int MIN_YEAR = 1900;
    static final int MAX_YEAR = 9999;
    static final int MAX_NOTES = 1000;

    final String id;
    final String personId;
    final int year;
    final String name;
    final Long priceFen;
    final String purchaseSource;
    final String productLink;
    final String notes;
    final long recordedAt;
    final LocalDate sentOn;

    record Snapshot(BirthdayGift gift, boolean includesSentDate) { }

    BirthdayGift(String id, String personId, int year, String name, Long priceFen,
                 String purchaseSource, String productLink, String notes, long recordedAt) {
        this(id, personId, year, name, priceFen, purchaseSource, productLink, notes, recordedAt, null);
    }

    BirthdayGift(String id, String personId, int year, String name, Long priceFen,
                 String purchaseSource, String productLink, String notes, long recordedAt, LocalDate sentOn) {
        this.id = id;
        this.personId = personId;
        this.year = year;
        this.name = name.trim();
        this.priceFen = priceFen;
        this.purchaseSource = purchaseSource.trim();
        this.productLink = productLink.trim();
        this.notes = notes.trim();
        this.recordedAt = Math.max(0, recordedAt);
        this.sentOn = sentOn;

        if (id.isBlank() || personId.isBlank()) throw new IllegalArgumentException("礼物记录缺少标识");
        validateYear(year);
        if (sentOn != null && (sentOn.getYear() < MIN_YEAR || sentOn.getYear() > MAX_YEAR)) {
            throw new IllegalArgumentException("送礼日期需在 1900 到 9999 年之间");
        }
        validateDetails(this.name, priceFen, this.purchaseSource, this.productLink, this.notes);
    }

    static void validateDetails(String name, Long priceFen, String purchaseSource, String productLink, String notes) {
        if (name.isEmpty() || name.length() > 120) throw new IllegalArgumentException("礼物名称需为 1 到 120 个字符");
        if (priceFen != null && priceFen < 0) throw new IllegalArgumentException("价格不能为负数");
        if (purchaseSource.length() > 200) throw new IllegalArgumentException("购买渠道不能超过 200 个字符");
        if (productLink.length() > 2000) throw new IllegalArgumentException("商品链接不能超过 2000 个字符");
        if (notes.length() > MAX_NOTES) throw new IllegalArgumentException("备注不能超过 " + MAX_NOTES + " 个字符");
    }

    static void validateYear(int year) {
        if (year < MIN_YEAR || year > MAX_YEAR) {
            throw new IllegalArgumentException("生日年份需为 " + MIN_YEAR + " 到 " + MAX_YEAR);
        }
    }

    static Long parsePriceFen(String input) {
        String amount = input.trim();
        if (amount.isEmpty()) return null;
        if (amount.matches("(?:[0-9]+(?:\\.[0-9]{0,2})?|\\.[0-9]{1,2})")) {
            try { return new BigDecimal(amount).movePointRight(2).longValueExact(); }
            catch (ArithmeticException error) { throw new IllegalArgumentException("价格超出可记录范围"); }
        }
        throw new IllegalArgumentException("请输入非负价格，最多保留两位小数");
    }

    String priceYuan() {
        return formatPriceFen(priceFen);
    }

    static String formatPriceFen(Long priceFen) {
        return priceFen == null ? "" : BigDecimal.valueOf(priceFen, 2).toPlainString();
    }

    JSONObject toJson() throws JSONException {
        JSONObject value = new JSONObject();
        value.put("id", id);
        value.put("year", year);
        value.put("name", name);
        value.put("priceFen", priceFen == null ? JSONObject.NULL : priceFen);
        value.put("purchaseSource", purchaseSource);
        if (!productLink.isEmpty()) value.put("productLink", productLink);
        value.put("notes", notes);
        if (recordedAt > 0) value.put("recordedAt", recordedAt);
        value.put("sentOn", sentOn == null ? JSONObject.NULL : sentOn.toString());
        return value;
    }

    static BirthdayGift fromJson(String personId, JSONObject value) throws JSONException {
        try {
            int year = new BigDecimal(value.getString("year")).intValueExact();
            Long priceFen = value.isNull("priceFen") ? null
                    : new BigDecimal(value.getString("priceFen")).longValueExact();
            return new BirthdayGift(value.getString("id"), personId, year, value.getString("name"),
                    priceFen, value.optString("purchaseSource", ""), value.optString("productLink", ""),
                    value.optString("notes", ""), value.optLong("recordedAt", 0),
                    value.isNull("sentOn") ? null : LocalDate.parse(value.getString("sentOn")));
        } catch (DateTimeParseException error) {
            throw new IllegalArgumentException("备份中的实际送礼日期无效");
        } catch (ArithmeticException | NumberFormatException error) {
            throw new IllegalArgumentException("备份中的礼物年份或价格无效");
        }
    }
}
