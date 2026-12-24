package com.tookus.irremote;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * Streaming-service catalog + wire builders for smart-TV app launch and
 * title search. Pure Java, unit-tested (tools/TestDongleStreaming.java).
 *
 * Platforms: Roku (ECP HTTP :8060), Samsung Tizen (REST :8001 + WS :8002),
 * LG webOS (SSAP WS :3001), Android TV / Google TV / Fire TV (ADB :5555
 * shell intents — one protocol covers TCL/Hisense/Skyworth/Polaroid
 * Android sets and Insignia/Amazon Fire TVs).
 */
public final class StreamingProtocol {
    private StreamingProtocol() {}

    public static final String[] PLATFORMS =
            {"Roku", "Android TV / Google TV", "Fire TV", "Samsung", "LG webOS"};
    public static final String[] PLATFORM_KEYS =
            {"roku", "androidtv", "firetv", "samsung", "lg"};

    public static final class Service {
        public final String key, name;
        public final int rokuId;                 // Roku channel id, 0 = unknown
        public final String androidPackage;      // Android TV / Fire TV package
        public final String samsungAppId;        // Tizen app id (region-varying!)
        public final String lgAppId;             // webOS app id
        public final String searchUrl;           // %s = url-encoded title
        Service(String key, String name, int rokuId, String pkg,
                String samsung, String lg, String searchUrl) {
            this.key = key; this.name = name; this.rokuId = rokuId;
            this.androidPackage = pkg; this.samsungAppId = samsung;
            this.lgAppId = lg; this.searchUrl = searchUrl;
        }
    }

