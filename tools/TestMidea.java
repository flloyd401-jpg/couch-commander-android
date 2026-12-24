import com.tookus.irremote.MideaProtocol;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;

/** v7.50 Midea MSmartHome sign-in + local LAN control;
 * v7.51 40002 session-replaced message + masUrl query
 * preservation.
 * Pure-protocol host test: cloud vectors computed independently
 * (python hashlib/hmac + openssl AES), synthetic discovery /
 * AA / PacketBuilder / 8370 frames. No network, no real
 * account, no real token. */
public class TestMidea {
    static int fails = 0;
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) fails++;
    }
    static boolean throwsEx(ThrowingRunnable r) {
        try { r.run(); return false; }
        catch (Exception e) { return true; }
    }
    interface ThrowingRunnable { void run() throws Exception; }

    public static void main(String[] args) throws Exception {
        // ---- hashes / cloud vectors (independent) ----
        check("deviceIdForAccount", MideaProtocol
                .deviceIdForAccount("justin@example.com")
                .equals("9e60874e8011b73c"));
        check("sign vector", MideaProtocol.sign(
                "{\"src\":\"1010\",\"format\":\"2\"}",
                "1700000000").equals("84cddb77ef06ac3586f098097"
                        + "e68d772fa8951bae3fbb42f72a7f7ed5c68daf5"));
        check("authorization header", MideaProtocol
                .authorizationHeader().equals("Basic YWMyMWI5Zjlj"
                        + "YmZlNGNhNWE4ODU2MmVmMjVlMmI3Njg6"
                        + "bWVpY2xvdWQ="));
        check("encryptPassword vector", MideaProtocol
                .encryptPassword("123456789", "s3cret!")
                .equals("237cc95ed5a2074f6ff770fafd8eddbabd905b5"
                        + "d0f9f4d7f6a403afcbd59d9f7"));
        check("iamPassword vector", MideaProtocol
                .iamPassword("123456789", "s3cret!")
                .equals("71ca5262e17480a22da798f16abcbb3f19278eb"
                        + "830d2307169c36000d74dcbfd"));
        check("route account encrypt vector", MideaProtocol
                .encryptAccountForRoute("justin@example.com")
                .equals("95a4eac71d6ccaec9aca0a9323e12e3b73695b"
                        + "52d8748b0d38e186908a36d4c1"));
        check("stampUtc", MideaProtocol.stampUtc(1798119523120L)
                .equals("20261224133843"));
        check("reqId shape", MideaProtocol.reqIdRandom().length()
                == 32 && MideaProtocol.isHex(
                        MideaProtocol.reqIdRandom()));

        String general = MideaProtocol.generalJson(
                "justin@example.com", null, "20261224133843",
                "0123456789abcdef0123456789abcdef");
        check("general order + uid null", general.startsWith(
                "\"src\":\"1010\",\"format\":\"2\",\"stamp\":"
                        + "\"20261224133843\",\"platformId\":\"1\","
                        + "\"deviceId\":\"9e60874e8011b73c\","
                        + "\"reqId\":\"0123456789abcdef0123456789"
                        + "abcdef\",\"uid\":null,\"clientType\":"
                        + "\"1\",\"appId\":\"1010\",\"language\":"
                        + "\"en_US\""));
        String generalUid = MideaProtocol.generalJson(
                "justin@example.com", "uid-9", "20261224133843",
                "aa", "8");
        check("general uid string + clientType 8",
                generalUid.contains("\"uid\":\"uid-9\"")
                        && generalUid.contains("\"clientType\":8"));
        String login = MideaProtocol.loginBody(
                "justin@example.com", "s3cret!", "123456789",
                "20261224133843", "0123456789abcdef0123456789abcdef");
        check("login body hashes, no plain password",
                login.contains("\"iampwd\":\"71ca5262")
                        && login.contains("\"password\":\"237cc95e")
                        && !login.contains("s3cret!")
                        && !login.contains("\"uid\"")
                        && login.contains("\"loginAccount\":"
                                + "\"justin@example.com\"")
                        && login.contains("\"appKey\":\""
                                + MideaProtocol.APP_KEY + "\"")
                        && login.contains("\"platform\":\"2\"")
                        && login.endsWith("\"stamp\":"
                                + "\"20261224133843\"}"));

        // SN key derivation + decrypt (openssl vectors)
        byte[][] keys = MideaProtocol.aesKeysFromLogin(
                "9c3cbae92cde658a41a2f053cd8c2daff954fb0103abc6"
                        + "dbb2776efddfe43629",
                "c34d95602a528c4968ff15e7ca105d2dbe6ccfa58d0bf"
                        + "985b65f045fc142e318");
        check("aes key from accessToken", new String(keys[0],
                StandardCharsets.US_ASCII)
                .equals("0123456789abcdef"));
        check("aes iv from randomData", new String(keys[1],
                StandardCharsets.US_ASCII)
                .equals("fedcba9876543210"));
        check("decryptSn vector", MideaProtocol.decryptSn(
                "4b73ce88d1e04c3cb0a2817205bf364ae15ca631c867437"
                        + "f9183a1729af9db16", keys[0], keys[1])
                .equals("SN1234567890ABCD"));

        // udpid vectors (python hashlib)
        check("udpid method1", MideaProtocol.udpid(
                1234567890123L, 1)
                .equals("5152d209ad582441dbf54dd1fdb747c0"));
        check("udpid method2", MideaProtocol.udpid(
                1234567890123L, 2)
                .equals("2d908024eb2a1fd3653d4dcaffbd0f6d"));
        check("udpid BE id method1", MideaProtocol.udpid(
                0xA1B2C3D4E5F6L, 1)
                .equals("5ac0f32d0b623370c6f0c76b358d5f26"));
        check("udpid BE id method2", MideaProtocol.udpid(
                0xA1B2C3D4E5F6L, 2)
                .equals("25d8ff4ffafe028be370dfae1772e081"));

        // cloud JSON helpers / errors
        // v7.51: masUrl kept intact (reference keeps it as-is
        // and update_query(alias=) per call); only a trailing
        // path slash is dropped, query parts are preserved.
        check("masUrl base keeps query", MideaProtocol
                .apiBaseFromMasUrl("https://example.com/mas/v5"
                        + "/app/proxy?alias=/x")
                .equals("https://example.com/mas/v5/app/proxy"
                        + "?alias=/x"));
        check("masUrl base no query + trailing slash",
                MideaProtocol.apiBaseFromMasUrl(
                        "https://example.com/proxy/")
                        .equals("https://example.com/proxy"));
        check("masUrl base slash before query", MideaProtocol
                .apiBaseFromMasUrl(
                        "https://example.com/proxy/?alias=")
                .equals("https://example.com/proxy?alias="));
        check("masUrl base keeps other params", MideaProtocol
                .apiBaseFromMasUrl("https://example.com/proxy"
                        + "?region=us&alias=")
                .equals("https://example.com/proxy"
                        + "?region=us&alias="));
        check("masUrl base empty/null", MideaProtocol
                .apiBaseFromMasUrl("").equals("")
                && MideaProtocol.apiBaseFromMasUrl(null)
                        .equals(""));
        check("apiUrl", MideaProtocol.apiUrl(
                "https://example.com/proxy",
                "/v1/iot/secure/getToken").equals(
                "https://example.com/proxy?alias="
                        + "/v1/iot/secure/getToken"));
        check("apiUrl empty alias replaced", MideaProtocol
                .apiUrl("https://example.com/proxy?alias=",
                        "/mj/user/login").equals(
                        "https://example.com/proxy?alias="
                                + "/mj/user/login"));
        check("apiUrl existing alias replaced, not duplicated",
                MideaProtocol.apiUrl("https://example.com/proxy"
                        + "?alias=/old/endpoint",
                        "/v1/appliance/user/list/get").equals(
                        "https://example.com/proxy?alias="
                                + "/v1/appliance/user/list/get"));
        check("apiUrl other params preserved around alias",
                MideaProtocol.apiUrl("https://example.com/proxy"
                        + "?region=us&alias=/old&v=2",
                        "/v1/iot/secure/getToken").equals(
                        "https://example.com/proxy?region=us"
                                + "&alias=/v1/iot/secure/getToken"
                                + "&v=2"));
        check("apiUrl alias appended after other params",
                MideaProtocol.apiUrl("https://example.com/proxy"
                        + "?region=us",
                        "/v1/user/login/id/get").equals(
                        "https://example.com/proxy?region=us"
                                + "&alias=/v1/user/login/id/get"));
        check("apiUrl bare question mark", MideaProtocol.apiUrl(
                "https://example.com/proxy?",
                "/mj/user/login").equals(
                "https://example.com/proxy?alias=/mj/user/login"));
        check("apiUrl trailing ampersand", MideaProtocol.apiUrl(
                "https://example.com/proxy?region=us&",
                "/mj/user/login").equals(
                "https://example.com/proxy?region=us"
                        + "&alias=/mj/user/login"));
        check("apiUrl duplicate alias collapsed", MideaProtocol
                .apiUrl("https://example.com/proxy"
                        + "?alias=/a&alias=/b",
                        "/mj/user/login").equals(
                        "https://example.com/proxy?alias="
                                + "/mj/user/login"));
        check("apiUrl default base", MideaProtocol.apiUrl("",
                "/mj/user/login").equals(
                MideaProtocol.DEFAULT_API_BASE
                        + "?alias=/mj/user/login")
                && MideaProtocol.apiUrl(null, "/mj/user/login")
                        .equals(MideaProtocol.DEFAULT_API_BASE
                                + "?alias=/mj/user/login"));
        check("jsonStringField masUrl", MideaProtocol
                .jsonStringField("{\"code\":0,\"data\":"
                        + "{\"masUrl\":\"https://h/p?alias=/a\"}}",
                        "masUrl").equals("https://h/p?alias=/a"));
        check("jsonStringField escape", MideaProtocol
                .jsonStringField("{\"msg\":\"a\\\"b\\n\"}", "msg")
                .equals("a\"b\n"));
        check("errorCode number", MideaProtocol.errorCode(
                "{\"code\":3201,\"msg\":\"no\"}") == 3201);
        check("errorCode quoted", MideaProtocol.errorCode(
                "{\"code\":\"0\",\"msg\":\"ok\"}") == 0);
        check("errorMsg", MideaProtocol.errorMsg(
                "{\"code\":1,\"msg\":\"bad\"}").equals("bad"));
        check("cloud error 3201 guidance", MideaProtocol
                .cloudErrorMessage(3201, "no permission")
                .contains("doesn't own")
                && MideaProtocol.cloudErrorMessage(3201, "")
                        .contains("Google Home link alone"));
        check("cloud error 3102 guidance", MideaProtocol
                .cloudErrorMessage(3102, "").contains("migrated"));
        check("cloud error 3004/9999", MideaProtocol
                .cloudErrorMessage(3004, "").contains("3004")
                && MideaProtocol.cloudErrorMessage(9999, "")
                        .contains("busy"));
        // v7.51: 40002 = session replaced (login succeeded,
        // SmartHome app signed back in). Honest message, and
        // never "check email/password" -- credentials were
        // accepted.
        String msg40002 = MideaProtocol.cloudErrorMessage(40002,
                "user token not exist");
        check("cloud error 40002 session replaced",
                msg40002.contains("session was replaced")
                && msg40002.contains("40002")
                && msg40002.contains("one sign-in at a time")
                && msg40002.contains("SmartHome app")
                && msg40002.contains("email/password were "
                        + "accepted")
                && msg40002.contains("user token not exist"));
        check("cloud error 40002 does not blame credentials",
                !msg40002.contains("Check the email/password")
                && !msg40002.toLowerCase().contains(
                        "sign-in failed"));
        check("normalizeType", MideaProtocol.normalizeType("fd")
                .equals("FD")
                && MideaProtocol.normalizeType("0x00A1")
                        .equals("A1")
                && MideaProtocol.typeFromHex("FD") == 0xFD);

        // ---- CRC8 / AA frames ----
        int[] crcFirst = {0x00,0x5E,0xBC,0xE2,0x61,0x3F,0xDD,0x83,
                0xC2,0x9C,0x7E,0x20,0xA3,0xFD,0x1F,0x41};
        boolean crcOk = true;
        for (int i = 0; i < 16; i++)
            if (MideaProtocol.crc8(new byte[]{(byte) i})
                    != crcFirst[i]) crcOk = false;
        check("crc8 table head", crcOk);
        check("crc8 check value", MideaProtocol.crc8(
                "123456789".getBytes(StandardCharsets.US_ASCII))
                == 0xA1);

        byte[] fdQuery = MideaProtocol.queryCommand(0xFD, 7);
        check("FD query frame shape", (fdQuery[0] & 0xFF) == 0xAA
                && fdQuery[1] == 10 + 22
                && (fdQuery[2] & 0xFF) == 0xFD
                && fdQuery[9] == 0x03
                && fdQuery[10] == 0x41
                && (fdQuery[11] & 0xFF) == 0x81
                && fdQuery[12] == 0 && (fdQuery[13] & 0xFF) == 0xFF
                && fdQuery[14] == 0x03 && fdQuery[17] == 0x02
                && fdQuery[10 + 20] == 7);
        int sum = 0;
        for (int i = 1; i < fdQuery.length - 1; i++)
            sum += fdQuery[i] & 0xFF;
        check("AA checksum", fdQuery[fdQuery.length - 1]
                == (byte) ((~sum + 1) & 0xFF));
        check("AA body crc", (fdQuery[fdQuery.length - 2] & 0xFF)
                == MideaProtocol.crc8(fdQuery, 10,
                        fdQuery.length - 12));
        byte[] a1Query = MideaProtocol.queryCommand(0xA1, 0);
        check("A1 query fields", a1Query[14] == 0
                && a1Query[17] == 0
                && (a1Query[2] & 0xFF) == 0xA1);

        check("FD set fields", Arrays.equals(
                MideaProtocol.fdSetFields(true, 60, 50, 2, 1),
                new int[]{0x43,0,60,0,0,0,50,0,1,2,
                        0,0,0,0,0,0,0,0,0,0,0}));
        check("A1 set fields", Arrays.equals(
                MideaProtocol.a1SetFields(false, 1, 80, 45),
                new int[]{0x42,1,80,0,0,0,45,0,0,0,0,0,50,
                        0,0,0,0,0,0,0}));
        MideaProtocol.State cur = new MideaProtocol.State();
        cur.known = true; cur.power = true; cur.mode = 2;
        cur.screen = 3; cur.fan = 60; cur.target = 50;
        byte[] fdSet = MideaProtocol.setCommand(0xFD, cur, false,
                60, 55, 9);
        check("FD set preserves mode/screen", fdSet[9] == 0x02
                && fdSet[10] == 0x48 && fdSet[11] == 0x42
                && fdSet[13] == 60 && fdSet[17] == 55
                && fdSet[19] == 3 && fdSet[20] == 2);
        byte[] a1Set = MideaProtocol.setCommand(0xA1, cur, true,
                40, 40, 1);
        check("A1 set preserves mode", a1Set[11] == 0x43
                && a1Set[12] == 2 && a1Set[13] == 40);

        // status parse
        byte[] body = new byte[20];
        body[0] = (byte) 0xA0; body[1] = 1; body[3] = 60;
        body[7] = 50; body[9] = 2; body[10] = 2; // tank 0-ish/mode2
        body[16] = 45; body[17] = 93; // 21.5C
        byte[] aa = new byte[10 + body.length + 1];
        aa[0] = (byte) 0xAA; aa[1] = (byte) (10 + body.length);
        aa[2] = (byte) 0xFD;
        System.arraycopy(body, 0, aa, 10, body.length);
        MideaProtocol.State st = MideaProtocol.parseAaFrame(aa,
                0xFD);
        check("FD status parse", st != null && st.known && st.power
                && st.fan == 60 && st.target == 50
                && st.currentHumidity == 45
                && Math.abs(st.tempC - 21.5) < 0.01
                && st.mode == 2 && st.screen == 2
                && st.tank == 0);
        check("summary", MideaProtocol.summary(st).contains("On")
                && MideaProtocol.summary(st).contains("Humidity 45%")
                && MideaProtocol.summary(st).contains("Target 50%")
                && MideaProtocol.summary(st).contains("Fan 60")
                && MideaProtocol.summary(st).contains("21.5")
                && MideaProtocol.summary(st)
                        .contains("Tank OK"));
        body[0] = (byte) 0xC8; body[8] = (byte) (1 << 4);
        System.arraycopy(body, 0, aa, 10, body.length);
        check("FD C8 mode", MideaProtocol.parseAaFrame(aa, 0xFD)
                .mode == 1);
        body[0] = (byte) 0xA0; body[1] = 0; body[2] = 2;
        body[10] = 1;
        System.arraycopy(body, 0, aa, 10, body.length);
        MideaProtocol.State a1st = MideaProtocol.parseAaFrame(aa,
                0xA1);
        check("A1 status parse", a1st != null && !a1st.power
                && a1st.mode == 2 && a1st.tank == 1
                && MideaProtocol.summary(a1st)
                        .contains("Tank: check"));
        check("fan cycle + clamp",
                MideaProtocol.nextFanSpeed(0xFD, 80) == 102
                && MideaProtocol.nextFanSpeed(0xFD, 102) == 40
                && MideaProtocol.nextFanSpeed(0xA1, 80) == 40
                && MideaProtocol.clampTarget(10) == 30
                && MideaProtocol.clampTarget(95) == 80);

        // ---- discovery synthetic (port 6444 LE, device id, SN) ----
        byte[] reply = new byte[80];
        reply[4] = 0x2C; reply[5] = 0x19; // 6444 little-endian
        String sn = "SN1234567" + "HUMID123" + "XYZ0123456789AB";
        System.arraycopy(sn.getBytes(StandardCharsets.US_ASCII), 0,
                reply, 8, 32);
        String ssid = "net_fd_ABC123";
        reply[40] = (byte) ssid.length();
        System.arraycopy(ssid.getBytes(StandardCharsets.US_ASCII),
                0, reply, 41, ssid.length());
        int subAt = 57 + ssid.length();
        reply[subAt] = 0x34; reply[subAt + 1] = 0x12;
        byte[] enc = MideaProtocol.aesEcbEncrypt(reply,
                MideaProtocol.discoveryKey());
        long devId = 0xA1B2C3D4E5F6L;
        byte[] outer = new byte[40 + enc.length + 16];
        outer[0] = 0x5A; outer[1] = 0x5A;
        outer[2] = 0x01; outer[3] = 0x11;
        for (int i = 0; i < 6; i++)
            outer[20 + i] = (byte) (devId >> (i * 8));
        System.arraycopy(enc, 0, outer, 40, enc.length);
        String[] hit2 = MideaProtocol.parseDiscovery(outer,
                outer.length);
        check("discovery V2 parse", hit2 != null
                && hit2[0].equals("FD")
                && hit2[1].equals("Humidifier")
                && hit2[2].equals("HUMID123")
                && hit2[3].equals("2")
                && hit2[4].equals("6444")
                && hit2[6].equals(Long.toString(devId))
                && hit2[7].equals(sn)
                && hit2[8].equals("4660"));
        byte[] v3 = new byte[8 + outer.length + 16];
        v3[0] = (byte) 0x83; v3[1] = 0x70; v3[4] = 0x20;
        System.arraycopy(outer, 0, v3, 8, outer.length);
        String[] hit3 = MideaProtocol.parseDiscovery(v3, v3.length);
        check("discovery V3 parse", hit3 != null
                && hit3[3].equals("3") && hit3[4].equals("6444")
                && hit3[6].equals(Long.toString(devId))
                && hit3[7].equals(sn));
        check("discovery garbage null",
                MideaProtocol.parseDiscovery(new byte[200], 200)
                        == null);

        // ---- PacketBuilder / V2 framing ----
        byte[] packet = MideaProtocol.packetBuilder(devId, fdQuery,
                1798119523120L);
        int field = (packet[4] & 0xFF) | ((packet[5] & 0xFF) << 8);
        check("packet header/length", packet[0] == 0x5A
                && packet[1] == 0x5A && packet[2] == 0x01
                && packet[3] == 0x11 && field == packet.length
                && packet[6] == 0x20);
        check("packet time bytes reversed pairs",
                Arrays.equals(Arrays.copyOfRange(packet, 12, 20),
                        new byte[]{12,43,38,13,24,12,26,20}));
        long packetId = 0;
        for (int i = 7; i >= 0; i--)
            packetId = (packetId << 8) | (packet[20 + i] & 0xFFL);
        check("packet device id LE", packetId == devId);
        check("extractAaFrame roundtrip", Arrays.equals(
                MideaProtocol.extractAaFrame(packet), fdQuery));
        check("v2FrameTotal md5", MideaProtocol.v2FrameTotal(
                packet, 0, packet.length) == packet.length);
        check("v2FrameTotal needs more", MideaProtocol
                .v2FrameTotal(packet, 0, 40) == -1);
        // field-excludes-md5 variant, md5 recomputed over it
        byte[] variant = packet.clone();
        int vField = packet.length - 16;
        variant[4] = (byte) vField;
        variant[5] = (byte) (vField >> 8);
        byte[] salt = MideaProtocol.unhex("78686469776a6e636865"
                + "6b6434643531326368646a7835643865346333393444"
                + "32443753");
        MessageDigest md5 = MessageDigest.getInstance("MD5");
        md5.update(variant, 0, vField);
        md5.update(salt);
        System.arraycopy(md5.digest(), 0, variant, vField, 16);
        check("v2FrameTotal field+16 variant",
                MideaProtocol.v2FrameTotal(variant, 0,
                        variant.length) == variant.length);
        byte[] heartbeat = packet.clone();
        heartbeat[2] = 0x01; heartbeat[3] = 0x10; // 0x1001 LE
        check("heartbeat skipped",
                MideaProtocol.extractAaFrame(heartbeat) == null);
        byte[] errorInner = packet.clone();
        System.arraycopy("ERROR".getBytes(
                StandardCharsets.US_ASCII), 0, errorInner, 0, 5);
        check("ERROR inner throws", throwsEx(() ->
                MideaProtocol.extractAaFrame(errorInner)));

        // ---- 8370 handshake + encrypted roundtrip ----
        byte[] token = new byte[32];
        byte[] key = new byte[32];
        byte[] plain = new byte[32];
        for (int i = 0; i < 32; i++) {
            token[i] = (byte) i;
            key[i] = (byte) (0xA0 + i);
            plain[i] = (byte) (0x40 + i);
        }
        byte[] hs = MideaProtocol.encode8370Handshake(token, 0);
        check("8370 handshake encode", (hs[0] & 0xFF) == 0x83
                && hs[1] == 0x70 && hs[2] == 0 && hs[3] == 32
                && hs[4] == 0x20 && hs[5] == 0
                && hs.length == 40
                && Arrays.equals(Arrays.copyOfRange(hs, 8, 40),
                        token));
        byte[] payload = new byte[64];
        System.arraycopy(MideaProtocol.aesCbcEncryptRaw(plain, key,
                new byte[16]), 0, payload, 0, 32);
        System.arraycopy(MideaProtocol.sha256(plain), 0, payload,
                32, 32);
        byte[] hsReply = new byte[8 + 64];
        hsReply[0] = (byte) 0x83; hsReply[1] = 0x70;
        hsReply[2] = 0; hsReply[3] = 64; hsReply[4] = 0x20;
        hsReply[5] = 0x01;
        System.arraycopy(payload, 0, hsReply, 8, 64);
        byte[] tcpKey = MideaProtocol.tcpKeyFromHandshake(hsReply,
                key);
        boolean xorOk = tcpKey.length == 32;
        for (int i = 0; i < 32; i++)
            if (tcpKey[i] != (byte) (plain[i] ^ key[i]))
                xorOk = false;
        check("tcp key from handshake", xorOk);
        byte[] badReply = hsReply.clone();
        badReply[20] ^= 1;
        check("handshake bad sign throws", throwsEx(() ->
                MideaProtocol.tcpKeyFromHandshake(badReply, key)));
        check("frame8370Total", MideaProtocol.frame8370Total(
                hsReply, 0, hsReply.length) == 72
                && MideaProtocol.frame8370Total(hsReply, 0, 4)
                        == -1);

        byte[] pad = new byte[16];
        for (int i = 0; i < 16; i++) pad[i] = (byte) (0x50 + i);
        byte[] wire = MideaProtocol.encode8370Encrypted(packet,
                tcpKey, 5, pad);
        int wantPad = (packet.length + 2) % 16 == 0 ? 0
                : 16 - ((packet.length + 2) & 0xF);
        check("8370 encrypted header", (wire[5] & 0xF) == 6
                && ((wire[5] >> 4) & 0xF) == wantPad
                && MideaProtocol.frame8370Total(wire, 0,
                        wire.length) == wire.length);
        check("8370 encrypted roundtrip", Arrays.equals(
                MideaProtocol.decode8370Encrypted(wire, tcpKey),
                packet));
        byte[] wrongKey = tcpKey.clone();
        wrongKey[0] ^= 1;
        check("8370 wrong key throws", throwsEx(() ->
                MideaProtocol.decode8370Encrypted(wire,
                        wrongKey)));
        // stream framing: two frames back to back
        byte[] wire2 = MideaProtocol.encode8370Encrypted(packet,
                tcpKey, 6, pad);
        byte[] both = new byte[wire.length + wire2.length];
        System.arraycopy(wire, 0, both, 0, wire.length);
        System.arraycopy(wire2, 0, both, wire.length,
                wire2.length);
        int first = MideaProtocol.frame8370Total(both, 0,
                both.length);
        check("8370 stream split", first == wire.length
                && Arrays.equals(MideaProtocol
                        .decode8370Encrypted(
                                Arrays.copyOfRange(both, first,
                                        both.length), tcpKey),
                        packet));

        System.out.println(fails == 0 ? "ALL PASS"
                : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
