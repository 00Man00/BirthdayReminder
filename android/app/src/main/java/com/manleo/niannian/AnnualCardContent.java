package com.manleo.niannian;

import java.util.List;
import java.util.StringJoiner;

record AnnualCardContent(int year, int gifts, int notes, int recipients, String amount, String names) {
    static AnnualCardContent from(AnnualReview.Year year, boolean showAmount, boolean showNames) {
        String amount = null;
        if (showAmount) {
            amount = year.totals().money();
            if (year.totals().missingPrice() > 0) amount += " · " + year.totals().missingPrice() + " 条未填";
        }
        List<String> recipients = year.recipients();
        String names = showNames && !recipients.isEmpty() ? nameList(recipients) : null;
        return new AnnualCardContent(year.value(), year.totals().count(), year.notes(), recipients.size(), amount, names);
    }

    private static String nameList(List<String> recipients) {
        StringJoiner names = new StringJoiner("、");
        int visible = Math.min(6, recipients.size());
        for (int index = 0; index < visible; index++) {
            String name = recipients.get(index).replaceAll("\\s+", " ");
            int codePoints = name.codePointCount(0, name.length());
            names.add(codePoints > 12 ? name.substring(0, name.offsetByCodePoints(0, 12)) + "…" : name);
        }
        return names + (visible < recipients.size() ? "，等 " + recipients.size() + " 位亲友" : "");
    }
}
