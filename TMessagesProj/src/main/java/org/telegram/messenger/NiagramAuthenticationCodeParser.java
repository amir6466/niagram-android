package org.telegram.messenger;

import java.util.ArrayList;
import java.util.List;
import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Output semantics of TDLib find_authentication_codes; no message or transport access. */
public final class NiagramAuthenticationCodeParser {
    private static final Pattern SERVICE_LOGIN_HEADER = Pattern.compile(
            "(?iu)\\A\\s*(?:(?:your )?(?:telegram )?login code|کد ورود(?: شما| به تلگرام)?|کد ورود به حساب(?: شما)?|код (?:для )?входа)"
                    + "\\s*[:：]\\s*([0-9](?:-?[0-9]){4,6})(?=[.!۔\\s]|$)");

    private NiagramAuthenticationCodeParser() { }

    public static List<String> find(String text) {
        ArrayList<String> result = new ArrayList<>();
        append(text, result);
        return result;
    }

    /** Dated service notifications also carry unrelated notices, so require a login heading. */
    public static List<String> findServiceNotice(String text) {
        if (text == null || text.length() > 4096) return Collections.emptyList();
        Matcher header = SERVICE_LOGIN_HEADER.matcher(text);
        return header.find() ? Collections.singletonList(header.group(1).replace("-", "")) : Collections.emptyList();
    }

    public static void append(String text, List<String> result) {
        if (text == null || result == null) throw new IllegalArgumentException("Missing parser input");
        for (int i = 0; i < text.length(); i++) {
            if (digit(text.charAt(i))) {
                StringBuilder code = new StringBuilder();
                while (i < text.length()) {
                    char value = text.charAt(i);
                    if (digit(value)) {
                        code.append(value);
                        i++;
                        continue;
                    }
                    if (value == '-') {
                        i++;
                        continue;
                    }
                    break;
                }
                if (code.length() >= 5 && code.length() <= 7) result.add(code.toString());
            }
        }
    }

    private static boolean digit(char value) { return value >= '0' && value <= '9'; }
}