    // IDs are the widely-published US values. Samsung/LG ids vary by region
    // and model year; launch falls back to the installed-apps list match
    // where the platform exposes one (Roku /query/apps, LG listLaunchPoints).
    public static final Service[] SERVICES = {
        new Service("netflix", "Netflix", 12, "com.netflix.ninja",
                "11101200001", "netflix",
                "https://www.netflix.com/search?q=%s"),
        new Service("disney", "Disney+", 291097, "com.disney.disneyplus",
                "3201901017640", "com.disney.disneyplus-prod",
                "https://www.disneyplus.com/search?q=%s"),
        new Service("hulu", "Hulu", 2285, "com.hulu.livingroomplus",
                "3201601007625", "hulu",
                "https://www.hulu.com/search?q=%s"),
        new Service("max", "Max", 61322, "com.wbd.stream",
                "3201601007230", "com.wbd.max",
                "https://play.max.com/search?q=%s"),
        new Service("prime", "Prime Video", 13, "com.amazon.amazonvideo.livingroom",
                "3201910019365", "amazon",
                "https://www.amazon.com/s?k=%s&i=instant-video"),
        new Service("youtube", "YouTube", 837, "com.google.android.youtube.tv",
                "111299001912", "youtube.leanback.v4",
                "https://www.youtube.com/results?search_query=%s"),
        new Service("discovery", "Discovery+", 0, "com.discovery.discoveryplus",
                "", "com.discovery.dplus",
                "https://www.discoveryplus.com/search?q=%s"),
        new Service("paramount", "Paramount+", 31440, "com.cbs.ott",
                "3202110020340", "com.cbs.paramountplus",
                "https://www.paramountplus.com/search/?q=%s"),
        new Service("peacock", "Peacock", 593099, "com.peacocktv.peacockandroid",
                "3201909019165", "com.peacocktv.peacock",
                "https://www.peacocktv.com/search?q=%s"),
        new Service("apple", "Apple TV+", 551012, "com.apple.atve.androidtv.appletv",
                "3201807016597", "com.apple.appletv",
                "https://tv.apple.com/search?term=%s"),
    };
    public static Service service(String key) {
        for (Service s : SERVICES) if (s.key.equals(key)) return s;
        return null;
    }
    public static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); }
        catch (Exception e) { return s; }
    }
    public static String searchUrl(Service s, String title) {
        return s.searchUrl == null ? null : String.format(s.searchUrl, enc(title));
    }

    // ---------- Roku ECP ----------
    public static String rokuLaunchUrl(String ip, int appId) {
        return "http://" + ip + ":8060/launch/" + appId;
    }
    public static String rokuSearchUrl(String ip, String title) {
        return "http://" + ip + ":8060/search/browse?keyword=" + enc(title) + "&launch=true";
    }
    public static String rokuKeyUrl(String ip, String key) {
        return "http://" + ip + ":8060/keypress/" + key;
    }
    /** Parse GET /query/apps XML into [id, name] pairs. */
    public static List<String[]> parseRokuApps(String xml) {
        List<String[]> out = new ArrayList<>();
        if (xml == null) return out;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("<app id=\"(\\d+)\"[^>]*>([^<]+)</app>").matcher(xml);
        while (m.find()) out.add(new String[]{m.group(1), m.group(2).trim()});
        return out;
    }
    /** Match a service to an installed Roku app id by name (id fallback). */
    public static int rokuAppId(Service s, List<String[]> installed) {
        if (installed != null) for (String[] a : installed) {
            String n = a[1].toLowerCase();
            if (n.equals(s.name.toLowerCase())
                    || (s.key.equals("max") && (n.equals("max") || n.contains("hbo")))
                    || (s.key.equals("prime") && n.contains("prime"))
                    || (s.key.equals("apple") && n.contains("apple"))
                    || (s.key.equals("discovery") && n.contains("discovery")))
                try { return Integer.parseInt(a[0]); } catch (Exception ignored) {}
        }
        return s.rokuId;
    }

    // ---------- Samsung Tizen ----------
    public static String samsungLaunchUrl(String ip, String appId) {
        return "http://" + ip + ":8001/api/v2/applications/" + appId;
    }
    public static String samsungWsPath(String appNameB64, String token) {
        String p = "/api/v2/channels/samsung.remote.control?name=" + appNameB64;
        if (token != null && !token.isEmpty()) p += "&token=" + token;
        return p;
    }
    public static String samsungKeyJson(String key) {
        return "{\"method\":\"ms.remote.control\",\"params\":{\"Cmd\":\"Click\","
                + "\"DataOfCmd\":\"" + key + "\",\"Option\":\"false\","
                + "\"TypeOfRemote\":\"SendRemoteKey\"}}";
    }
    /** Extract token from an ms.channel.connect event, or null. */
    public static String parseSamsungToken(String json) {
        if (json == null || !json.contains("ms.channel.connect")) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"token\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    // ---------- LG webOS SSAP ----------
    // LG's public test-signing manifest, used by every third-party SSAP
    // client; the TV still asks the user to approve pairing on screen.
    public static String lgRegisterJson(String clientKey) {
        String key = (clientKey == null || clientKey.isEmpty())
                ? "" : "\"client-key\":\"" + clientKey + "\",";
        return "{\"type\":\"register\",\"id\":\"register_0\",\"payload\":{"
            + "\"forcePairing\":false,\"pairingType\":\"PROMPT\"," + key
            + "\"manifest\":{\"manifestVersion\":1,\"appVersion\":\"1.1\","
            + "\"signed\":{\"created\":\"20140509\",\"appId\":\"com.lge.test\","
            + "\"vendorId\":\"com.lge\",\"serial\":\"2f930e2d2cfe083771f68e4fe7bb07\","
            + "\"localizedVendorNames\":{\"\":\"LG Electronics\"},"
            + "\"localizedAppNames\":{\"\":\"LG Remote App\"},"
            + "\"permissions\":[\"TEST_SECURE\",\"CONTROL_INPUT_TEXT\","
            + "\"CONTROL_MOUSE_AND_KEYBOARD\",\"READ_INSTALLED_APPS\",\"READ_LGE_SDX\","
            + "\"READ_NOTIFICATIONS\",\"SEARCH\",\"WRITE_SETTINGS\","
            + "\"WRITE_NOTIFICATION_ALERT\",\"CONTROL_POWER\",\"READ_CURRENT_CHANNEL\","
            + "\"READ_RUNNING_APPS\",\"READ_UPDATE_INFO\",\"UPDATE_FROM_REMOTE_APP\","
            + "\"READ_LGE_TV_INPUT_EVENTS\",\"READ_TV_CURRENT_TIME\"]},"
            + "\"permissions\":[\"LAUNCH\",\"LAUNCH_WEBAPP\",\"APP_TO_APP\",\"CLOSE\","
            + "\"TEST_OPEN\",\"TEST_PROTECTED\",\"CONTROL_AUDIO\",\"CONTROL_DISPLAY\","
            + "\"CONTROL_INPUT_JOYSTICK\",\"CONTROL_INPUT_MEDIA_RECORDING\","
            + "\"CONTROL_INPUT_MEDIA_PLAYBACK\",\"CONTROL_INPUT_TV\",\"CONTROL_POWER\","
            + "\"READ_APP_STATUS\",\"READ_CURRENT_CHANNEL\",\"READ_INPUT_DEVICE_LIST\","
            + "\"READ_NETWORK_STATE\",\"READ_RUNNING_APPS\",\"READ_TV_CHANNEL_LIST\","
            + "\"WRITE_NOTIFICATION_TOAST\",\"READ_POWER_STATE\",\"READ_COUNTRY_INFO\"],"
            + "\"signatures\":[{\"signatureVersion\":1,\"signature\":"
            + "\"eyJhbGdvcml0aG0iOiJSU0EtU0hBMjU2Iiwia2V5SWQiOiJ0ZXN0LXNpZ25pbmctY2VydCIsInNpZ25hdHVyZVZlcnNpb24iOjF9.hrVRgjCwXVvE2OOSpDZ58hR+59aFNwYDyjQgKk3auukd7pcegmE2CzPCa0bJ0ZsRAcKkCTJrWo5iDzNhMBWRyaMOv5zWSrthlf7G128qvIlpMT0YNY+n/FaOHE73uLrS/g7swl3/qH/BGFG2Hu4RlL48eb3lLKqTt2xKHdCs6Cd4RMfJPYnzgvI4BNrFUKsjkcu+WD4OO2A27Pq1n50cMchmcaXadJhGrOqH5YmHdOCj5NSHzJYrsW0HPlpuAx/ECMeIZYDh6RMqaFM2DXzdKX9NmmyqzJ3o/0lkk/N97gfVRLW5hA29yeAwaCViZNCP8iC9aO0q9fQojoa7NQnAtw==\"}]}}}";
    }
    public static String lgRequestJson(String id, String uri, String payloadJson) {
        return "{\"type\":\"request\",\"id\":\"" + id + "\",\"uri\":\"" + uri + "\""
                + (payloadJson == null ? "" : ",\"payload\":" + payloadJson) + "}";
    }
    public static String lgLaunchJson(String id, String appId) {
        return lgRequestJson(id, "ssap://system.launcher/launch",
                "{\"id\":\"" + appId + "\"}");
    }
    public static String lgInsertTextJson(String id, String text) {
        return lgRequestJson(id, "ssap://com.webos.service.ime/insertText",
                "{\"text\":\"" + jsonEscape(text) + "\",\"replace\":0}");
    }
    public static String jsonEscape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r");
    }
    public static String parseLgClientKey(String json) {
        if (json == null || !json.contains("registered")) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"client-key\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    // ---------- Android TV / Fire TV via ADB shell ----------
    /** Shell command that launches a package's leanback/main activity. */
    public static String adbLaunchCommand(Service s) {
        return "monkey -p " + s.androidPackage
                + " -c android.intent.category.LEANBACK_LAUNCHER 1";
    }
    /** Shell command that opens a title search inside the service app. */
    public static String adbSearchCommand(Service s, String title) {
        String url = searchUrl(s, title);
        return "am start -a android.intent.action.VIEW -d '" + url
                + "' -p " + s.androidPackage;
    }
    public static String adbGlobalSearchCommand(String title) {
        return "am start -a android.intent.action.WEB_SEARCH --es query '"
                + title.replace("'", "") + "'";
    }

    // ADB wire protocol (AOSP protocol.txt): 24-byte LE header + payload.
    /** Next AUTH response: 3 = send public key (triggers the TV's
     *  Allow prompt), 2 = sign the token. Normal flow signs first
     *  (trusted TVs connect prompt-free) and sends the key only on
     *  the second AUTH token. Pubkey-first is the Google TV retry:
     *  some adbd builds stall/close after an untrusted signature
     *  instead of re-challenging, so the key -- and the prompt --
     *  never went out. After the key, sign any fresh token. */
    public static int adbAuthAction(boolean sentSignature,
                                    boolean sentPublicKey,
                                    boolean pubkeyFirst) {
        if (!sentPublicKey && (pubkeyFirst || sentSignature)) return 3;
        return 2;
    }
    public static final int ADB_CNXN = 0x4E584E43, ADB_AUTH = 0x48545541,
            ADB_OPEN = 0x4E45504F, ADB_OKAY = 0x59414B4F,
            ADB_WRTE = 0x45545257, ADB_CLSE = 0x45534C43;
    public static byte[] adbPacket(int command, int arg0, int arg1, byte[] payload) {
        int len = payload == null ? 0 : payload.length;
        int crc = 0;
        if (payload != null) for (byte b : payload) crc += b & 0xFF;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeLe(out, command); writeLe(out, arg0); writeLe(out, arg1);
        writeLe(out, len); writeLe(out, crc); writeLe(out, command ^ 0xFFFFFFFF);
        if (payload != null) out.write(payload, 0, len);
        return out.toByteArray();
    }
    private static void writeLe(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF); out.write((v >>> 8) & 0xFF);
        out.write((v >>> 16) & 0xFF); out.write((v >>> 24) & 0xFF);
    }
    public static int readLe(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16) | ((b[off + 3] & 0xFF) << 24);
    }
    /**
     * ADB RSA public-key blob (android_pubkey format): modulus size in
     * 32-bit words, Montgomery n0inv, modulus LE, R^2 mod n LE, exponent;
     * base64 + " name\0".
     */
    /** The 524-byte binary RSAPublicKey struct (before base64). */
    public static byte[] adbPublicKeyBinary(BigInteger modulus, BigInteger exponent) {
        int words = 64; // 2048-bit
        BigInteger two32 = BigInteger.ONE.shiftLeft(32);
        BigInteger n0inv = modulus.modInverse(two32).negate().mod(two32);
        BigInteger r2 = BigInteger.ONE.shiftLeft(2 * words * 32).mod(modulus);
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        writeLe(raw, words);
        writeLe(raw, n0inv.intValue());
        writeLeBig(raw, modulus, words * 4);
        writeLeBig(raw, r2, words * 4);
        writeLe(raw, exponent.intValue());
        return raw.toByteArray();
    }
    /** Key identity sent after the base64 blob, exactly like adbkey.pub's
     *  trailing "user@host". One token, no whitespace: adbd forwards the
     *  whole string to the TV framework, which splits on whitespace and
     *  base64-decodes field 0 to fingerprint the key -- a name with a
     *  space/newline in it would corrupt that parse and the Allow prompt
     *  would never show. */
    public static final String ADB_KEY_NAME = "couchcommander@phone";
    /** Sanitize a key name to a single ASCII user@host token. */
    public static String adbKeyName(String name) {
        if (name == null) return ADB_KEY_NAME;
        String s = name.trim().replaceAll("[^A-Za-z0-9._@-]", "_");
        // collapse repeated @ so it stays user@host, not user@@host
        while (s.contains("@@")) s = s.replace("@@", "@");
        if (s.startsWith("@")) s = "couchcommander" + s;
        if (s.endsWith("@") || s.isEmpty()) s = ADB_KEY_NAME;
        if (!s.contains("@")) s = s + "@phone";
        if (s.length() > 64) s = s.substring(0, 64);
        return s;
    }
    /** AUTH type-3 payload, byte-for-byte the adbkey.pub line + NUL:
     *  700-char base64 of the 524-byte struct, ONE space, user@host, NUL.
     *  No newline (that would split the stored adb_keys line). */
    public static byte[] adbPublicKeyPayload(BigInteger modulus, BigInteger exponent, String name) {
        String b64 = b64(adbPublicKeyBinary(modulus, exponent));
        return (b64 + " " + adbKeyName(name) + "\0")
                .getBytes(StandardCharsets.US_ASCII);
    }
    /** Diagnosis when the public key went out but the TV never answered:
     *  debugging IS on (it answered AUTH and took the key), so "turn on
     *  debugging" is the wrong advice -- the prompt was not shown or not
     *  answered on the TV. Some Google TV sets never surface the legacy
     *  5555 Allow dialog for a new key; the TV-code pairing bypasses it. */
    public static String adbPromptNotAnswered(boolean timedOut, String md5) {
        return "public key sent to the TV (MD5 " + md5 + ") but the TV "
            + (timedOut ? "never answered in 60s -- the Allow prompt was "
                    + "not shown or not tapped"
                    : "closed the connection -- the Allow prompt was "
                    + "denied or could not be shown")
            + ". Wake the TV to its Home screen (not an HDMI input or "
            + "screensaver), then Trigger again and tap Allow / Always "
            + "allow. If no prompt ever appears: on the TV, Developer "
            + "options > Revoke USB debugging authorizations, toggle "
            + "USB/Network debugging off/on, retry -- or use Pair "
            + "Android TV with TV code (no debugging), which needs no "
            + "ADB Allow prompt at all.";
    }
    /** Fingerprint exactly as the TV's "Allow USB debugging?" dialog shows
     *  it: MD5 of the decoded 524-byte binary key struct (NOT of the
     *  base64 payload / name), uppercase colon-separated hex. Lets the
     *  user compare Settings against the TV prompt character for
     *  character: same MD5 every launch = key persistence is fine and any
     *  repeat prompt is a signature/trust problem; changing MD5 = the
     *  stored identity is being regenerated. */
    public static String adbMd5Fingerprint(BigInteger modulus, BigInteger exponent) {
        try {
            byte[] digest = MessageDigest.getInstance("MD5")
                    .digest(adbPublicKeyBinary(modulus, exponent));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < digest.length; i++) {
                if (i > 0) sb.append(':');
                sb.append(String.format("%02X", digest[i] & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            return "unavailable";
        }
    }
    /**
     * Sign an adbd AUTH token exactly as AOSP does.
     *
     * CRITICAL: the 20-byte token is NOT data to be hashed. adbd verifies
     * with RSA_verify(NID_sha1, token, token_size, sig, ...), i.e. it
     * treats the token itself as the already-computed SHA-1 digest inside
     * the PKCS#1 v1.5 DigestInfo. Java's "SHA1withRSA" hashes the token a
     * second time, producing a signature over SHA1(token) that adbd can
     * never verify against a trusted key -- so every connection fell back
     * to sending the public key and Fire TV showed "Allow USB debugging?"
     * on every launch despite "always allow" (v4.6/v4.7 bug).
     *
     * Correct construction: EM = 00 01 FF..FF 00 || DigestInfo(SHA-1) ||
     * token, then raw RSA private exponentiation.
     * v4.9: the DigestInfo prefix below previously ended 04 10 -- the
     * OCTET STRING length must be 04 14 (20, the SHA-1 digest size).
     * With 04 10 adbd's strict RSA_verify rejected every signature even
     * for an always-allowed key, so the Allow prompt returned forever.
     * Our own verify compared against the same wrong prefix, so unit
     * tests passed while real adbd failed -- tests now assert the exact
     * prefix bytes independently. Done with BigInteger
     * modPow so it does not depend on a provider exposing
     * RSA/ECB/NoPadding private-key encryption.
     */
    public static final byte[] ADB_SHA1_DIGEST_INFO_PREFIX = {
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2B, 0x0E,
            0x03, 0x02, 0x1A, 0x05, 0x00, 0x04, 0x14
    };
    public static byte[] adbAuthEncodedMessage(byte[] token, int modulusBytes) {
        if (token == null || token.length != 20)
            throw new IllegalArgumentException("ADB AUTH token must be 20 bytes");
        int tLen = ADB_SHA1_DIGEST_INFO_PREFIX.length + token.length;
        if (modulusBytes < tLen + 11)
            throw new IllegalArgumentException("RSA modulus too small for ADB AUTH");
        byte[] em = new byte[modulusBytes];
        em[1] = 1;
        int psLen = modulusBytes - tLen - 3;
        for (int i = 0; i < psLen; i++) em[2 + i] = (byte) 0xFF;
        int pos = 2 + psLen + 1; // em[pos-1] is the 0x00 separator
        System.arraycopy(ADB_SHA1_DIGEST_INFO_PREFIX, 0, em, pos,
                ADB_SHA1_DIGEST_INFO_PREFIX.length);
        System.arraycopy(token, 0, em, pos + ADB_SHA1_DIGEST_INFO_PREFIX.length,
                token.length);
        return em;
    }
    public static byte[] adbSignToken(BigInteger privateExponent, BigInteger modulus,
                                      byte[] token) {
        int modulusBytes = (modulus.bitLength() + 7) / 8;
        byte[] em = adbAuthEncodedMessage(token, modulusBytes);
        BigInteger sig = new BigInteger(1, em).modPow(privateExponent, modulus);
        byte[] be = sig.toByteArray();
        byte[] out = new byte[modulusBytes];
        int srcPos = Math.max(0, be.length - modulusBytes);
        int len = Math.min(be.length, modulusBytes);
        System.arraycopy(be, srcPos, out, modulusBytes - len, len);
        return out;
    }
    /** Verify the way adbd does: public-exponentiate and compare the whole
     *  encoded message (token-as-digest). Used by tests/diagnostics. */
    public static boolean adbVerifyToken(BigInteger publicExponent, BigInteger modulus,
                                         byte[] token, byte[] signature) {
        try {
            int modulusBytes = (modulus.bitLength() + 7) / 8;
            if (signature == null || signature.length != modulusBytes) return false;
            BigInteger m = new BigInteger(1, signature).modPow(publicExponent, modulus);
            byte[] be = m.toByteArray();
            byte[] recovered = new byte[modulusBytes];
            int srcPos = Math.max(0, be.length - modulusBytes);
            int len = Math.min(be.length, modulusBytes);
            System.arraycopy(be, srcPos, recovered, modulusBytes - len, len);
            byte[] expected = adbAuthEncodedMessage(token, modulusBytes);
            return MessageDigest.isEqual(recovered, expected);
        } catch (Exception e) {
            return false;
        }
    }
    /** Short stable fingerprint of the exact AUTH public-key payload:
     *  first 8 bytes of SHA-256, grouped hex. Same key -> same fingerprint
     *  across app restarts; shown in Settings so the user can confirm the
     *  ADB identity is not changing between launches. */
    public static String adbKeyFingerprint(BigInteger modulus, BigInteger exponent,
                                           String name) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(adbPublicKeyPayload(modulus, exponent, name));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                if (i > 0 && i % 2 == 0) sb.append(':');
                sb.append(String.format("%02X", digest[i] & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            return "unavailable";
        }
    }

    private static void writeLeBig(ByteArrayOutputStream out, BigInteger v, int bytes) {
        byte[] be = v.toByteArray();
        for (int i = 0; i < bytes; i++) {
            int idx = be.length - 1 - i;
            out.write(idx >= 0 ? be[idx] & 0xFF : 0);
        }
    }

    /** RFC 4648 base64 (java.util.Base64 needs API 26; minSdk is 23). */
    static String b64(byte[] data) {
        final char[] T = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < data.length; i += 3) {
            int b0 = data[i] & 0xFF;
            int b1 = i + 1 < data.length ? data[i + 1] & 0xFF : 0;
            int b2 = i + 2 < data.length ? data[i + 2] & 0xFF : 0;
            sb.append(T[b0 >>> 2]).append(T[((b0 & 3) << 4) | (b1 >>> 4)]);
            sb.append(i + 1 < data.length ? T[((b1 & 15) << 2) | (b2 >>> 6)] : '=');
            sb.append(i + 2 < data.length ? T[b2 & 63] : '=');
        }
        return sb.toString();
    }

    // ---------- TV discovery helpers (mDNS + subnet scan) ----------
    /** DNS PTR query for an mDNS service, e.g. "_amzn-wplay._tcp.local".
     *  Fire TV ignores SSDP but advertises _amzn-wplay._tcp; Android TV /
     *  Google TV advertises _androidtvremote2._tcp; Chromecast/Google TV
     *  _googlecast._tcp. */
    public static byte[] mdnsQuery(String service) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0); out.write(0);       // ID 0 for mDNS
        out.write(0); out.write(0);       // flags: standard query
        out.write(0); out.write(1);       // QDCOUNT 1
        out.write(0); out.write(0);       // ANCOUNT
        out.write(0); out.write(0);       // NSCOUNT
        out.write(0); out.write(0);       // ARCOUNT
        for (String label : service.split("\\.")) {
            byte[] b = label.getBytes(StandardCharsets.UTF_8);
            out.write(b.length);
            out.write(b, 0, b.length);
        }
        out.write(0);                     // root label
        out.write(0); out.write(12);      // QTYPE PTR
        out.write(0); out.write(1);       // QCLASS IN
        return out.toByteArray();
    }
    /** mDNS query for a specific record type (PTR=12, SRV=33, TXT=16). */
    public static byte[] mdnsQuery(String service, int qtype) {
        byte[] q = mdnsQuery(service);
        q[q.length - 4] = (byte) (qtype >>> 8);
        q[q.length - 3] = (byte) qtype;
        // QU bit: ask for a unicast reply so TXT answers come back to us.
        q[q.length - 2] = (byte) 0x80;
        return q;
    }
    // Read a (possibly compressed) DNS name; returns {name, nextOffset}.
    private static Object[] dnsName(byte[] d, int len, int off) {
        StringBuilder name = new StringBuilder();
        int next = -1, jumps = 0;
        while (off >= 0 && off < len && jumps < 20) {
            int l = d[off] & 0xFF;
            if (l == 0) { if (next < 0) next = off + 1; break; }
            if ((l & 0xC0) == 0xC0) {
                if (off + 1 >= len) break;
                if (next < 0) next = off + 2;
                off = ((l & 0x3F) << 8) | (d[off + 1] & 0xFF);
                jumps++;
                continue;
            }
            if (off + 1 + l > len) break;
            if (name.length() > 0) name.append('.');
            name.append(new String(d, off + 1, l, StandardCharsets.UTF_8));
            off += 1 + l;
        }
        return new Object[]{name.toString(), next < 0 ? len : next};
    }
    private static int u16(byte[] d, int off) {
        return off + 1 < d.length ? ((d[off] & 0xFF) << 8) | (d[off + 1] & 0xFF) : 0;
    }
    /** Clean an mDNS instance label into a display name: unescape,
     *  drop a trailing -<hex id> suffix Chromecasts append. */
    public static String cleanInstanceName(String inst) {
        if (inst == null) return "";
        String n = inst.replace("\\032", " ").replace("\\.", ".")
                .replace('_', ' ').trim();
        n = n.replaceAll("(?i)-[0-9a-f]{8,}$", "").trim();
        return n;
    }
    private static boolean genericTvName(String n) {
        String low = n.toLowerCase(java.util.Locale.US);
        return low.isEmpty() || low.equals("android tv") || low.equals("google tv")
                || low.equals("chromecast") || low.equals("fire tv")
                || low.equals("roku tv") || low.equals("tv")
                || low.startsWith("androidtv") || low.startsWith("googlecast");
    }
    /** Display label from name/model/platform, e.g.
     *  "Bedroom TV (Chromecast with Google TV)", "58\" Hisense Roku TV",
     *  falling back to brand/model, then the generic platform label. */
    public static String tvDisplayLabel(String name, String model,
                                        String generic) {
        String n = name == null ? "" : name.trim();
        String m = model == null ? "" : model.trim();
        if (!genericTvName(n)) {
            if (!m.isEmpty() && !n.toLowerCase(java.util.Locale.US)
                    .contains(m.toLowerCase(java.util.Locale.US))
                    && !m.toLowerCase(java.util.Locale.US)
                    .contains(n.toLowerCase(java.util.Locale.US)))
                return n + " (" + m + ")";
            return n;
        }
        if (!m.isEmpty()) return m;
        if (!n.isEmpty()) return n;
        return generic;
    }
    /**
     * Parse an mDNS response properly (PTR/SRV/TXT with compression) and
     * pull the device's real name: Cast TXT fn= (friendly name) + md=
     * (model), Android TV / Fire TV instance names. Returns
     * {label, platformKey, name, model, instanceFqdn} or null.
     */
    public static String[] parseMdnsTv(byte[] d, int len) {
        if (d == null || len < 12) return null;
        int qd = u16(d, 4), total = u16(d, 6) + u16(d, 8) + u16(d, 10);
        int off = 12;
        for (int i = 0; i < qd && off < len; i++) {
            off = (Integer) dnsName(d, len, off)[1] + 4;
        }
        String service = "", instance = "", fn = "", md = "";
        for (int i = 0; i < total && off + 10 <= len; i++) {
            Object[] nm = dnsName(d, len, off);
            String recName = (String) nm[0];
            off = (Integer) nm[1];
            if (off + 10 > len) break;
            int type = u16(d, off), rdlen = u16(d, off + 8);
            int rdata = off + 10;
            if (rdata + rdlen > len) break;
            String lowName = recName.toLowerCase(java.util.Locale.US);
            for (String svc : new String[]{"_googlecast._tcp",
                    "_androidtvremote2._tcp", "_androidtvremote._tcp",
                    "_amzn-wplay._tcp", "_roku._tcp"}) {
                if (lowName.contains(svc)) {
                    service = svc;
                    int idx = lowName.indexOf("." + svc);
                    if (idx > 0 && instance.isEmpty())
                        instance = recName.substring(0, idx);
                }
            }
            if (type == 12) { // PTR -> instance FQDN
                String target = (String) dnsName(d, len, rdata)[0];
                String lt = target.toLowerCase(java.util.Locale.US);
                for (String svc : new String[]{"_googlecast._tcp",
                        "_androidtvremote2._tcp", "_androidtvremote._tcp",
                        "_amzn-wplay._tcp", "_roku._tcp"}) {
                    int idx = lt.indexOf("." + svc);
                    if (idx > 0) {
                        service = svc;
                        if (instance.isEmpty())
                            instance = target.substring(0, idx);
                    }
                }
                if (instance.isEmpty() && !target.isEmpty())
                    instance = target;
            } else if (type == 16) { // TXT key=value strings
                int p = rdata, end = rdata + rdlen;
                while (p < end) {
                    int l = d[p] & 0xFF;
                    if (p + 1 + l > end) break;
                    String kv = new String(d, p + 1, l, StandardCharsets.UTF_8);
                    int eq = kv.indexOf('=');
                    if (eq > 0) {
                        String k = kv.substring(0, eq).toLowerCase(java.util.Locale.US);
                        String v = kv.substring(eq + 1).trim();
                        if (k.equals("fn") && fn.isEmpty()) fn = v;
                        else if ((k.equals("md") || k.equals("model"))
                                && md.isEmpty()) md = v;
                        else if (k.equals("n") && fn.isEmpty()
                                && v.length() > 2) fn = v;
                    }
                    p += 1 + l;
                }
            }
            off = rdata + rdlen;
        }
        if (service.isEmpty()) return null;
        String platform, generic;
        if (service.contains("amzn")) { platform = "firetv"; generic = "Fire TV"; }
        else if (service.contains("roku")) { platform = "roku"; generic = "Roku TV"; }
        else if (service.contains("googlecast")) {
            platform = "androidtv"; generic = "Chromecast / Google TV";
        } else { platform = "androidtv"; generic = "Android TV"; }
        String instName = cleanInstanceName(instance);
        String name = !fn.isEmpty() ? fn : instName;
        String label = tvDisplayLabel(name, md, generic);
        // Keep the platform recognisable when only a bare name came back.
        if (label.equals(name) && genericTvName(md)
                && !label.toLowerCase(java.util.Locale.US)
                        .contains(generic.split(" ")[0].toLowerCase(java.util.Locale.US))
                && service.contains("googlecast"))
            label = name + " (Chromecast)";
        String fqdn = instance.isEmpty() ? ""
                : instance + "." + service + ".local";
        return new String[]{label, platform, name, md, fqdn};
    }
    /** Guess platform from an mDNS response's printable content.
     *  Returns {label, platformKey} or null. */
    public static String[] tvPlatformForMdns(String text) {
        if (text == null) return null;
        String low = text.toLowerCase(java.util.Locale.US);
        if (low.contains("_amzn-wplay") || low.contains("amzn"))
            return new String[]{"Fire TV", "firetv"};
        if (low.contains("_androidtvremote"))
            return new String[]{"Android TV", "androidtv"};
        if (low.contains("_googlecast"))
            return new String[]{"Chromecast / Google TV", "androidtv"};
        if (low.contains("_roku"))
            return new String[]{"Roku TV", "roku"};
        return null;
    }
    /** All host IPs in the /24 containing localIp, excluding network,
     *  broadcast and the phone itself. Empty if localIp isn't IPv4. */
    public static List<String> subnetHosts(String localIp) {
        List<String> hosts = new ArrayList<>();
        if (localIp == null) return hosts;
        String[] parts = localIp.split("\\.");
        if (parts.length != 4) return hosts;
        try {
            for (String part : parts) {
                int v = Integer.parseInt(part);
                if (v < 0 || v > 255) return hosts;
            }
        } catch (Exception e) { return hosts; }
        String prefix = parts[0] + "." + parts[1] + "." + parts[2] + ".";
        for (int i = 1; i <= 254; i++) {
            String ip = prefix + i;
            if (!ip.equals(localIp)) hosts.add(ip);
        }
        return hosts;
    }

    // ---------- Minimal WebSocket (client) framing ----------
    public static String wsHandshakeRequest(String host, int port, String path) {
        byte[] nonce = new byte[16];
        new SecureRandom().nextBytes(nonce);
        String key = b64(nonce);
        return "GET " + path + " HTTP/1.1\r\nHost: " + host + ":" + port + "\r\n"
                + "Upgrade: websocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Key: " + key + "\r\nSec-WebSocket-Version: 13\r\n\r\n";
    }
    /** One masked text frame (client frames must be masked, RFC 6455). */
    public static byte[] wsTextFrame(String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        byte[] mask = new byte[4];
        new SecureRandom().nextBytes(mask);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0x81);
        if (data.length < 126) out.write(0x80 | data.length);
        else if (data.length <= 0xFFFF) {
            out.write(0x80 | 126);
            out.write((data.length >>> 8) & 0xFF); out.write(data.length & 0xFF);
        } else {
            out.write(0x80 | 127);
            for (int i = 7; i >= 0; i--) out.write((int) ((data.length >>> (8 * i)) & 0xFF));
        }
        out.write(mask, 0, 4);
        for (int i = 0; i < data.length; i++) out.write(data[i] ^ mask[i % 4]);
        return out.toByteArray();
    }
    /** Decode one server frame payload from a buffer; returns
     *  [payloadText, bytesConsumed] or null if incomplete. Handles
     *  unmasked server frames, ping/close returned as null text. */
    public static String[] wsDecodeFrame(byte[] buf, int len) {
        if (len < 2) return null;
        int opcode = buf[0] & 0x0F;
        boolean masked = (buf[1] & 0x80) != 0;
        long payloadLen = buf[1] & 0x7F;
        int pos = 2;
        if (payloadLen == 126) {
            if (len < pos + 2) return null;
            payloadLen = ((buf[pos] & 0xFF) << 8) | (buf[pos + 1] & 0xFF); pos += 2;
        } else if (payloadLen == 127) {
            if (len < pos + 8) return null;
            payloadLen = 0;
            for (int i = 0; i < 8; i++) payloadLen = (payloadLen << 8) | (buf[pos + i] & 0xFF);
            pos += 8;
        }
        byte[] mask = null;
        if (masked) {
            if (len < pos + 4) return null;
            mask = new byte[]{buf[pos], buf[pos + 1], buf[pos + 2], buf[pos + 3]};
            pos += 4;
        }
        if (len < pos + payloadLen) return null;
        byte[] payload = new byte[(int) payloadLen];
        for (int i = 0; i < payloadLen; i++) {
            byte b = buf[pos + i];
            if (mask != null) b ^= mask[i % 4];
            payload[i] = b;
        }
        String text = (opcode == 1 || opcode == 0)
                ? new String(payload, StandardCharsets.UTF_8) : null;
        return new String[]{text, String.valueOf(pos + payloadLen)};
    }
}
