package org.telegram.ui;

import java.util.regex.Pattern;

final class NiagramContactLookupInput {
    private static final Pattern PHONE = Pattern.compile("\\+[1-9][0-9]{1,14}");
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_]{1,32}");
    private static final Pattern NUMERIC = Pattern.compile("[0-9]+");

    private NiagramContactLookupInput() {
    }

    static String phoneDigits(String input) {
        String value = normalizeDigits(input).trim()
                .replace(" ", "").replace("-", "").replace("(", "").replace(")", "");
        return PHONE.matcher(value).matches() ? value.substring(1) : null;
    }

    static boolean isNumericId(String input) {
        return NUMERIC.matcher(normalizeDigits(input).trim()).matches();
    }

    static long numericId(String input) {
        try {
            return Long.parseLong(normalizeDigits(input).trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    static String username(String input) {
        String value = normalizeDigits(input).trim();
        if (value.startsWith("@")) {
            value = value.substring(1);
        }
        return USERNAME.matcher(value).matches() ? value : null;
    }

    private static String normalizeDigits(String input) {
        StringBuilder normalized = new StringBuilder(input.length());
        for (int index = 0; index < input.length(); index++) {
            char character = input.charAt(index);
            if (character >= '\u06f0' && character <= '\u06f9') {
                character = (char) ('0' + character - '\u06f0');
            } else if (character >= '\u0660' && character <= '\u0669') {
                character = (char) ('0' + character - '\u0660');
            }
            normalized.append(character);
        }
        return normalized.toString();
    }
}
