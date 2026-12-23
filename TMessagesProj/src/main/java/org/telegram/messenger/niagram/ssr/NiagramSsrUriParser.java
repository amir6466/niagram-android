package org.telegram.messenger.niagram.ssr;

import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.net.IDN;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Standalone staged parser for the audited SSR subset, not an app Kind/backend integration.
 * No DNS or URL dereferencing. All errors contain a category only, never imported text.
 */
public final class NiagramSsrUriParser {
    public static final int MAX_SOURCE_CHARS = 32768;
    public static final int MAX_PAYLOAD_BYTES = 24576;
    public static final int MAX_PASSWORD_BYTES = 64;
    public static final int MAX_PARAM_BYTES = 2048;
    public static final int MAX_LABEL_BYTES = 256;
    public enum Reason { INVALID, TOO_LARGE, UNSUPPORTED, OWNER }
    public static final class Invalid extends Exception {
        public final Reason reason;
        Invalid(Reason reason) { super(reason.name()); this.reason = reason; }
    }
    public static final Set<String> CIPHERS = set(
            "none", "table", "rc4", "rc4-md5-6", "rc4-md5",
            "aes-128-cfb", "aes-192-cfb", "aes-256-cfb",
            "aes-128-ctr", "aes-192-ctr", "aes-256-ctr", "bf-cfb",
            "camellia-128-cfb", "camellia-192-cfb", "camellia-256-cfb",
            "salsa20", "chacha20", "chacha20-ietf",
            "aes-128-gcm", "aes-192-gcm", "aes-256-gcm", "chacha20-ietf-poly1305", "xchacha20-ietf-poly1305");
    public static final Set<String> PROTOCOLS = set(
            "origin", "verify_simple", "auth_simple", "auth_sha1", "auth_sha1_v2",
            "auth_sha1_v4", "auth_aes128_md5", "auth_aes128_sha1",
            "auth_chain_a", "auth_chain_b", "auth_chain_c", "auth_chain_d",
            "auth_chain_e", "auth_chain_f");
    public static final Set<String> OBFUSCATIONS = set(
            "plain", "http_simple", "http_post", "http_mix",
            "tls1.2_ticket_auth", "tls1.2_ticket_fastauth");
    private static final Set<String> QUERY = set(
            "obfsparam", "protoparam", "remarks", "group", "udpport", "uot", "ot_enable");
    private NiagramSsrUriParser() { }
    private static Set<String> set(String... values) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(values)));
    }
    private static Invalid invalid() { return new Invalid(Reason.INVALID); }
    private static Invalid unsupported() { return new Invalid(Reason.UNSUPPORTED); }
    private static Invalid large() { return new Invalid(Reason.TOO_LARGE); }

    public static NiagramSsrProfile parse(String text, int account, long owner) throws Invalid {
        if (account < 0 || account >= 100 || owner <= 0) throw new Invalid(Reason.OWNER);
        if (text == null || text.isEmpty()) throw invalid();
        if (text.length() > MAX_SOURCE_CHARS) throw large();
        if (!text.startsWith("ssr://")) throw unsupported();
        String payload = decode64(text.substring(6), MAX_PAYLOAD_BYTES, false);
        text(payload, MAX_PAYLOAD_BYTES, false);
        int slash = payload.indexOf('/');
        String main = slash < 0 ? payload : payload.substring(0, slash);
        String query = "";
        if (slash >= 0) {
            String suffix = payload.substring(slash + 1);
            if (!suffix.isEmpty()) {
                if (suffix.charAt(0) != '?') throw invalid();
                query = suffix.substring(1);
            }
        }
        if (main.indexOf('?') >= 0 || main.indexOf('#') >= 0) throw invalid();
        // Split five fields from the right, leaving all IPv6 colons inside host.
        String[] fields = new String[6];
        int end = main.length();
        for (int field = 5; field >= 1; field--) {
            int colon = main.lastIndexOf(':', end - 1);
            if (colon < 1) throw invalid();
            fields[field] = main.substring(colon + 1, end);
            end = colon;
        }
        fields[0] = main.substring(0, end);
        String host = host(fields[0]);
        int port = port(fields[1]);
        String protocol = choice(fields[2], PROTOCOLS);
        String method = choice(fields[3], CIPHERS);
        String obfs = choice(fields[4], OBFUSCATIONS);
        String password = decode64(fields[5], MAX_PASSWORD_BYTES, false);
        text(password, MAX_PASSWORD_BYTES, false);
        Map<String, String> options = query(query);
        for (String flag : Arrays.asList("udpport", "uot", "ot_enable")) {
            if (options.containsKey(flag) && !"0".equals(options.get(flag))) throw unsupported();
        }
        String protocolParam = parameter(options, "protoparam", MAX_PARAM_BYTES);
        String obfsParam = parameter(options, "obfsparam", MAX_PARAM_BYTES);
        if ((method.endsWith("-gcm") || method.endsWith("-poly1305"))
                && (!"origin".equals(protocol) || !"plain".equals(obfs) || !protocolParam.isEmpty() || !obfsParam.isEmpty())) throw unsupported();
        String name = label(parameter(options, "remarks", MAX_LABEL_BYTES));
        String group = label(parameter(options, "group", MAX_LABEL_BYTES));
        if (name.isEmpty()) name = "SSR";
        return new NiagramSsrProfile(null, name, group, account, owner, text, host,
                port, protocol, method, obfs, password, protocolParam, obfsParam);
    }

    static String encode(NiagramSsrProfile profile) throws Invalid {
        String payload = profile.host + ":" + profile.remotePort + ":" + profile.protocol
                + ":" + profile.method + ":" + profile.obfs + ":" + encode64(profile.password)
                + "/?obfsparam=" + encode64(profile.obfsParam)
                + "&protoparam=" + encode64(profile.protocolParam)
                + "&remarks=" + encode64(profile.name) + "&group=" + encode64(profile.group);
        String uri = "ssr://" + encode64(payload);
        if (uri.length() > MAX_SOURCE_CHARS) throw large();
        return uri;
    }

    private static String parameter(Map<String, String> options, String key, int maximum)
            throws Invalid {
        if (!options.containsKey(key)) return "";
        String value = decode64(options.get(key), maximum, true);
        text(value, maximum, true);
        return value;
    }

    static String label(String value) throws Invalid {
        text(value, MAX_LABEL_BYTES, true);
        if (value.codePointCount(0, value.length()) > 80) throw large();
        return value.trim();
    }

    private static String choice(String value, Set<String> allowed) throws Invalid {
        if (value.isEmpty() || value.length() > 40 || !value.matches("[A-Za-z0-9_.-]+")) {
            throw invalid();
        }
        String choice = value.toLowerCase(Locale.ROOT);
        if (!allowed.contains(choice)) throw unsupported();
        return choice;
    }

    private static int port(String value) throws Invalid {
        if (!value.matches("[1-9][0-9]{0,4}")) throw invalid();
        int port = Integer.parseInt(value);
        if (port > 65535) throw invalid();
        return port;
    }

    private static String host(String value) throws Invalid {
        text(value, 1024, false);
        boolean bracketed = value.startsWith("[") && value.endsWith("]");
        if (bracketed) value = value.substring(1, value.length() - 1);
        if (value.indexOf(':') >= 0) {
            if (value.length() > 45 || !validIpv6(value)) throw invalid();
            return value.toLowerCase(Locale.ROOT);
        }
        if (bracketed || value.indexOf('[') >= 0 || value.indexOf(']') >= 0) throw invalid();
        if (value.matches("[0-9.]+")) {
            if (!validIpv4(value)) throw invalid();
            return value;
        }
        try {
            String ascii = IDN.toASCII(value, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
            if (ascii.endsWith(".")) ascii = ascii.substring(0, ascii.length() - 1);
            if (ascii.isEmpty() || ascii.length() > 253) throw invalid();
            // A Unicode DNS spelling must not become an ambiguous numeric address after IDNA.
            if (ascii.matches("[0-9.]+")) throw invalid();
            for (String label : ascii.split("\\.", -1)) {
                if (label.isEmpty() || label.length() > 63) throw invalid();
            }
            return ascii;
        } catch (IllegalArgumentException e) {
            throw invalid();
        }
    }

    private static boolean validIpv4(String value) {
        String[] octets = value.split("\\.", -1);
        if (octets.length != 4) return false;
        for (String octet : octets) {
            if (!octet.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(octet) > 255) {
                return false;
            }
        }
        return true;
    }

    private static boolean validIpv6(String value) {
        if (value.indexOf('%') >= 0 || value.indexOf("::") != value.lastIndexOf("::")
                || value.contains(":::")) return false;
        int compression = value.indexOf("::");
        String left = compression < 0 ? value : value.substring(0, compression);
        String right = compression < 0 ? "" : value.substring(compression + 2);
        if ((!left.isEmpty() && (left.startsWith(":") || left.endsWith(":")))
                || (!right.isEmpty() && (right.startsWith(":") || right.endsWith(":")))) {
            return false;
        }
        String joined = left + (!left.isEmpty() && !right.isEmpty() ? ":" : "") + right;
        String[] parts = joined.isEmpty() ? new String[0] : joined.split(":", -1);
        int groups = 0;
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (part.contains(".")) {
                // IPv4 may only occupy the last 32 bits, never precede compressed zeros.
                if (i != parts.length - 1 || value.endsWith("::") || !validIpv4(part)) return false;
                groups += 2;
            } else {
                if (!part.matches("[0-9a-fA-F]{1,4}")) return false;
                groups++;
            }
        }
        return compression < 0 ? groups == 8 : groups < 8;
    }

    private static Map<String, String> query(String value) throws Invalid {
        Map<String, String> options = new LinkedHashMap<>();
        if (value.isEmpty()) return options;
        if (value.length() > 16384) throw large();
        for (String entry : value.split("&", -1)) {
            int equals = entry.indexOf('=');
            if (equals <= 0) throw invalid();
            String key = percent(entry.substring(0, equals));
            String decoded = percent(entry.substring(equals + 1));
            if (!key.matches("[a-z_]{1,32}")) throw invalid();
            if (options.containsKey(key)) throw invalid();
            if (!QUERY.contains(key)) throw unsupported();
            if (options.size() >= 7) throw large();
            options.put(key, decoded);
        }
        return options;
    }

    private static String percent(String value) throws Invalid {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int i = 0; i < value.length();) {
            char c = value.charAt(i);
            if (c == '%') {
                if (i + 2 >= value.length()) throw invalid();
                int a = hex(value.charAt(i + 1)), b = hex(value.charAt(i + 2));
                if (a < 0 || b < 0) throw invalid();
                bytes.write((a << 4) | b);
                i += 3;
            } else {
                int count = Character.isHighSurrogate(c) ? 2 : 1;
                if (Character.isLowSurrogate(c) || (count == 2 && (i + 1 >= value.length()
                        || !Character.isLowSurrogate(value.charAt(i + 1))))) throw invalid();
                byte[] encoded = utf8(value.substring(i, i + count));
                bytes.write(encoded, 0, encoded.length);
                i += count;
            }
        }
        return strictUtf8(bytes.toByteArray());
    }

    private static int hex(char value) {
        if (value >= '0' && value <= '9') return value - '0';
        if (value >= 'a' && value <= 'f') return value - 'a' + 10;
        if (value >= 'A' && value <= 'F') return value - 'A' + 10;
        return -1;
    }

    private static String decode64(String value, int maximum, boolean allowEmpty) throws Invalid {
        if (value.isEmpty()) {
            if (allowEmpty) return "";
            throw invalid();
        }
        if (value.length() > ((maximum + 2) / 3) * 4) throw large();
        if (!value.matches("[A-Za-z0-9_-]+={0,2}")) throw invalid();
        int pad = value.indexOf('=');
        String unpadded = pad < 0 ? value : value.substring(0, pad);
        int expected = (4 - unpadded.length() % 4) % 4;
        if (expected == 3 || (pad >= 0 && value.length() - pad != expected)) throw invalid();
        try {
            byte[] decoded = Base64.decode(value.replace('-', '+').replace('_', '/'), Base64.DEFAULT);
            if (decoded.length > maximum) throw large();
            String canonical = Base64.encodeToString(decoded,
                    Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            if (!canonical.equals(unpadded)) throw invalid();
            return strictUtf8(decoded);
        } catch (IllegalArgumentException e) {
            throw invalid();
        }
    }

    private static String encode64(String value) throws Invalid {
        return Base64.encodeToString(utf8(value), Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }

    private static void text(String value, int maximum, boolean allowEmpty) throws Invalid {
        if (value == null || (!allowEmpty && value.isEmpty())) throw invalid();
        if (utf8(value).length > maximum) throw large();
        for (int i = 0; i < value.length();) {
            int cp = value.codePointAt(i);
            int type = Character.getType(cp);
            if (Character.isISOControl(cp) || (type == Character.FORMAT && cp != 0x200c && cp != 0x200d)
                    || cp == 0x2028 || cp == 0x2029) throw invalid();
            i += Character.charCount(cp);
        }
    }

    private static byte[] utf8(String value) throws Invalid {
        try {
            ByteBuffer buffer = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(value));
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            return bytes;
        } catch (CharacterCodingException e) {
            throw invalid();
        }
    }

    private static String strictUtf8(byte[] value) throws Invalid {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(value)).toString();
        } catch (CharacterCodingException e) {
            throw invalid();
        }
    }
}
