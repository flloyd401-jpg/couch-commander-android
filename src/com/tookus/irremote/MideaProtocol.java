package com.tookus.irremote;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Midea M-Smart humidifier (type FD) / dehumidifier (type A1):
 * LAN discovery, MSmartHome (SmartHome) cloud sign-in helpers used
 * ONLY to fetch the per-device local token/key, and the local LAN
 * control protocol (V2 plain / V3 8370-authenticated).
 *
 * Pure byte/string logic -- no org.json, no Android -- so the host
 * test (tools/TestMidea.java) compiles it directly. MainActivity
 * owns HTTP, sockets, UI and secret storage. Passwords and
 * token/key values are never logged or returned in messages here.
 * Protocol shape follows the public midea-lan / midea-local
 * research for the SmartHome cloud (app_id 1010). */
public final class MideaProtocol {
    private MideaProtocol() {}

    // ---------- SmartHome cloud constants (public app identity) ----------
    public static final String APP_ID = "1010";
    public static final String APP_KEY =
            "ac21b9f9cbfe4ca5a88562ef25e2b768";
    public static final String IOT_KEY = "meicloud";
    public static final String HMAC_KEY = "PROD_VnoClJI9aikS8dyy";
    public static final String DEFAULT_API_BASE =
            "https://mp-prod.appsmb.com/mas/v5/app/proxy";

    public static final int TYPE_HUMIDIFIER = 0xFD;
    public static final int TYPE_DEHUMIDIFIER = 0xA1;
    public static final int TYPE_PURIFIER = 0xFC;
    public static final int DEFAULT_PORT = 6444;

    // ---------- discovery ----------
    public static byte[] broadcastMessage() {
        int[] v = {0x5A,0x5A,0x01,0x11,0x48,0x00,0x92,0,0,0,0,0,0,0,
                0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,
                0x7F,0x75,0xBD,0x6B,0x3E,0x4F,0x8B,0x76,0x2E,0x84,0x9C,
                0x6E,0x57,0x8D,0x65,0x90,0x03,0x6E,0x9D,0x43,0x42,0xA5,
                0x0F,0x1F,0x56,0x9E,0xB8,0xEC,0x91,0x8E,0x92,0xE5};
        byte[] b = new byte[v.length];
        for (int i = 0; i < v.length; i++) b[i] = (byte) v[i];
        return b;
    }
    public static String typeLabel(int t) {
        return t == TYPE_HUMIDIFIER ? "Humidifier"
                : t == TYPE_DEHUMIDIFIER ? "Dehumidifier"
                : t == TYPE_PURIFIER ? "Air purifier"
                : "Midea appliance";
    }
    public static boolean isHumidifierType(int t) {
        return t == TYPE_HUMIDIFIER || t == TYPE_DEHUMIDIFIER;
    }
    public static boolean looksLikeHumidifier(String s) {
        if (s == null) return false;
        String x = s.toLowerCase(Locale.US);
        return x.contains("humidifier") || x.contains("dehumidifier")
                || x.contains("humidistat");
    }
    /** Normalize a cloud/LAN type string ("fd", "0xFD", "00A1") to
     * upper-case hex without leading zeros ("FD", "A1"). */
    public static String normalizeType(String s) {
        if (s == null) return "";
        String x = s.trim().toUpperCase(Locale.US);
        if (x.startsWith("0X")) x = x.substring(2);
        int i = 0;
        while (i < x.length() - 1 && x.charAt(i) == '0') i++;
        return x.substring(i);
    }
    public static int typeFromHex(String s) {
        try {
            String x = normalizeType(s);
            return x.isEmpty() ? 0 : Integer.parseInt(x, 16);
        } catch (Exception e) { return 0; }
    }

