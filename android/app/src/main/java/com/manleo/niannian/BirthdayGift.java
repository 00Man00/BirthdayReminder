package com.manleo.niannian;

import org.json.JSONException;
import org.json.JSONObject;

import java.math.BigDecimal;

final class BirthdayGift {
    final String id;
    final String personId;
    final int year;
    final String name;
    final Long priceFen;
    final String purchaseSource;
    final String notes;

    BirthdayGift(String id, String personId, int year, String name, Long priceFen,
                 String purchaseSource, String notes) {
        this.id = id;
        this.personId = personId;
        this.year = year;
        this.name = name.trim();
        this.priceFen = priceFen;
        this.purchaseSource = purchaseSource.trim();
        this.notes = notes.trim();

        if (id.isBlank() || personId.isBlank()) throw new IllegalArgumentException("礼物记录缺少标识");
        if (year < 1900 || year > 9999) throw new IllegalArgumentException("生日年份需为 1900 到 9999");
        if (this.name.isEmpty() || this.name.length() > 120) throw new IllegalArgumentException("礼物名称需为 1 到 120 个字符");
        if (priceFen != null && priceFen < 0) throw new IllegalArgumentException("价格不能为负数");
        if (this.purchaseSource.length() > 200) throw new IllegalArgumentException("购买渠道不能超过 200 个字符");
        if (this.notes.length() > 1000) throw new IllegalArgumentException("备注不能超过 1000 个字符");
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
        return priceFen == null ? "" : BigDecimal.valueOf(priceFen, 2).toPlainString();
    }

    JSONObject toJson() throws JSONException {
        JSONObject value = new JSONObject();
        value.put("id", id);
        value.put("year", year);
        value.put("name", name);
        value.put("priceFen", priceFen == null ? JSONObject.NULL : priceFen);
        value.put("purchaseSource", purchaseSource);
        value.put("notes", notes);
        return value;
    }

    static BirthdayGift fromJson(String personId, JSONObject value) throws JSONException {
        try {
            int year = new BigDecimal(value.getString("year")).intValueExact();
            Long priceFen = value.isNull("priceFen") ? null
                    : new BigDecimal(value.getString("priceFen")).longValueExact();
            return new BirthdayGift(value.getString("id"), personId, year, value.getString("name"),
                    priceFen, value.optString("purchaseSource", ""), value.optString("notes", ""));
        } catch (ArithmeticException | NumberFormatException error) {
            throw new IllegalArgumentException("备份中的礼物年份或价格无效");
        }
    }
}
