package org.telegram.messenger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/** Stable contact sorting, round-ID classification, and digit-count grouping backed by Rust. */
public final class NiagramContactsSort {
    public static final int PREMIUM_FIRST = 3;
    public static final int OLDEST_ID = 4;
    public static final int ROUND_ID_FIRST = 5;
    public static final int GROUP_BY_ID_DIGITS = 6;

    public static final int ROUND_FLAG_SHORT = 1 << 0;
    public static final int ROUND_FLAG_REPEATING = 1 << 1;
    public static final int ROUND_FLAG_TRAILING_ZEROS = 1 << 2;
    public static final int ROUND_FLAG_SEQUENTIAL = 1 << 3;
    public static final int ROUND_FLAG_PALINDROME = 1 << 4;
    public static final int ROUND_FLAG_PATTERN = 1 << 5;

    private NiagramContactsSort() {}

    public static final class RoundSplit<T> {
        public final ArrayList<T> round;
        public final ArrayList<T> other;

        public RoundSplit(ArrayList<T> round, ArrayList<T> other) {
            this.round = round;
            this.other = other;
        }

        public boolean isEmpty() {
            return round.isEmpty() && other.isEmpty();
        }
    }

    public static final class DigitSections<T> {
        public final ArrayList<String> keys;
        public final LinkedHashMap<String, ArrayList<T>> sections;

        public DigitSections(ArrayList<String> keys, LinkedHashMap<String, ArrayList<T>> sections) {
            this.keys = keys;
            this.sections = sections;
        }
    }

    public static int savedType(int stored, boolean legacyByName) {
        return stored >= 1 && stored <= GROUP_BY_ID_DIGITS ? stored : legacyByName ? 1 : 2;
    }

    public static boolean isExtendedSort(int sortType) {
        return sortType >= PREMIUM_FIRST && sortType <= GROUP_BY_ID_DIGITS;
    }

    public static long classifyRoundId(long userId) {
        return NiagramRustBridge.classifyRoundId(userId);
    }

    public static int roundFlags(long userId) {
        return (int) (classifyRoundId(userId) & 0xFFFFL);
    }

    public static int roundScore(long userId) {
        return (int) ((classifyRoundId(userId) >> 16) & 0xFFFFL);
    }

    public static int digitCount(long userId) {
        return (int) ((classifyRoundId(userId) >> 32) & 0xFFFFL);
    }

    public static boolean isRoundId(long userId) {
        return roundFlags(userId) != 0;
    }

    public static String roundReasonLabel(long userId, boolean fa) {
        int flags = roundFlags(userId);
        if (flags == 0) return "";
        StringBuilder sb = new StringBuilder();
        appendReason(sb, (flags & ROUND_FLAG_REPEATING) != 0, fa ? "تکرار رقم" : "repeating");
        appendReason(sb, (flags & ROUND_FLAG_TRAILING_ZEROS) != 0, fa ? "صفرهای آخر" : "trailing zeros");
        appendReason(sb, (flags & ROUND_FLAG_SEQUENTIAL) != 0, fa ? "ترتیبی" : "sequential");
        appendReason(sb, (flags & ROUND_FLAG_PALINDROME) != 0, fa ? "قرینه" : "palindrome");
        appendReason(sb, (flags & ROUND_FLAG_PATTERN) != 0, fa ? "الگویی" : "pattern");
        appendReason(sb, (flags & ROUND_FLAG_SHORT) != 0, fa ? "کوتاه" : "short");
        return sb.toString();
    }

    private static void appendReason(StringBuilder sb, boolean match, String label) {
        if (!match) return;
        if (sb.length() > 0) sb.append("، ");
        sb.append(label);
    }

    public static String digitGroupTitle(int digits, boolean fa) {
        if (digits <= 0) {
            return fa ? "نامشخص" : "Unknown";
        }
        return fa ? (digits + " رقمی") : (digits + " digits");
    }

    public static <T> ArrayList<T> premiumFirst(List<T> nameOrder, Predicate<T> premium) {
        if (nameOrder == null || premium == null) throw new IllegalArgumentException();
        ArrayList<T> first = new ArrayList<>(), rest = new ArrayList<>();
        for (T item : nameOrder) {
            (premium.test(item) ? first : rest).add(item);
        }
        first.addAll(rest);
        return first;
    }

    /** Oldest accounts first (ascending positive numeric Telegram user ID). */
    public static <T> ArrayList<T> oldestFirst(List<T> items, ToLongFunction<T> idExtractor) {
        if (items == null || idExtractor == null) throw new IllegalArgumentException();
        ArrayList<T> copy = new ArrayList<>(items);
        Collections.sort(copy, (a, b) -> NiagramRustBridge.compareContactsByIdAge(
                idExtractor.applyAsLong(a), idExtractor.applyAsLong(b)));
        return copy;
    }

    /** Separates round numeric IDs (ordered by score desc, then oldest ID asc) from remaining contacts. */
    public static <T> RoundSplit<T> roundIdSplit(List<T> nameOrder, ToLongFunction<T> idExtractor) {
        if (nameOrder == null || idExtractor == null) throw new IllegalArgumentException();
        ArrayList<T> round = new ArrayList<>(), other = new ArrayList<>();
        for (T item : nameOrder) {
            long id = idExtractor.applyAsLong(item);
            if (isRoundId(id)) {
                round.add(item);
            } else {
                other.add(item);
            }
        }
        Collections.sort(round, (a, b) -> NiagramRustBridge.compareContactsByRoundId(
                idExtractor.applyAsLong(a), idExtractor.applyAsLong(b)));
        return new RoundSplit<>(round, other);
    }

    /** Groups contacts by decimal ID digit count ascending; oldest accounts first inside each bucket. */
    public static <T> DigitSections<T> groupByDigits(List<T> items, ToLongFunction<T> idExtractor, boolean fa) {
        if (items == null || idExtractor == null) throw new IllegalArgumentException();
        TreeMap<Integer, ArrayList<T>> buckets = new TreeMap<>();
        for (T item : items) {
            int digits = digitCount(idExtractor.applyAsLong(item));
            int bucketKey = digits > 0 ? digits : Integer.MAX_VALUE;
            buckets.computeIfAbsent(bucketKey, k -> new ArrayList<>()).add(item);
        }
        ArrayList<String> keys = new ArrayList<>(buckets.size());
        LinkedHashMap<String, ArrayList<T>> sections = new LinkedHashMap<>(buckets.size());
        for (Map.Entry<Integer, ArrayList<T>> entry : buckets.entrySet()) {
            int digits = entry.getKey() == Integer.MAX_VALUE ? 0 : entry.getKey();
            ArrayList<T> list = entry.getValue();
            Collections.sort(list, (a, b) -> NiagramRustBridge.compareContactsByIdAge(
                    idExtractor.applyAsLong(a), idExtractor.applyAsLong(b)));
            String label = digitGroupTitle(digits, fa);
            keys.add(label);
            sections.put(label, list);
        }
        return new DigitSections<>(keys, sections);
    }
}
