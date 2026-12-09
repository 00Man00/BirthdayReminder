package com.manleo.niannian;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.text.Collator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

final class AnnualReview {
    static final int ALL_MONTHS = 0;
    static final int UNKNOWN_MONTH = -1;

    record Entry(BirthdayGift gift, String personName, String groupId, String groupName, String photoIdeaId) {
        int year() { return gift.sentOn == null ? gift.year : gift.sentOn.getYear(); }
        int month() { return gift.sentOn == null ? UNKNOWN_MONTH : gift.sentOn.getMonthValue(); }
    }

    record Totals(int count, int missingPrice, BigInteger priceFen) {
        String money() {
            return count == missingPrice ? "暂无金额" : "¥" + new BigDecimal(priceFen, 2).toPlainString();
        }
    }

    record Group(String id, String name, Totals totals) { }

    record Year(int value, Totals totals, List<Totals> months, Totals undated, List<Group> groups,
                List<Entry> gifts, List<String> recipients, int ideas, int notes) {
        Totals month(int month) { return months.get(month - 1); }
        List<Entry> giftsIn(int month) {
            if (month == ALL_MONTHS) return gifts;
            List<Entry> result = new ArrayList<>();
            for (Entry entry : gifts) if (entry.month() == month) result.add(entry);
            return result;
        }
        boolean isEmpty() { return gifts.isEmpty() && ideas == 0 && notes == 0; }
    }

    record Data(List<Entry> gifts, Map<Integer, Integer> ideas, Map<Integer, Integer> notes) {
        List<Integer> years(int currentYear) {
            TreeSet<Integer> years = new TreeSet<>(Comparator.reverseOrder());
            years.add(currentYear);
            years.addAll(ideas.keySet());
            years.addAll(notes.keySet());
            for (Entry entry : gifts) years.add(entry.year());
            return new ArrayList<>(years);
        }

        Year forYear(int year) {
            Tally totals = new Tally();
            Tally undated = new Tally();
            List<Tally> months = new ArrayList<>(12);
            for (int month = 1; month <= 12; month++) months.add(new Tally());
            Map<String, GroupTally> groups = new HashMap<>();
            Map<String, String> recipients = new HashMap<>();
            List<Entry> entries = new ArrayList<>();
            for (Entry entry : gifts) {
                if (entry.year() != year) continue;
                entries.add(entry);
                Long price = entry.gift().priceFen;
                totals.add(price);
                if (entry.month() == UNKNOWN_MONTH) undated.add(price);
                else months.get(entry.month() - 1).add(price);
                GroupTally group = groups.computeIfAbsent(entry.groupId(),
                        id -> new GroupTally(id == null ? "未分组" : entry.groupName(), new Tally()));
                group.tally().add(price);
                recipients.put(entry.gift().personId, entry.personName());
            }

            Collator names = Collator.getInstance(Locale.CHINA);
            entries.sort(Comparator.comparing((Entry entry) -> entry.gift().sentOn,
                            Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(entry -> entry.gift().name, names)
                    .thenComparing(entry -> entry.gift().personId).thenComparing(entry -> entry.gift().id));
            List<Group> distribution = new ArrayList<>();
            groups.forEach((id, group) -> distribution.add(new Group(id, group.name(), group.tally().totals())));
            distribution.sort(Comparator.comparing((Group group) -> group.id() == null).thenComparing(Group::name, names)
                    .thenComparing(Group::id, Comparator.nullsLast(Comparator.naturalOrder())));
            List<String> people = new ArrayList<>(recipients.values());
            people.sort(names);
            return new Year(year, totals.totals(), months.stream().map(Tally::totals).collect(java.util.stream.Collectors.toList()),
                    undated.totals(), distribution, entries, people, ideas.getOrDefault(year, 0), notes.getOrDefault(year, 0));
        }
    }

    static int ideaYear(long createdAt) {
        return Instant.ofEpochMilli(createdAt).atZone(ReminderPlan.CHINA_ZONE).getYear();
    }

    private record GroupTally(String name, Tally tally) { }

    private static final class Tally {
        private int count;
        private int missingPrice;
        private BigInteger priceFen = BigInteger.ZERO;

        void add(Long price) {
            count++;
            if (price == null) missingPrice++;
            else priceFen = priceFen.add(BigInteger.valueOf(price));
        }

        Totals totals() { return new Totals(count, missingPrice, priceFen); }
    }

    private AnnualReview() { }
}
