package org.telegram.messenger;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Latin presentation of the existing Persian-calendar result; calendar arithmetic stays native. */
public final class NiagramXfDateText {
    private static final String[] PERSIAN_MONTHS = {"فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
            "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"};
    private static final String[] LATIN_MONTHS = {"Farvardin", "Ordibehesht", "Khordad", "Tir", "Mordad", "Shahrivar",
            "Mehr", "Aban", "Azar", "Dey", "Bahman", "Esfand"};
    private static final Pattern MONTH = Pattern.compile("(?<![\\p{L}\\p{M}\\u200c])(?:فروردین|اردیبهشت|خرداد|تیر|مرداد|شهریور|مهر|آبان|آذر|دی|بهمن|اسفند)(?![\\p{L}\\p{M}\\u200c])");

    private NiagramXfDateText() {}

    public static String latin(String value) {
        if (value == null || value.length() == 0) return value;
        Matcher matcher = MONTH.matcher(value);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String replacement = matcher.group();
            for (int i = 0; i < PERSIAN_MONTHS.length; i++) {
                if (PERSIAN_MONTHS[i].equals(replacement)) {
                    replacement = LATIN_MONTHS[i];
                    break;
                }
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        for (int i = 0; i < result.length(); i++) {
            char ch = result.charAt(i);
            if (ch >= '\u06f0' && ch <= '\u06f9') result.setCharAt(i, (char) ('0' + ch - '\u06f0'));
            else if (ch >= '\u0660' && ch <= '\u0669') result.setCharAt(i, (char) ('0' + ch - '\u0660'));
        }
        return result.toString();
    }
}
