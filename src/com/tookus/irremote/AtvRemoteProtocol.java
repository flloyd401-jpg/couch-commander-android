package com.tookus.irremote;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Android TV Remote v2 wire protocol (the Google TV phone-app protocol):
 * pairing on TLS 6467 with a 6-hex code shown on the TV, control on
 * TLS 6466. No ADB / developer options needed -- this is the path for
 * Bluetooth-remote sets (e.g. Hauser) that ignore IR and have debugging
 * off. Messages are protobuf, framed by a varint length prefix.
 * Pure Java (no Android APIs) so it unit-tests on the JVM.
 */
public final class AtvRemoteProtocol {
    private AtvRemoteProtocol() {}

    public static final int PAIRING_PORT = 6467;
    public static final int REMOTE_PORT = 6466;
    public static final int PROTOCOL_VERSION = 2;
    public static final int STATUS_OK = 200;
    public static final int CONFIGURE_CODE = 622; // feature mask reference clients send
    public static final int DIRECTION_SHORT = 3;

    // PairingMessage fields
    static final int PM_VERSION = 1, PM_STATUS = 2, PM_REQUEST = 10,
            PM_REQUEST_ACK = 11, PM_OPTION = 20, PM_CONFIGURATION = 30,
            PM_CONFIGURATION_ACK = 31, PM_SECRET = 40, PM_SECRET_ACK = 41;
    // RemoteMessage fields
    public static final int RM_CONFIGURE = 1, RM_SET_ACTIVE = 2, RM_ERROR = 3,
            RM_PING_REQUEST = 8, RM_PING_RESPONSE = 9, RM_KEY_INJECT = 10,
            RM_IME_KEY_INJECT = 20, RM_START = 40, RM_SET_VOLUME = 50,
            RM_APP_LINK = 90;

    // ---------- protobuf-lite writer ----------
    static final class Writer {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        Writer varintField(int field, long value) {
            writeVarint(((long) field << 3) | 0);
            writeVarint(value);
            return this;
        }
        Writer bytesField(int field, byte[] data) {
            writeVarint(((long) field << 3) | 2);
            writeVarint(data.length);
            out.write(data, 0, data.length);
            return this;
        }
        Writer stringField(int field, String s) {
            return bytesField(field, s.getBytes(StandardCharsets.UTF_8));
        }
        Writer messageField(int field, Writer body) {
            return bytesField(field, body.out.toByteArray());
        }
        void writeVarint(long v) {
            long x = v;
            while (true) {
                int b = (int) (x & 0x7F);
                x >>>= 7;
                if (x == 0) { out.write(b); return; }
                out.write(b | 0x80);
            }
        }
        byte[] delimited() {
            byte[] body = out.toByteArray();
            Writer head = new Writer();
            head.writeVarint(body.length);
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            all.write(head.out.toByteArray(), 0, head.out.size());
            all.write(body, 0, body.length);
            return all.toByteArray();
        }
    }

    /** Decode one protobuf body into field -> list of {wireType, Long|byte[]}. */
    public static Map<Integer, List<Object[]>> decode(byte[] raw) {
        Map<Integer, List<Object[]>> map = new HashMap<>();
        int[] pos = {0};
        while (pos[0] < raw.length) {
            long tag = readVarint(raw, pos);
            if (tag < 0) break;
            int field = (int) (tag >>> 3), wire = (int) (tag & 7);
            Object value;
            if (wire == 0) {
                value = readVarint(raw, pos);
                if ((Long) value < 0 && pos[0] > raw.length) break;
            } else if (wire == 2) {
                long len = readVarint(raw, pos);
                if (len < 0 || pos[0] + len > raw.length) break;
                byte[] b = new byte[(int) len];
                System.arraycopy(raw, pos[0], b, 0, (int) len);
                pos[0] += (int) len;
                value = b;
            } else if (wire == 1) { // 64-bit
                if (pos[0] + 8 > raw.length) break;
                byte[] b = new byte[8];
                System.arraycopy(raw, pos[0], b, 0, 8); pos[0] += 8; value = b;
            } else if (wire == 5) { // 32-bit
                if (pos[0] + 4 > raw.length) break;
                byte[] b = new byte[4];
                System.arraycopy(raw, pos[0], b, 0, 4); pos[0] += 4; value = b;
            } else break;
            List<Object[]> list = map.get(field);
            if (list == null) { list = new ArrayList<>(); map.put(field, list); }
            list.add(new Object[]{wire, value});
        }
        return map;
    }
    static long readVarint(byte[] raw, int[] pos) {
        long result = 0; int shift = 0;
        while (pos[0] < raw.length && shift < 64) {
            int b = raw[pos[0]++] & 0xFF;
            result |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return result;
            shift += 7;
        }
        return -1;
    }
    public static boolean has(Map<Integer, List<Object[]>> m, int field) {
        return m != null && m.containsKey(field);
    }
    public static long varint(Map<Integer, List<Object[]>> m, int field, long dflt) {
        if (!has(m, field)) return dflt;
        Object v = m.get(field).get(0)[1];
        return v instanceof Long ? (Long) v : dflt;
    }
    public static byte[] bytes(Map<Integer, List<Object[]>> m, int field) {
        if (!has(m, field)) return null;
        Object v = m.get(field).get(0)[1];
        return v instanceof byte[] ? (byte[]) v : null;
    }
    public static Map<Integer, List<Object[]>> message(
            Map<Integer, List<Object[]>> m, int field) {
        byte[] b = bytes(m, field);
        return b == null ? null : decode(b);
    }
    public static String string(Map<Integer, List<Object[]>> m, int field) {
        byte[] b = bytes(m, field);
        return b == null ? "" : new String(b, StandardCharsets.UTF_8);
    }

