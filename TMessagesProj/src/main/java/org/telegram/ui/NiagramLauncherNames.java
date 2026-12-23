package org.telegram.ui;

/** Local launcher labels only. No account, profile, or application-name mutation. */
public final class NiagramLauncherNames {
    public static final int MAX_CODE_POINTS = 40;

    private NiagramLauncherNames() { }

    /** Keeps ordinary RTL text, ZWNJ and emoji; refuses hidden direction overrides/control lines. */
    public static String normalize(String value) {
        if (value == null || value.length() > MAX_CODE_POINTS * 2 + 32) return null;
        int start = 0, end = value.length();
        while (start < end && space(value.codePointAt(start))) start += Character.charCount(value.codePointAt(start));
        while (end > start && space(value.codePointBefore(end))) end -= Character.charCount(value.codePointBefore(end));
        if (start == end) return null;
        String label = value.substring(start, end);
        int count = 0;
        boolean visible = false;
        for (int offset = 0; offset < label.length();) {
            int cp = label.codePointAt(offset);
            if (++count > MAX_CODE_POINTS || Character.isISOControl(cp) ||
                    cp >= 0xD800 && cp <= 0xDFFF || cp == 0x2028 || cp == 0x2029 ||
                    cp >= 0x202A && cp <= 0x202E || cp >= 0x2066 && cp <= 0x2069 ||
                    cp == 0x200E || cp == 0x200F || cp == 0x061C || cp == 0xFEFF) return null;
            int type = Character.getType(cp);
            if (type == Character.FORMAT && cp != 0x200C && cp != 0x200D) return null;
            if (!space(cp) && type != Character.FORMAT && type != Character.NON_SPACING_MARK &&
                    type != Character.ENCLOSING_MARK && type != Character.COMBINING_SPACING_MARK) visible = true;
            offset += Character.charCount(cp);
        }
        return visible ? label : null;
    }

    private static boolean space(int cp) {
        // Newlines are invalid even when present only at an edge.
        return cp != '\n' && cp != '\r' && cp != '\t' && Character.getType(cp) == Character.SPACE_SEPARATOR;
    }
}