    /** Parse a discovery reply ->
     * {typeHex,label,model,protocol,port,ssid,deviceId,sn,subtype}
     * or null. Port is little-endian reply[4..7] (v7.49 read it
     * big-endian-ish and showed 11289 for the real 6444).
     * deviceId is the 6-byte little-endian id at outer[20:26]
     * (after stripping the 8370 8-byte header on V3); sn is
     * reply[8:40]; subtype LE16 at reply[57+ssidLen] when present. */
    public static String[] parseDiscovery(byte[] d, int len) {
        try {
            if (d == null || len < 104 || len > d.length) return null;
            int protocol;
            byte[] data;
            if ((d[0] & 0xFF) == 0x5A && (d[1] & 0xFF) == 0x5A) {
                protocol = 2;
                data = Arrays.copyOf(d, len);
            } else if ((d[0] & 0xFF) == 0x83
                    && (d[1] & 0xFF) == 0x70) {
                protocol = 3;
                data = Arrays.copyOfRange(d, 8, len - 16);
            } else return null;
            if (data.length < 72) return null;
            long deviceId = 0;
            if (data.length >= 26)
                for (int i = 5; i >= 0; i--)
                    deviceId = (deviceId << 8) | (data[20 + i] & 0xFFL);
            byte[] enc = Arrays.copyOfRange(data, 40,
                    data.length - 16);
            byte[] reply = aesEcbDecrypt(enc, discoveryKey());
            reply = unpadPkcs7(reply, false);
            if (reply.length <= 41) return null;
            int ssidLen = reply[40] & 0xFF;
            if (41 + ssidLen > reply.length) return null;
            String ssid = new String(reply, 41, ssidLen,
                    StandardCharsets.US_ASCII);
            String[] parts = ssid.split("_");
            if (parts.length < 2) return null;
            int type = Integer.parseInt(parts[1], 16);
            int port = 0;
            if (reply.length >= 8)
                for (int i = 3; i >= 0; i--)
                    port = (port << 8) | (reply[4 + i] & 0xFF);
            if (port <= 0 || port > 65535) port = DEFAULT_PORT;
            String model = reply.length >= 25
                    ? asciiTrim(reply, 17, 8) : "";
            String sn = reply.length > 8
                    ? asciiTrim(reply, 8,
                            Math.min(32, reply.length - 8)) : "";
            String subtype = "";
            int subAt = 57 + ssidLen;
            if (subAt + 1 < reply.length)
                subtype = Integer.toString((reply[subAt] & 0xFF)
                        | ((reply[subAt + 1] & 0xFF) << 8));
            return new String[]{
                    Integer.toHexString(type).toUpperCase(Locale.US),
                    typeLabel(type), model, Integer.toString(protocol),
                    Integer.toString(port), ssid,
                    Long.toString(deviceId), sn, subtype};
        } catch (Exception e) { return null; }
    }
    static String asciiTrim(byte[] b, int off, int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = off; i < off + len && i < b.length; i++) {
            int c = b[i] & 0xFF;
            if (c >= 32 && c < 127) sb.append((char) c);
        }
        return sb.toString().trim();
    }
    public static byte[] discoveryKey() {
        return unhex("6a92ef406bad2f0359baad994171ea6d");
    }
    static byte[] md5Salt() {
        // bytes.fromhex in the reference: the decoded ASCII string.
        return unhex("78686469776a6e6368656b643464353132636864"
                + "6a783564386534633339344432443753");
    }

    // ---------- hex / hashes / AES ----------
    public static String hex(byte[] b) {
        if (b == null) return "";
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte v : b) {
            sb.append(Character.forDigit((v >> 4) & 0xF, 16));
            sb.append(Character.forDigit(v & 0xF, 16));
        }
        return sb.toString();
    }
    public static byte[] unhex(String s) {
        if (s == null) return new byte[0];
        String x = s.trim();
        if ((x.length() & 1) != 0) x = "0" + x;
        byte[] out = new byte[x.length() / 2];
        for (int i = 0; i < out.length; i++)
            out[i] = (byte) Integer.parseInt(
                    x.substring(i * 2, i * 2 + 2), 16);
        return out;
    }
    public static boolean isHex(String s) {
        if (s == null || s.isEmpty() || (s.length() & 1) != 0)
            return false;
        for (int i = 0; i < s.length(); i++)
            if (Character.digit(s.charAt(i), 16) < 0) return false;
        return true;
    }
    public static byte[] sha256(byte[] b) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(b);
    }
    public static String sha256Hex(String s) {
        try {
            return hex(sha256(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { return ""; }
    }
    public static String md5Hex(String s) {
        try {
            return hex(MessageDigest.getInstance("MD5")
                    .digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { return ""; }
    }
    public static byte[] md5(byte[] b) throws Exception {
        return MessageDigest.getInstance("MD5").digest(b);
    }
    public static String hmacSha256Hex(String key, String msg) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(
                    key.getBytes(StandardCharsets.US_ASCII),
                    "HmacSHA256"));
            return hex(mac.doFinal(
                    msg.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { return ""; }
    }
    public static byte[] aesEcbEncrypt(byte[] plain, byte[] key)
            throws Exception {
        Cipher c = Cipher.getInstance("AES/ECB/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"));
        return c.doFinal(padPkcs7(plain));
    }
    public static byte[] aesEcbDecrypt(byte[] cipher, byte[] key)
            throws Exception {
        Cipher c = Cipher.getInstance("AES/ECB/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"));
        return c.doFinal(cipher);
    }
    public static byte[] aesCbcEncrypt(byte[] plain, byte[] key,
                                       byte[] iv) throws Exception {
        Cipher c = Cipher.getInstance("AES/CBC/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                new IvParameterSpec(iv));
        return c.doFinal(padPkcs7(plain));
    }
    /** CBC encrypt with no padding; plain must be block-aligned. */
    public static byte[] aesCbcEncryptRaw(byte[] plain, byte[] key,
                                          byte[] iv) throws Exception {
        Cipher c = Cipher.getInstance("AES/CBC/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                new IvParameterSpec(iv));
        return c.doFinal(plain);
    }
    public static byte[] aesCbcDecryptRaw(byte[] cipher, byte[] key,
                                          byte[] iv) throws Exception {
        Cipher c = Cipher.getInstance("AES/CBC/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                new IvParameterSpec(iv));
        return c.doFinal(cipher);
    }
    public static byte[] padPkcs7(byte[] b) {
        int pad = 16 - (b.length % 16);
        byte[] out = Arrays.copyOf(b, b.length + pad);
        for (int i = b.length; i < out.length; i++)
            out[i] = (byte) pad;
        return out;
    }
    /** Strip PKCS7 padding when it checks out. Strict mode throws
     * on bad padding; tolerant mode returns the input unchanged
     * (discovery replies). */
    public static byte[] unpadPkcs7(byte[] b, boolean strict)
            throws Exception {
        if (b == null || b.length == 0) {
            if (strict) throw new Exception("empty padded data");
            return b == null ? new byte[0] : b;
        }
        int pad = b[b.length - 1] & 0xFF;
        boolean ok = pad >= 1 && pad <= 16 && pad <= b.length;
        if (ok)
            for (int i = b.length - pad; i < b.length; i++)
                if ((b[i] & 0xFF) != pad) { ok = false; break; }
        if (!ok) {
            if (strict) throw new Exception("bad PKCS7 padding");
            return b;
        }
        return Arrays.copyOf(b, b.length - pad);
    }

    // ---------- SmartHome cloud request building ----------
    public static String deviceIdForAccount(String account) {
        String h = sha256Hex("Hello, " + account + "!");
        return h.length() >= 16 ? h.substring(0, 16) : h;
    }
    public static String stampUtc(long millis) {
        SimpleDateFormat f = new SimpleDateFormat("yyyyMMddHHmmss",
                Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(millis));
    }
    public static String reqIdRandom() {
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        return hex(b);
    }
    public static String jsonEscape(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (c < 0x20)
                        sb.append(String.format(Locale.US,
                                "\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.toString();
    }
    /** General fields in library order, without braces. uid null
     * renders as JSON null (pre-login); clientTypeJson is the raw
     * JSON value ("\"1\"" normally, "8" for the router call). */
    public static String generalJson(String account, String uid,
                                     String stamp, String reqId,
                                     String clientTypeJson) {
        return "\"src\":\"" + APP_ID + "\",\"format\":\"2\""
                + ",\"stamp\":\"" + stamp + "\""
                + ",\"platformId\":\"1\""
                + ",\"deviceId\":\""
                + deviceIdForAccount(account) + "\""
                + ",\"reqId\":\"" + reqId + "\""
                + ",\"uid\":" + (uid == null ? "null"
                        : "\"" + jsonEscape(uid) + "\"")
                + ",\"clientType\":" + clientTypeJson
                + ",\"appId\":\"" + APP_ID + "\""
                + ",\"language\":\"en_US\"";
    }
    public static String generalJson(String account, String uid,
                                     String stamp, String reqId) {
        return generalJson(account, uid, stamp, reqId, "\"1\"");
    }
    /** Wrap general fields + extra fields (leading comma) as a body. */
    public static String cloudBody(String account, String uid,
                                   String stamp, String reqId,
                                   String extraJson) {
        return "{" + generalJson(account, uid, stamp, reqId)
                + (extraJson == null ? "" : extraJson) + "}";
    }
    public static String sign(String body, String random) {
        return hmacSha256Hex(HMAC_KEY, IOT_KEY + body + random);
    }
    public static String authorizationHeader() {
        return "Basic " + base64((APP_KEY + ":" + IOT_KEY)
                .getBytes(StandardCharsets.US_ASCII));
    }
    public static String base64(byte[] b) {
        final String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
                + "abcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < b.length; i += 3) {
            int n = Math.min(3, b.length - i);
            int v = 0;
            for (int j = 0; j < 3; j++)
                v = (v << 8) | (j < n ? b[i + j] & 0xFF : 0);
            sb.append(abc.charAt((v >> 18) & 63));
            sb.append(abc.charAt((v >> 12) & 63));
            sb.append(n > 1 ? abc.charAt((v >> 6) & 63) : '=');
            sb.append(n > 2 ? abc.charAt(v & 63) : '=');
        }
        return sb.toString();
    }
    /** Account encrypted for /v1/unitcenter/router/user/name:
     * AES-CBC, key/iv are ASCII halves of sha256(app_key) hex. */
    public static String encryptAccountForRoute(String account)
            throws Exception {
        String h = sha256Hex(APP_KEY);
        byte[] key = h.substring(0, 16)
                .getBytes(StandardCharsets.US_ASCII);
        byte[] iv = h.substring(16, 32)
                .getBytes(StandardCharsets.US_ASCII);
        return hex(aesCbcEncrypt(
                account.getBytes(StandardCharsets.UTF_8), key, iv));
    }
    public static String encryptPassword(String loginId,
                                         String password) {
        return sha256Hex(loginId + sha256Hex(password) + APP_KEY);
    }
    public static String iamPassword(String loginId,
                                     String password) {
        return sha256Hex(loginId
                + md5Hex(md5Hex(password)) + APP_KEY);
    }
    /** Full /mj/user/login body. iotData is the general fields
     * minus uid plus iampwd/loginAccount/password; the password
     * itself never appears, only its hashes. */
    public static String loginBody(String account, String password,
                                   String loginId, String stamp,
                                   String reqId) {
        String iot = generalJson(account, null, stamp, reqId)
                .replace(",\"uid\":null", "");
        return "{\"iotData\":{" + iot
                + ",\"iampwd\":\""
                + iamPassword(loginId, password) + "\""
                + ",\"loginAccount\":\"" + jsonEscape(account) + "\""
                + ",\"password\":\""
                + encryptPassword(loginId, password) + "\"}"
                + ",\"data\":{\"appKey\":\"" + APP_KEY + "\""
                + ",\"deviceId\":\""
                + deviceIdForAccount(account) + "\""
                + ",\"platform\":\"2\"}"
                + ",\"stamp\":\"" + stamp + "\"}";
    }
    /** Derive the SN-decryption AES key/iv from the login reply's
     * accessToken / randomData. Returns {aesKey, aesIv}. */
    public static byte[][] aesKeysFromLogin(String accessToken,
                                            String randomData)
            throws Exception {
        String h = sha256Hex(APP_KEY);
        byte[] tmpKey = h.substring(0, 16)
                .getBytes(StandardCharsets.US_ASCII);
        byte[] tmpIv = h.substring(16, 32)
                .getBytes(StandardCharsets.US_ASCII);
        byte[] key = keyMaterial(accessToken, tmpKey, tmpIv, true);
        byte[] iv = keyMaterial(randomData, tmpKey, tmpIv, false);
        return new byte[][]{key, iv};
    }
    private static byte[] keyMaterial(String cipherHex, byte[] tmpKey,
                                      byte[] tmpIv, boolean isKey)
            throws Exception {
        byte[] raw = unpadPkcs7(aesCbcDecryptRaw(
                unhex(cipherHex), tmpKey, tmpIv), true);
        String ascii = new String(raw, StandardCharsets.US_ASCII)
                .replace("\0", "").trim();
        byte[] asciiBytes = ascii.getBytes(StandardCharsets.US_ASCII);
        if (isKey && (asciiBytes.length == 16
                || asciiBytes.length == 24
                || asciiBytes.length == 32))
            return asciiBytes;
        if (!isKey && asciiBytes.length == 16) return asciiBytes;
        if (isKey && (raw.length == 16 || raw.length == 24
                || raw.length == 32)) return raw;
        if (!isKey && raw.length == 16) return raw;
        if (!isKey && asciiBytes.length > 16)
            return Arrays.copyOf(asciiBytes, 16);
        throw new Exception("Midea login reply carried unusable "
                + "key material");
    }
    public static String decryptSn(String snHex, byte[] aesKey,
                                   byte[] aesIv) throws Exception {
        byte[] raw = unpadPkcs7(aesCbcDecryptRaw(
                unhex(snHex), aesKey, aesIv), false);
        return asciiTrim(raw, 0, raw.length);
    }
    /** udpid for getToken: sha256 of the 6-byte device id (method
     * 1 big-endian, method 2 little-endian), halves XORed. */
    public static String udpid(long deviceId, int method)
            throws Exception {
        byte[] b = new byte[6];
        for (int i = 0; i < 6; i++) {
            int shift = method == 1 ? (5 - i) * 8 : i * 8;
            b[i] = (byte) (deviceId >> shift);
        }
        byte[] h = sha256(b);
        byte[] x = new byte[16];
        for (int i = 0; i < 16; i++) x[i] = (byte) (h[i] ^ h[i + 16]);
        return hex(x);
    }
    /** masUrl from a router reply -> API base, kept intact like
     * the reference (midea-local keeps masUrl as-is and only
     * update_query(alias=...) per call): a regional masUrl may
     * carry meaningful query parts, so nothing is stripped
     * except a trailing slash on the path portion. apiUrl()
     * sets/replaces the alias query parameter per endpoint. */
    public static String apiBaseFromMasUrl(String masUrl) {
        if (masUrl == null) return "";
        String x = masUrl.trim();
        int q = x.indexOf('?');
        String path = q >= 0 ? x.substring(0, q) : x;
        String rest = q >= 0 ? x.substring(q) : "";
        while (path.endsWith("/") && !path.endsWith("://"))
            path = path.substring(0, path.length() - 1);
        return path + rest;
    }
    /** base (possibly a masUrl with its own query) + endpoint as
     * the alias query parameter, set/replaced in place: other
     * query parameters are preserved verbatim and in order, an
     * existing alias (empty or not) is replaced rather than
     * duplicated, and a fragment, if any, stays last. */
    public static String apiUrl(String base, String endpoint) {
        String b = (base == null || base.isEmpty())
                ? DEFAULT_API_BASE : base.trim();
        String fragment = "";
        int hash = b.indexOf('#');
        if (hash >= 0) {
            fragment = b.substring(hash);
            b = b.substring(0, hash);
        }
        int q = b.indexOf('?');
        String path = q >= 0 ? b.substring(0, q) : b;
        String query = q >= 0 ? b.substring(q + 1) : "";
        StringBuilder out = new StringBuilder(path);
        boolean aliasDone = false;
        if (!query.isEmpty()) {
            for (String param : query.split("&", -1)) {
                if (param.isEmpty()) continue;
                String key = param;
                int eq = param.indexOf('=');
                if (eq >= 0) key = param.substring(0, eq);
                if ("alias".equals(key)) {
                    if (aliasDone) continue;
                    param = "alias=" + endpoint;
                    aliasDone = true;
                }
                out.append(out.indexOf("?") < 0 ? '?' : '&')
                        .append(param);
            }
        }
        if (!aliasDone)
            out.append(out.indexOf("?") < 0 ? '?' : '&')
                    .append("alias=").append(endpoint);
        return out.append(fragment).toString();
    }
    /** First string value for a JSON key, or "". Small scanner for
     * flat fields (masUrl/code/msg); structured replies are parsed
     * with org.json in MainActivity. */
    public static String jsonStringField(String json, String key) {
        if (json == null) return "";
        String needle = "\"" + key + "\"";
        int at = 0;
        while (true) {
            at = json.indexOf(needle, at);
            if (at < 0) return "";
            int i = at + needle.length();
            while (i < json.length()
                    && Character.isWhitespace(json.charAt(i))) i++;
            if (i >= json.length() || json.charAt(i) != ':') {
                at += needle.length();
                continue;
            }
            i++;
            while (i < json.length()
                    && Character.isWhitespace(json.charAt(i))) i++;
            if (i >= json.length() || json.charAt(i) != '"') {
                at += needle.length();
                continue;
            }
            StringBuilder sb = new StringBuilder();
            i++;
            while (i < json.length()) {
                char c = json.charAt(i++);
                if (c == '"') return sb.toString();
                if (c == '\\' && i < json.length()) {
                    char e = json.charAt(i++);
                    switch (e) {
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'u':
                            if (i + 4 <= json.length()) {
                                try {
                                    sb.append((char) Integer.parseInt(
                                            json.substring(i, i + 4),
                                            16));
                                } catch (Exception ignored) {}
                                i += 4;
                            }
                            break;
                        default: sb.append(e);
                    }
                } else sb.append(c);
            }
            return sb.toString();
        }
    }
    public static int errorCode(String json) {
        if (json == null) return -1;
        String needle = "\"code\"";
        int at = json.indexOf(needle);
        if (at < 0) return -1;
        int i = at + needle.length();
        while (i < json.length() && json.charAt(i) != ':') i++;
        if (i >= json.length()) return -1;
        i++;
        while (i < json.length()
                && Character.isWhitespace(json.charAt(i))) i++;
        if (i < json.length() && json.charAt(i) == '"') i++;
        int start = i;
        if (i < json.length() && json.charAt(i) == '-') i++;
        while (i < json.length()
                && Character.isDigit(json.charAt(i))) i++;
        if (i == start) return -1;
        try {
            return Integer.parseInt(json.substring(start, i));
        } catch (Exception e) { return -1; }
    }
    public static String errorMsg(String json) {
        String m = jsonStringField(json, "msg");
        if (m.isEmpty()) m = jsonStringField(json, "message");
        return m;
    }
    /** Honest, plain-language cloud error. Never includes secrets. */
    public static String cloudErrorMessage(int code, String msg) {
        String tail = (msg == null || msg.trim().isEmpty())
                ? "" : " (Midea said: " + msg.trim() + ")";
        switch (code) {
            case 3102:
                return "Midea doesn't recognize that account (3102)"
                        + tail + ". It may have been migrated. Sign "
                        + "in with the MSmartHome / SmartHome account "
                        + "the humidifier was paired to; if it isn't "
                        + "in that app, pair it there first, then "
                        + "try again. A Google Home link alone "
                        + "isn't enough.";
            case 3201:
                return "That MSmartHome account doesn't own this "
                        + "humidifier (3201)" + tail + ". Sign in "
                        + "with the account it was paired to in the "
                        + "MSmartHome / SmartHome app, or re-pair it "
                        + "there under this account. A Google Home "
                        + "link alone isn't enough.";
            case 3004:
                return "Midea rejected the request as incomplete "
                        + "(3004)" + tail + ". Scan Wi-Fi again so "
                        + "the humidifier's device id is fresh, then "
                        + "re-link.";
            case 40002:
                // The login itself succeeded (the SmartHome app
                // even reports "logged in elsewhere"); Midea
                // allows one session at a time, so the app
                // signing back in invalidated ours before the
                // next cloud call. Never blame the credentials.
                return "Your MSmartHome session was replaced "
                        + "(40002)" + tail + ". Midea allows one "
                        + "sign-in at a time, so the SmartHome "
                        + "app signing back in invalidated this "
                        + "one — your email/password were "
                        + "accepted. Close the SmartHome app, or "
                        + "leave it closed/alone, while linking, "
                        + "then try again.";
            case 9999:
                return "Midea's cloud is busy (9999)" + tail
                        + ". Wait a minute and try again.";
            default:
                return "MSmartHome sign-in failed"
                        + (code >= 0 ? " (code " + code + ")" : "")
                        + tail + ". Check the email/password are "
                        + "the ones from the MSmartHome / SmartHome "
                        + "app that owns the humidifier.";
        }
    }

    // ---------- AA command frames (FD / A1) ----------
    /** CRC-8/854 (reflected poly 0x8C; table starts
     * 00 5E BC E2 61 3F DD 83...). Check value for
     * "123456789" is 0xA1. */
    public static int crc8(byte[] data, int off, int len) {
        int crc = 0;
        for (int i = off; i < off + len; i++) {
            crc ^= data[i] & 0xFF;
            for (int bit = 0; bit < 8; bit++)
                crc = (crc & 1) != 0 ? (crc >> 1) ^ 0x8C : crc >> 1;
        }
        return crc & 0xFF;
    }
    public static int crc8(byte[] data) {
        return crc8(data, 0, data.length);
    }
    /** AA frame: [AA, 10+bodyLen, type, 0,0,0,0,0, protoVer,
     * msgType] + body + checksum, where body is
     * [bodyType]+fields+[serial]+[crc8]. */
    public static byte[] aaCommand(int type, int msgType,
                                   int bodyType, int[] fields,
                                   int serial) {
        byte[] body = new byte[1 + fields.length + 2];
        body[0] = (byte) bodyType;
        for (int i = 0; i < fields.length; i++)
            body[1 + i] = (byte) fields[i];
        body[body.length - 2] = (byte) serial;
        body[body.length - 1] = (byte) crc8(body, 0,
                body.length - 1);
        byte[] frame = new byte[10 + body.length + 1];
        frame[0] = (byte) 0xAA;
        frame[1] = (byte) (10 + body.length);
        frame[2] = (byte) type;
        frame[9] = (byte) msgType;
        System.arraycopy(body, 0, frame, 10, body.length);
        int sum = 0;
        for (int i = 1; i < frame.length - 1; i++)
            sum += frame[i] & 0xFF;
        frame[frame.length - 1] = (byte) ((~sum + 1) & 0xFF);
        return frame;
    }
    public static int[] queryFields(int type) {
        int[] f = new int[19];
        f[0] = 0x81; f[1] = 0x00; f[2] = 0xFF;
        if (type == TYPE_HUMIDIFIER) {
            f[3] = 0x03; f[6] = 0x02;
        }
        return f;
    }
    public static byte[] queryCommand(int type, int serial) {
        return aaCommand(type, 0x03, 0x41, queryFields(type),
                serial);
    }
    public static int[] fdSetFields(boolean power, int fan,
                                    int target, int mode,
                                    int screen) {
        return new int[]{(power ? 1 : 0) | 0x40 | 0x02, 0, fan,
                0, 0, 0, target, 0, screen, mode,
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    }
    public static int[] a1SetFields(boolean power, int mode,
                                    int fan, int target) {
        return new int[]{(power ? 1 : 0) | 0x40 | 0x02, mode, fan,
                0, 0, 0, target, 0, 0, 0, 0, 0, 50,
                0, 0, 0, 0, 0, 0, 0};
    }
    /** Set command preserving queried mode/screen; only power,
     * fan and target are the caller's (already merged with the
     * queried state by the caller). */
    public static byte[] setCommand(int type, State cur,
                                    boolean power, int fan,
                                    int target, int serial) {
        int mode = cur != null && cur.mode == 2 ? 2 : 1;
        if (type == TYPE_DEHUMIDIFIER)
            return aaCommand(type, 0x02, 0x48,
                    a1SetFields(power, mode, fan, target), serial);
        int screen = cur != null && cur.screen >= 0
                && cur.screen <= 7 ? cur.screen : 0;
        return aaCommand(type, 0x02, 0x48,
                fdSetFields(power, fan, target, mode, screen),
                serial);
    }
    public static int clampTarget(int target) {
        return Math.max(30, Math.min(80, target));
    }
    public static int[] fanSpeeds(int type) {
        return type == TYPE_DEHUMIDIFIER
                ? new int[]{40, 60, 80}
                : new int[]{40, 60, 80, 102};
    }
    public static int nextFanSpeed(int type, int current) {
        int[] speeds = fanSpeeds(type);
        for (int s : speeds) if (s > current) return s;
        return speeds[0];
    }

    /** State read from the device reply -- never assumed. */
    public static final class State {
        public boolean known = false;
        public boolean power = false;
        public int bodyType = -1;
        public int fan = -1;
        public int target = -1;
        public int tank = -1;
        public int currentHumidity = -1;
        public double tempC = Double.NaN;
        public int mode = -1;
        public int screen = -1;
    }
    /** Parse an AA status frame (body at offset 10), or null. */
    public static State parseAaFrame(byte[] aa, int type) {
        if (aa == null || aa.length < 21
                || (aa[0] & 0xFF) != 0xAA) return null;
        byte[] body = Arrays.copyOfRange(aa, 10, aa.length);
        // Trailing checksum byte is not part of the body; fields
        // we read sit well before it either way.
        State st = new State();
        st.bodyType = body[0] & 0xFF;
        st.power = (body[1] & 1) != 0;
        st.known = true;
        if (body.length > 3) st.fan = body[3] & 0x7F;
        if (body.length > 7) st.target = body[7] & 0xFF;
        if (body.length > 10) st.tank = body[10] & 0xFF;
        if (body.length > 16)
            st.currentHumidity = body[16] & 0xFF;
        if (body.length > 17 && (body[17] & 0xFF) != 0)
            st.tempC = ((body[17] & 0xFF) - 50) / 2.0;
        if (type == TYPE_DEHUMIDIFIER) {
            if (body.length > 2) st.mode = body[2] & 0xF;
        } else {
            if (st.bodyType == 0xC8 && body.length > 8)
                st.mode = (body[8] & 0x70) >> 4;
            else if (body.length > 10) {
                // A0 packs mode in body[10]'s low 3 bits; the
                // tank flag is the rest of that byte, so a mode
                // value alone must not read as "tank: check".
                st.mode = body[10] & 7;
                st.tank = body[10] & 0xF8;
            }
            if (body.length > 9) st.screen = body[9] & 7;
        }
        return st;
    }
    public static boolean isStatusBody(int bodyType) {
        return bodyType == 0xA0 || bodyType == 0xC8
                || bodyType == 0x48;
    }
    /** One-line honest summary from a device reply. */
    public static String summary(State st) {
        if (st == null || !st.known) return "No reply yet";
        StringBuilder sb = new StringBuilder(st.power ? "On" : "Off");
        if (st.currentHumidity >= 1 && st.currentHumidity <= 100)
            sb.append(" • Humidity ").append(st.currentHumidity)
                    .append("%");
        if (st.target >= 1 && st.target <= 100)
            sb.append(" • Target ").append(st.target).append("%");
        if (st.fan > 0) sb.append(" • Fan ").append(st.fan);
        if (!Double.isNaN(st.tempC) && st.tempC >= -10
                && st.tempC <= 60)
            sb.append(" • ").append(String.format(Locale.US,
                    "%.1f°C", st.tempC));
        if (st.tank >= 0)
            sb.append(st.tank == 0 ? " • Tank OK"
                    : " • Tank: check");
        return sb.toString();
    }

    // ---------- PacketBuilder (inner LAN packet) ----------
    /** 8 time bytes: UTC yyyyMMddHHmmss + centiseconds as digit
     * pairs, pair order reversed, each pair as its byte value. */
    public static byte[] packetTimeBytes(long millis) {
        String s = stampUtc(millis) + String.format(Locale.US,
                "%02d", (int) ((millis % 1000) / 10));
        byte[] out = new byte[8];
        for (int i = 0; i < 8; i++)
            out[i] = (byte) Integer.parseInt(
                    s.substring(14 - i * 2, 16 - i * 2));
        return out;
    }
    /** 5A5A header + AES-ECB(command) + md5(packet+salt).
     * Length field is total length including the md5. */
    public static byte[] packetBuilder(long deviceId, byte[] aa,
                                       long millis) throws Exception {
        byte[] enc = aesEcbEncrypt(aa, discoveryKey());
        byte[] packet = new byte[40 + enc.length + 16];
        packet[0] = 0x5A; packet[1] = 0x5A;
        packet[2] = 0x01; packet[3] = 0x11;
        int total = packet.length;
        packet[4] = (byte) total;
        packet[5] = (byte) (total >> 8);
        packet[6] = 0x20; packet[7] = 0x00;
        // msg id [8:12] stays zero
        System.arraycopy(packetTimeBytes(millis), 0, packet, 12, 8);
        for (int i = 0; i < 8; i++)
            packet[20 + i] = (byte) (deviceId >> (i * 8));
        // zeros to 40
        System.arraycopy(enc, 0, packet, 40, enc.length);
        byte[] salt = md5Salt();
        byte[] signed = new byte[40 + enc.length + salt.length];
        System.arraycopy(packet, 0, signed, 0, 40 + enc.length);
        System.arraycopy(salt, 0, signed, 40 + enc.length,
                salt.length);
        System.arraycopy(md5(signed), 0, packet, 40 + enc.length,
                16);
        return packet;
    }
    static boolean md5Matches(byte[] buf, int off, int total) {
        try {
            if (total < 56 || off + total > buf.length) return false;
            byte[] salt = md5Salt();
            byte[] signed = new byte[total - 16 + salt.length];
            System.arraycopy(buf, off, signed, 0, total - 16);
            System.arraycopy(salt, 0, signed, total - 16,
                    salt.length);
            byte[] want = md5(signed);
            for (int i = 0; i < 16; i++)
                if (buf[off + total - 16 + i] != want[i])
                    return false;
            return true;
        } catch (Exception e) { return false; }
    }
    /** Total V2 frame length from a stream buffer, -1 if more
     * bytes are needed, -2 if this is not a frame start. The
     * length field normally includes the trailing md5; the md5
     * check also accepts the field-excludes-md5 variant. */
    public static int v2FrameTotal(byte[] buf, int off, int avail) {
        if (avail < 6) return -1;
        if ((buf[off] & 0xFF) != 0x5A
                || (buf[off + 1] & 0xFF) != 0x5A) return -2;
        int field = (buf[off + 4] & 0xFF)
                | ((buf[off + 5] & 0xFF) << 8);
        if (field < 56 || field > 8192) return -2;
        if (avail >= field && md5Matches(buf, off, field))
            return field;
        if (avail >= field + 16
                && md5Matches(buf, off, field + 16))
            return field + 16;
        if (avail < field + 16) return -1;
        return field;
    }
    /** Inner packet -> AA frame. Null for heartbeat frames;
     * throws on ERROR / undecryptable replies. */
    public static byte[] extractAaFrame(byte[] inner)
            throws Exception {
        if (inner == null || inner.length < 56)
            throw new Exception("short reply from humidifier");
        if (isErrorFrame(inner, 0, inner.length))
            throw new Exception("humidifier rejected the local "
                    + "token (ERROR) — re-link MSmartHome");
        int payloadType = (inner[2] & 0xFF)
                | ((inner[3] & 0xFF) << 8);
        if (payloadType == 0x1001 || payloadType == 1) return null;
        byte[] enc = Arrays.copyOfRange(inner, 40,
                inner.length - 16);
        byte[] aa = unpadPkcs7(aesEcbDecrypt(enc, discoveryKey()),
                false);
        if (aa.length == 0 || (aa[0] & 0xFF) != 0xAA)
            throw new Exception("humidifier reply didn't decode");
        return aa;
    }
    public static boolean isErrorFrame(byte[] buf, int off,
                                       int avail) {
        return avail >= 5 && buf[off] == 'E' && buf[off + 1] == 'R'
                && buf[off + 2] == 'R' && buf[off + 3] == 'O'
                && buf[off + 4] == 'R';
    }

    // ---------- V3 8370 transport ----------
    public static int frame8370Total(byte[] buf, int off,
                                     int avail) {
        if (avail < 6) return -1;
        if ((buf[off] & 0xFF) != 0x83
                || (buf[off + 1] & 0xFF) != 0x70) return -2;
        int size = ((buf[off + 2] & 0xFF) << 8)
                | (buf[off + 3] & 0xFF);
        if (size < 0 || size > 8192) return -2;
        return size + 8;
    }
    /** Handshake (type 0): header + counter + token, plain. */
    public static byte[] encode8370Handshake(byte[] token,
                                             int counter) {
        byte[] out = new byte[8 + token.length];
        out[0] = (byte) 0x83; out[1] = 0x70;
        out[2] = (byte) (token.length >> 8);
        out[3] = (byte) token.length;
        out[4] = 0x20; out[5] = 0x00;
        out[6] = (byte) (counter >> 8);
        out[7] = (byte) counter;
        System.arraycopy(token, 0, out, 8, token.length);
        return out;
    }
    /** Handshake reply (type 1) -> TCP key. Payload is
     * AES-CBC(plain) + sha256(plain); tcp_key = plain XOR key. */
    public static byte[] tcpKeyFromHandshake(byte[] frame,
                                             byte[] key)
            throws Exception {
        if (frame == null || frame.length < 72
                || (frame[0] & 0xFF) != 0x83
                || (frame[1] & 0xFF) != 0x70)
            throw new Exception("humidifier handshake reply was "
                    + "not understood");
        if ((frame[5] & 0xF) != 1)
            throw new Exception("humidifier refused the local "
                    + "token — re-link MSmartHome");
        int size = ((frame[2] & 0xFF) << 8) | (frame[3] & 0xFF);
        if (size < 64 || frame.length < 8 + size)
            throw new Exception("short humidifier handshake reply");
        byte[] payload = Arrays.copyOfRange(frame, 8, 8 + size);
        byte[] plain = aesCbcDecryptRaw(
                Arrays.copyOf(payload, 32), key, new byte[16]);
        byte[] want = sha256(plain);
        for (int i = 0; i < 32; i++)
            if (payload[32 + i] != want[i])
                throw new Exception("humidifier handshake failed "
                        + "its signature check — re-link "
                        + "MSmartHome");
        byte[] tcpKey = new byte[key.length];
        for (int i = 0; i < key.length; i++)
            tcpKey[i] = (byte) (plain[i % plain.length] ^ key[i]);
        return tcpKey;
    }
    /** Encrypted request (type 6). paddingBytes supplies the
     * random padding (at least the needed count; zeros if null). */
    public static byte[] encode8370Encrypted(byte[] packet,
                                             byte[] tcpKey,
                                             int counter,
                                             byte[] paddingBytes)
            throws Exception {
        int size = packet.length;
        int padding = 0;
        if ((size + 2) % 16 != 0)
            padding = 16 - ((size + 2) & 0xF);
        int sizeField = size + padding + 32;
        byte[] header = new byte[6];
        header[0] = (byte) 0x83; header[1] = 0x70;
        header[2] = (byte) (sizeField >> 8);
        header[3] = (byte) sizeField;
        header[4] = 0x20;
        header[5] = (byte) ((padding << 4) | 6);
        byte[] data = new byte[2 + size + padding];
        data[0] = (byte) (counter >> 8);
        data[1] = (byte) counter;
        System.arraycopy(packet, 0, data, 2, size);
        if (paddingBytes != null)
            System.arraycopy(paddingBytes, 0, data, 2 + size,
                    Math.min(padding, paddingBytes.length));
        byte[] signed = new byte[header.length + data.length];
        System.arraycopy(header, 0, signed, 0, header.length);
        System.arraycopy(data, 0, signed, header.length,
                data.length);
        byte[] sign = sha256(signed);
        byte[] cipher = aesCbcEncryptRaw(data, tcpKey,
                new byte[16]);
        byte[] out = new byte[header.length + cipher.length + 32];
        System.arraycopy(header, 0, out, 0, header.length);
        System.arraycopy(cipher, 0, out, header.length,
                cipher.length);
        System.arraycopy(sign, 0, out,
                header.length + cipher.length, 32);
        return out;
    }
    /** Decode a type 6/3 frame -> inner PacketBuilder bytes. */
    public static byte[] decode8370Encrypted(byte[] frame,
                                             byte[] tcpKey)
            throws Exception {
        if (frame == null || frame.length < 6 + 16 + 32
                || (frame[0] & 0xFF) != 0x83
                || (frame[1] & 0xFF) != 0x70)
            throw new Exception("humidifier reply was not "
                    + "understood");
        int type = frame[5] & 0xF;
        if (type != 6 && type != 3)
            throw new Exception("unexpected humidifier reply "
                    + "type " + type);
        int total = frame8370Total(frame, 0, frame.length);
        if (total < 0 || total > frame.length)
            throw new Exception("short humidifier reply");
        int padding = (frame[5] >> 4) & 0xF;
        byte[] cipher = Arrays.copyOfRange(frame, 6, total - 32);
        byte[] plain = aesCbcDecryptRaw(cipher, tcpKey,
                new byte[16]);
        byte[] signed = new byte[6 + plain.length];
        System.arraycopy(frame, 0, signed, 0, 6);
        System.arraycopy(plain, 0, signed, 6, plain.length);
        byte[] want = sha256(signed);
        for (int i = 0; i < 32; i++)
            if (frame[total - 32 + i] != want[i])
                throw new Exception("humidifier reply failed its "
                        + "signature check — re-link MSmartHome");
        int end = plain.length - padding;
        if (end < 2) throw new Exception("short humidifier reply");
        return Arrays.copyOfRange(plain, 2, end);
    }
}