    // ---------- pairing messages (6467) ----------
    static byte[] pairingEnvelope(int field, Writer body) {
        return new Writer()
                .varintField(PM_VERSION, PROTOCOL_VERSION)
                .varintField(PM_STATUS, STATUS_OK)
                .messageField(field, body)
                .delimited();
    }
    static Writer encoding() {
        return new Writer().varintField(1, 3).varintField(2, 6); // hex, 6 symbols
    }
    public static byte[] pairingRequest(String serviceName, String clientName) {
        return pairingEnvelope(PM_REQUEST, new Writer()
                .stringField(1, serviceName).stringField(2, clientName));
    }
    public static byte[] pairingOption() {
        return pairingEnvelope(PM_OPTION, new Writer()
                .messageField(1, encoding()).varintField(3, 1)); // input role
    }
    public static byte[] pairingConfiguration() {
        return pairingEnvelope(PM_CONFIGURATION, new Writer()
                .messageField(1, encoding()).varintField(2, 1));
    }
    public static byte[] pairingSecret(byte[] secret) {
        return pairingEnvelope(PM_SECRET, new Writer().bytesField(1, secret));
    }
    public static int pairingStatus(Map<Integer, List<Object[]>> m) {
        return (int) varint(m, PM_STATUS, 0);
    }
    public static String statusText(int status) {
        switch (status) {
            case 200: return "ok";
            case 400: return "TV rejected the request";
            case 401: return "TV rejected the pairing configuration";
            case 402: return "wrong pairing code";
            default: return "status " + status;
        }
    }

    /** Normalize a user-typed code: strip spaces/dashes, uppercase. */
    public static String normalizeCode(String raw) {
        return raw == null ? "" : raw.trim().replace(" ", "").replace("-", "")
                .toUpperCase(Locale.US);
    }
    public static boolean validCodeFormat(String code) {
        if (code == null || code.length() != 6) return false;
        for (char c : code.toCharArray())
            if (!((c >= '0' && c <= '9') || (c >= 'A' && c <= 'F'))) return false;
        return true;
    }
    static byte[] unsignedBytes(BigInteger v) {
        byte[] b = v.toByteArray();
        int off = 0;
        while (off < b.length - 1 && b[off] == 0) off++;
        if (off == 0) return b;
        byte[] out = new byte[b.length - off];
        System.arraycopy(b, off, out, 0, out.length);
        return out;
    }
    /**
     * Polo secret: SHA-256(client modulus || client exponent ||
     * server modulus || server exponent || last 2 code bytes).
     * Returns null when the digest's first byte doesn't match the
     * code's first byte (mistyped code / wrong TV cert).
     */
    public static byte[] computeSecret(RSAPublicKey client, RSAPublicKey server,
                                       String rawCode) throws Exception {
        String code = normalizeCode(rawCode);
        if (!validCodeFormat(code)) return null;
        byte[] codeBytes = new byte[3];
        for (int i = 0; i < 3; i++)
            codeBytes[i] = (byte) Integer.parseInt(code.substring(i * 2, i * 2 + 2), 16);
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(unsignedBytes(client.getModulus()));
        md.update(unsignedBytes(client.getPublicExponent()));
        md.update(unsignedBytes(server.getModulus()));
        md.update(unsignedBytes(server.getPublicExponent()));
        md.update(codeBytes, 1, 2);
        byte[] digest = md.digest();
        return digest[0] == codeBytes[0] ? digest : null;
    }

    // ---------- remote messages (6466) ----------
    public static byte[] remoteConfigure(String model, String vendor,
                                         String pkg, String appVersion) {
        Writer info = new Writer().stringField(1, model).stringField(2, vendor)
                .varintField(3, 1).stringField(4, "1")
                .stringField(5, pkg).stringField(6, appVersion);
        return new Writer().messageField(RM_CONFIGURE, new Writer()
                .varintField(1, CONFIGURE_CODE).messageField(2, info)).delimited();
    }
    public static byte[] remoteSetActive() {
        return new Writer().messageField(RM_SET_ACTIVE,
                new Writer().varintField(1, CONFIGURE_CODE)).delimited();
    }
    public static byte[] remotePingResponse(long val1) {
        return new Writer().messageField(RM_PING_RESPONSE,
                new Writer().varintField(1, val1)).delimited();
    }
    public static byte[] remoteKeyInject(int keyCode) {
        return new Writer().messageField(RM_KEY_INJECT, new Writer()
                .varintField(1, keyCode)
                .varintField(2, DIRECTION_SHORT)).delimited();
    }
    public static byte[] remoteAppLink(String appLink) {
        return new Writer().messageField(RM_APP_LINK,
                new Writer().stringField(1, appLink)).delimited();
    }
    /** Android keycode for a typed character, or -1. */
    public static int textKeyCode(char c) {
        if (c >= 'a' && c <= 'z') return 29 + (c - 'a');
        if (c >= 'A' && c <= 'Z') return 29 + (c - 'A');
        if (c >= '0' && c <= '9') return 7 + (c - '0');
        switch (c) {
            case ' ': return 62;
            case '.': return 56;
            case ',': return 55;
            case '-': return 69;
            case '\'': return 75;
            case '@': return 77;
            default: return -1;
        }
    }

