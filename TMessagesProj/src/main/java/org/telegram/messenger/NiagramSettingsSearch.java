package org.telegram.messenger;

import java.util.ArrayList;
import java.util.Locale;

/** BGram settings word-prefix search, with highlight offsets in the original title. */
public final class NiagramSettingsSearch {
    public interface Transliterator { String transliterate(String text); }

    public static int[] matchRanges(String title, String query, Transliterator transliterator) {
        if (title == null || query == null || query.trim().isEmpty()) return null;
        StringBuilder normalized = new StringBuilder();
        ArrayList<Integer> starts = new ArrayList<>(), ends = new ArrayList<>();
        for (int p = 0; p < title.length();) {
            int next = p + Character.charCount(title.codePointAt(p));
            String lower = title.substring(p, next).toLowerCase(Locale.ROOT);
            normalized.append(lower);
            for (int j = 0; j < lower.length(); j++) { starts.add(p); ends.add(next); }
            p = next;
        }
        String text = normalized.toString();
        ArrayList<int[]> ranges = new ArrayList<>();
        for (String token : query.toLowerCase(Locale.ROOT).trim().split("\\s+")) {
            if (token.isEmpty()) continue;
            int at = wordStart(text, token);
            String matched = token;
            if (at < 0 && transliterator != null) {
                String alternative = transliterator.transliterate(token);
                if (alternative != null && !alternative.isEmpty()) {
                    matched = alternative.toLowerCase(Locale.ROOT);
                    at = wordStart(text, matched);
                }
            }
            if (at < 0) return null;
            ranges.add(new int[]{starts.get(at), ends.get(at + matched.length() - 1)});
        }
        if (ranges.isEmpty()) return null;
        ranges.sort((a, b) -> Integer.compare(a[0], b[0]));
        ArrayList<int[]> merged = new ArrayList<>();
        for (int[] r : ranges) {
            if (!merged.isEmpty() && r[0] <= merged.get(merged.size() - 1)[1]) {
                int[] last = merged.get(merged.size() - 1); last[1] = Math.max(last[1], r[1]);
            } else merged.add(r);
        }
        int[] result = new int[merged.size() * 2];
        for (int i = 0; i < merged.size(); i++) { result[i * 2] = merged.get(i)[0]; result[i * 2 + 1] = merged.get(i)[1]; }
        return result;
    }

    private static int wordStart(String text, String token) {
        for (int at = text.indexOf(token); at >= 0; at = text.indexOf(token, at + 1)) {
            if (at == 0 || Character.isWhitespace(text.codePointBefore(at))) return at;
        }
        return -1;
    }

    private NiagramSettingsSearch() {}
}
