package com.tookus.irremote;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.zip.CRC32;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * Tuya / Smart Life local-network protocol (v7.31, Google Home bulbs).
 *
 * A huge share of "works with Google Home" game-room bulbs are Tuya
 * white-labels (Smart Life app). Locally they:
 *  - broadcast discovery beacons on UDP 6666 (plaintext JSON in a
 *    55AA frame) and UDP 6667 (same frame, payload AES-128-ECB
 *    encrypted with MD5("yGAdlopoPVldABfn") -- the well-known
 *    discovery key every local Tuya client uses, tinytuya included);
 *  - accept local control on TCP 6668, protocol 3.3: 55AA frame,
 *    CMD_CONTROL(7), payload = "3.3" + 12 zero bytes + AES-128-ECB
 *    (localKey) of {"devId":..,"dps":{..}}. DP_QUERY(10) reads dps.
 *
 * Honest limit: control needs the device's 16-char local key, which
 * Tuya only exposes through a Tuya IoT cloud project (or rooted /
 * proxied app traffic). Discovery alone -- gwId, IP, version -- is
 * account-free, so bulbs are FOUND here with no sign-in; turning
 * them on/off locally needs that key pasted once (stored encrypted
 * via the app secret store). Without it, Google Home still works.
 *
 * Bulb dps (3.3 colour bulbs): "1" power bool, "2" mode
 * (white/colour/scene/music), "3" brightness 10-1000, "4" colour
 * temp 0-1000, "5" colour hex HSV (hhhh ssss vvvv).
 */
public final class TuyaProtocol {
    private TuyaProtocol() {}

    public static final int UDP_PORT_PLAIN = 6666;
    public static final int UDP_PORT_ENCRYPTED = 6667;
    public static final int TCP_PORT = 6668;
    public static final int CMD_CONTROL = 7;
    public static final int CMD_STATUS = 8;
    public static final int CMD_DP_QUERY = 10;
    private static final int PREFIX = 0x000055AA;
    private static final int SUFFIX = 0x0000AA55;

    // ---------- AES helpers ----------
    static byte[] md5(byte[] in) throws Exception {
        return MessageDigest.getInstance("MD5").digest(in);
    }
    static byte[] aesEcb(byte[] key, byte[] data, boolean encrypt)
            throws Exception {
        Cipher c = Cipher.getInstance("AES/ECB/PKCS5Padding");
        c.init(encrypt ? Cipher.ENCRYPT_MODE : Cipher.DECRYPT_MODE,
                new SecretKeySpec(key, "AES"));
        return c.doFinal(data);
    }
    static byte[] discoveryKey() throws Exception {
        return md5("yGAdlopoPVldABfn".getBytes(StandardCharsets.UTF_8));
    }
    static byte[] keyBytes(String localKey) {
        byte[] k = (localKey == null ? "" : localKey)
                .getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[16];
        System.arraycopy(k, 0, out, 0, Math.min(16, k.length));
        return out;
    }

