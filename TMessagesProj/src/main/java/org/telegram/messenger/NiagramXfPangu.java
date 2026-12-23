/* Adapted from Vinta Chen (2014), modified by qwq233 (2023), pinned NagramXF Pangu.kt.
 * Exact regex semantics retained; Java port avoids adding Kotlin to the native Niagram module.
 */
package org.telegram.messenger;

import java.util.regex.Pattern;

public final class NiagramXfPangu {
    private static final String SPACE = "\u2009";
    private static final Pattern CJK_ANS = Pattern.compile("([\\p{InHiragana}\\p{InKatakana}\\p{InBopomofo}\\p{InCJKCompatibilityIdeographs}\\p{InCJKUnifiedIdeographs}])([a-z0-9`~@\\$%\\^&\\*\\-_\\+=\\|\\\\/])", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANS_CJK = Pattern.compile("([a-z0-9`~!\\$%\\^&\\*\\-_\\+=\\|\\\\;:,\\./\\?])([\\p{InHiragana}\\p{InKatakana}\\p{InBopomofo}\\p{InCJKCompatibilityIdeographs}\\p{InCJKUnifiedIdeographs}])", Pattern.CASE_INSENSITIVE);
    private static final Pattern CJK_QUOTE = Pattern.compile("([\\p{InHiragana}\\p{InKatakana}\\p{InBopomofo}\\p{InCJKCompatibilityIdeographs}\\p{InCJKUnifiedIdeographs}])([\"'])");
    private static final Pattern QUOTE_CJK = Pattern.compile("([\"'])([\\p{InHiragana}\\p{InKatakana}\\p{InBopomofo}\\p{InCJKCompatibilityIdeographs}\\p{InCJKUnifiedIdeographs}])");
    private static final Pattern FIX_QUOTE = Pattern.compile("([\"'])(\\s*)(.+?)(\\s*)([\"'])");
    private static final Pattern CJK_BRACKET_CJK = Pattern.compile("([\\p{InHiragana}\\p{InKatakana}\\p{InBopomofo}\\p{InCJKCompatibilityIdeographs}\\p{InCJKUnifiedIdeographs}])([\\({\\[]+(.*?)[\\)}\\]]+)([\\p{InHiragana}\\p{InKatakana}\\p{InBopomofo}\\p{InCJKCompatibilityIdeographs}\\p{InCJKUnifiedIdeographs}])");
    private static final Pattern CJK_BRACKET = Pattern.compile("([\\p{InHiragana}\\p{InKatakana}\\p{InBopomofo}\\p{InCJKCompatibilityIdeographs}\\p{InCJKUnifiedIdeographs}])([\\(\\){}\\[\\]<>])");
    private static final Pattern BRACKET_CJK = Pattern.compile("([\\(\\){}\\[\\]<>])([\\p{InHiragana}\\p{InKatakana}\\p{InBopomofo}\\p{InCJKCompatibilityIdeographs}\\p{InCJKUnifiedIdeographs}])");
    private static final Pattern FIX_BRACKET = Pattern.compile("([(\\({\\[)]+)(\\s*)(.+?)(\\s*)([\\)}\\]]+)");
    private static final Pattern CJK_HASH = Pattern.compile("([\\p{InHiragana}\\p{InKatakana}\\p{InBopomofo}\\p{InCJKCompatibilityIdeographs}\\p{InCJKUnifiedIdeographs}])(#(\\S+))");
    private static final Pattern HASH_CJK = Pattern.compile("((\\S+)#)([\\p{InHiragana}\\p{InKatakana}\\p{InBopomofo}\\p{InCJKCompatibilityIdeographs}\\p{InCJKUnifiedIdeographs}])");
    private NiagramXfPangu() {}

    private static boolean whitespace(char value) {
        return Character.isWhitespace(value) || Character.isSpaceChar(value);
    }
    public static String spacingText(String text) {
        if (text == null || text.isEmpty() || text.length() > 65536) return text;
        if (text.indexOf("://") < 0) return plain(text);
        StringBuilder result = new StringBuilder(text.length());
        int cursor = 0, separator;
        // Iteration preserves trailing whitespace and avoids recursive stack growth on many URLs.
        while ((separator = text.indexOf("://", cursor)) >= 0) {
            int start = separator, end = separator + 3;
            while (start > cursor && !whitespace(text.charAt(start - 1))) start--;
            while (end < text.length() && !whitespace(text.charAt(end))) end++;
            result.append(plain(text.substring(cursor, start)));
            result.append(text, start, end); cursor = end;
        }
        result.append(plain(text.substring(cursor)));
        return result.toString();
    }
    private static String plain(String text) {
        text = CJK_QUOTE.matcher(text).replaceAll("$1" + SPACE + "$2");
        text = QUOTE_CJK.matcher(text).replaceAll("$1" + SPACE + "$2");
        text = FIX_QUOTE.matcher(text).replaceAll("$1$3$5");
        String old = text;
        text = CJK_BRACKET_CJK.matcher(text).replaceAll("$1" + SPACE + "$2" + SPACE + "$4");
        if (old.equals(text)) {
            text = CJK_BRACKET.matcher(text).replaceAll("$1" + SPACE + "$2");
            text = BRACKET_CJK.matcher(text).replaceAll("$1" + SPACE + "$2");
        }
        text = FIX_BRACKET.matcher(text).replaceAll("$1$3$5");
        text = CJK_HASH.matcher(text).replaceAll("$1" + SPACE + "$2");
        text = HASH_CJK.matcher(text).replaceAll("$1" + SPACE + "$3");
        text = CJK_ANS.matcher(text).replaceAll("$1" + SPACE + "$2");
        return ANS_CJK.matcher(text).replaceAll("$1" + SPACE + "$2");
    }
}