    // ---------- self-signed client certificate (DER, hand-rolled) ----------
    // Android has no public API to mint an X.509 cert; the TV only needs
    // a stable RSA identity to trust after pairing, so we build a v3
    // self-signed cert directly. Returns {pkcs8Private, certDer}.
    public static byte[][] generateIdentity() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair kp = gen.generateKeyPair();
        byte[] cert = selfSignedCert(kp);
        return new byte[][]{kp.getPrivate().getEncoded(), cert};
    }
    static byte[] selfSignedCert(KeyPair kp) throws Exception {
        byte[] algId = seq(oid(new int[]{1, 2, 840, 113549, 1, 1, 11}), nul());
        byte[] name = seq(set(seq(oid(new int[]{2, 5, 4, 3}),
                utf8("Couch Commander"))));
        long now = System.currentTimeMillis();
        byte[] validity = seq(utcTime(new Date(now - 86400000L)),
                utcTime(new Date(now + 20L * 365 * 86400000L)));
        // extensions: basicConstraints CA=false, keyUsage DS+KE,
        // extKeyUsage clientAuth
        byte[] basic = seq(oid(new int[]{2, 5, 29, 19}),
                octet(seq(new byte[0])));
        byte[] keyUsage = seq(oid(new int[]{2, 5, 29, 15}),
                octet(bitString(new byte[]{(byte) 0xA0}, 5)));
        byte[] extKey = seq(oid(new int[]{2, 5, 29, 37}),
                octet(seq(oid(new int[]{1, 3, 6, 1, 5, 5, 7, 3, 2}))));
        byte[] extensions = explicit(3, seq(basic, keyUsage, extKey));
        byte[] tbs = seq(
                explicit(0, integer(BigInteger.valueOf(2))),
                integer(new BigInteger(64, new java.security.SecureRandom())
                        .abs().add(BigInteger.ONE)),
                algId, name, validity, name,
                kp.getPublic().getEncoded(), // already SubjectPublicKeyInfo
                extensions);
        Signature sig = Signature.getInstance("SHA256withRSA");
        sig.initSign(kp.getPrivate());
        sig.update(tbs);
        return seq(tbs, algId, bitString(sig.sign(), 0));
    }
    static byte[] der(int tag, byte[] content) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        int len = content.length;
        if (len < 128) out.write(len);
        else if (len < 256) { out.write(0x81); out.write(len); }
        else { out.write(0x82); out.write(len >> 8); out.write(len & 0xFF); }
        out.write(content, 0, len);
        return out.toByteArray();
    }
    static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) out.write(p, 0, p.length);
        return out.toByteArray();
    }
    static byte[] seq(byte[]... parts) { return der(0x30, concat(parts)); }
    static byte[] set(byte[]... parts) { return der(0x31, concat(parts)); }
    static byte[] explicit(int n, byte[] content) { return der(0xA0 + n, content); }
    static byte[] nul() { return new byte[]{0x05, 0x00}; }
    static byte[] octet(byte[] content) { return der(0x04, content); }
    static byte[] utf8(String s) { return der(0x0C, s.getBytes(StandardCharsets.UTF_8)); }
    static byte[] integer(BigInteger v) { return der(0x02, v.toByteArray()); }
    static byte[] bitString(byte[] data, int unusedBits) {
        byte[] content = new byte[data.length + 1];
        content[0] = (byte) unusedBits;
        System.arraycopy(data, 0, content, 1, data.length);
        return der(0x03, content);
    }
    static byte[] utcTime(Date d) {
        SimpleDateFormat f = new SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return der(0x17, f.format(d).getBytes(StandardCharsets.US_ASCII));
    }
    static byte[] oid(int[] arcs) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(arcs[0] * 40 + arcs[1]);
        for (int i = 2; i < arcs.length; i++) {
            int v = arcs[i];
            int[] stack = new int[5]; int n = 0;
            stack[n++] = v & 0x7F; v >>>= 7;
            while (v > 0) { stack[n++] = 0x80 | (v & 0x7F); v >>>= 7; }
            for (int j = n - 1; j >= 0; j--) body.write(stack[j]);
        }
        return der(0x06, body.toByteArray());
    }
}