    // ---------- 55AA framing ----------
    static void put32(ByteArrayOutputStream o, int v) {
        o.write((v >>> 24) & 0xFF); o.write((v >>> 16) & 0xFF);
        o.write((v >>> 8) & 0xFF); o.write(v & 0xFF);
    }
    static int get32(byte[] d, int off) {
        return ((d[off] & 0xFF) << 24) | ((d[off + 1] & 0xFF) << 16)
                | ((d[off + 2] & 0xFF) << 8) | (d[off + 3] & 0xFF);
    }
    /** One 55AA frame: prefix, seq, cmd, len(payload+crc+suffix),
     *  payload, crc32(everything before crc), suffix. */
    public static byte[] frame(int seq, int cmd, byte[] payload) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        put32(o, PREFIX); put32(o, seq); put32(o, cmd);
        put32(o, payload.length + 8);
        o.write(payload, 0, payload.length);
        CRC32 crc = new CRC32();
        byte[] soFar = o.toByteArray();
        crc.update(soFar, 0, soFar.length);
        put32(o, (int) crc.getValue());
        put32(o, SUFFIX);
        return o.toByteArray();
    }
    /** Payload of the first complete 55AA frame, or null. Tolerates
     *  the 4-byte return-code prefix devices add to replies. */
    public static byte[] framePayload(byte[] d, int len, int[] cmdOut) {
        if (d == null || len < 24) return null;
        for (int start = 0; start + 16 <= len; start++) {
            if (get32(d, start) != PREFIX) continue;
            int cmd = get32(d, start + 8);
            int plen = get32(d, start + 12);
            if (plen < 8 || start + 16 + plen > len) continue;
            if (get32(d, start + 16 + plen - 4) != SUFFIX) continue;
            int payloadLen = plen - 8;
            byte[] payload = new byte[payloadLen];
            System.arraycopy(d, start + 16, payload, 0, payloadLen);
            if (cmdOut != null && cmdOut.length > 0) cmdOut[0] = cmd;
            return payload;
        }
        return null;
    }

    // ---------- discovery ----------
    /**
     * Parse one discovery beacon (6666 plain or 6667 encrypted).
     * Returns {gwId, ip, version, productKey} or null. The sender IP
     * from the UDP packet wins in the caller if this ip is empty.
     */
    public static String[] parseDiscovery(byte[] d, int len) {
        byte[] payload = framePayload(d, len, null);
        if (payload == null) return null;
        String json = decodePayload(payload);
        if (json == null || !json.contains("gwId")) return null;
        String gwId = GoogleHomeProtocol.jsonString(json, "gwId");
        if (gwId.isEmpty())
            gwId = GoogleHomeProtocol.jsonString(json, "devId");
        if (gwId.isEmpty()) return null;
        return new String[]{gwId,
                GoogleHomeProtocol.jsonString(json, "ip"),
                GoogleHomeProtocol.jsonString(json, "version"),
                GoogleHomeProtocol.jsonString(json, "productKey")};
    }
    /** Plain JSON, or discovery-key AES, or reply retcode+AES. */
    static String decodePayload(byte[] payload) {
        String plain = new String(payload, StandardCharsets.UTF_8);
        if (plain.trim().startsWith("{")) return plain;
        // Replies carry a 4-byte return code before the ciphertext.
        for (int skip : new int[]{0, 4}) {
            if (payload.length - skip < 16
                    || (payload.length - skip) % 16 != 0) continue;
            byte[] ct = new byte[payload.length - skip];
            System.arraycopy(payload, skip, ct, 0, ct.length);
            try {
                String s = new String(aesEcb(discoveryKey(), ct, false),
                        StandardCharsets.UTF_8);
                if (s.trim().startsWith("{")) return s;
            } catch (Exception ignored) {}
        }
        return null;
    }
    /** Test/round-trip helper: an encrypted discovery beacon. */
    public static byte[] discoveryBeacon(String gwId, String ip,
                                         String version) throws Exception {
        String json = "{\"ip\":\"" + ip + "\",\"gwId\":\"" + gwId
                + "\",\"active\":2,\"ablilty\":0,\"encrypt\":true,"
                + "\"productKey\":\"key123\",\"version\":\"" + version
                + "\"}";
        return frame(0, CMD_STATUS, aesEcb(discoveryKey(),
                json.getBytes(StandardCharsets.UTF_8), true));
    }

    // ---------- local control (protocol 3.3, TCP 6668) ----------
    /** dps JSON for a bulb command. action: power/brightness/color/
     *  kelvin, same shape as the other smart-light providers. */
    public static String dpsJson(String action, int v1, int v2, int v3,
                                 int briPct) {
        switch (action) {
            case "power":
                return "{\"1\":" + (v1 == 1) + "}";
            case "brightness": {
                int b = 10 + (int) Math.round(
                        Math.max(0, Math.min(100, v1)) * 990 / 100.0);
                return "{\"2\":\"white\",\"3\":" + b + "}";
            }
            case "kelvin": {
                // 2700K warm -> 0, 6500K cool -> 1000.
                int ct = (int) Math.round(Math.max(0, Math.min(1000,
                        (v1 - 2700) * 1000 / 3800.0)));
                int b = 10 + (int) Math.round(
                        Math.max(1, Math.min(100, briPct)) * 990 / 100.0);
                return "{\"2\":\"white\",\"3\":" + b
                        + ",\"4\":" + ct + "}";
            }
            case "color": {
                int[] hsv = SmartLightProtocol.rgbToHsv(v1, v2, v3);
                int val = Math.max(1, Math.min(100, briPct)) * 10;
                return String.format(Locale.US,
                        "{\"2\":\"colour\",\"5\":\"%04x%04x%04x\"}",
                        hsv[0], hsv[1] * 10, val);
            }
            default:
                return "{}";
        }
    }
    /** Full CONTROL packet for one dps change. */
    public static byte[] controlPacket(String devId, String localKey,
                                       String dps, int seq)
            throws Exception {
        String json = "{\"devId\":\"" + devId + "\",\"uid\":\"\","
                + "\"t\":\"" + (System.currentTimeMillis() / 1000)
                + "\",\"dps\":" + dps + "}";
        byte[] ct = aesEcb(keyBytes(localKey),
                json.getBytes(StandardCharsets.UTF_8), true);
        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        byte[] header = new byte[15]; // "3.3" + 12 zero bytes
        header[0] = '3'; header[1] = '.'; header[2] = '3';
        payload.write(header, 0, header.length);
        payload.write(ct, 0, ct.length);
        return frame(seq, CMD_CONTROL, payload.toByteArray());
    }
    /** DP_QUERY packet (reads current dps). */
    public static byte[] queryPacket(String devId, String localKey,
                                     int seq) throws Exception {
        String json = "{\"gwId\":\"" + devId + "\",\"devId\":\""
                + devId + "\"}";
        byte[] ct = aesEcb(keyBytes(localKey),
                json.getBytes(StandardCharsets.UTF_8), true);
        return frame(seq, CMD_DP_QUERY, ct);
    }
    /** Decrypt a device reply payload (retcode? + [3.3 header?] +
     *  AES(localKey)) back to its JSON, or null. */
    public static String decodeReply(byte[] payload, String localKey) {
        if (payload == null) return null;
        String plain = new String(payload, StandardCharsets.UTF_8);
        int brace = plain.indexOf('{');
        if (brace >= 0 && plain.contains("\"dps\""))
            return plain.substring(brace);
        for (int skip : new int[]{0, 4, 15, 19}) {
            if (payload.length - skip < 16
                    || (payload.length - skip) % 16 != 0) continue;
            byte[] ct = new byte[payload.length - skip];
            System.arraycopy(payload, skip, ct, 0, ct.length);
            try {
                String s = new String(aesEcb(keyBytes(localKey), ct,
                        false), StandardCharsets.UTF_8);
                if (s.contains("\"dps\"")) return s;
            } catch (Exception ignored) {}
        }
        return null;
    }
    /** {on(-1 unknown/0/1), brightnessPct(-1 unknown)} from dps JSON. */
    public static int[] parseDpsState(String json) {
        int on = -1, bri = -1;
        if (json != null) {
            if (json.contains("\"1\":true")) on = 1;
            else if (json.contains("\"1\":false")) on = 0;
            double b = GoogleHomeProtocol.jsonDouble(json, "3", -1);
            if (b >= 0) bri = (int) Math.round(
                    Math.max(0, Math.min(100, (b - 10) * 100 / 990.0)));
        }
        return new int[]{on, bri};
    }
}
