import com.tookus.irremote.DongleProtocol;
import com.tookus.irremote.StreamingProtocol;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;

/** Unit tests: USB dongle framing, audio IR PCM, streaming builders. */
public class TestDongleStreaming {
    static int pass = 0, fail = 0;
    static void check(String name, boolean ok) {
        if (ok) pass++; else { fail++; System.out.println("FAIL: " + name); }
    }
    public static void main(String[] args) throws Exception {
        // --- dongle recognition ---
        check("tiqiaa vid1", DongleProtocol.familyOf(0x10C4, 0x8468) == DongleProtocol.FAMILY_TIQIAA);
        check("tiqiaa vid2", DongleProtocol.familyOf(0x045E, 0x8468) == DongleProtocol.FAMILY_TIQIAA);
        check("elk", DongleProtocol.familyOf(0x045C, 0x0134) == DongleProtocol.FAMILY_ELKSMART);
        check("unknown", DongleProtocol.familyOf(0x1234, 0x5678) == DongleProtocol.FAMILY_NONE);
        check("wrong pid", DongleProtocol.familyOf(0x10C4, 0x1234) == DongleProtocol.FAMILY_NONE);

        // --- IR output selection (v7.27 Honor 400 Pro tester bug) ---
        // Auto prefers built-in, never USB while built-in present
        check("auto builtin+usb", DongleProtocol.resolveIrOutput(
                "auto", true, true, true).equals("builtin"));
        check("auto builtin only", DongleProtocol.resolveIrOutput(
                "auto", true, false, true).equals("builtin"));
        check("auto dongle only", DongleProtocol.resolveIrOutput(
                "auto", false, true, false).equals("usb"));
        check("auto manager false-negative tries builtin",
                DongleProtocol.resolveIrOutput(
                "auto", false, true, true).equals("builtin"));
        check("auto none", DongleProtocol.resolveIrOutput(
                "auto", false, false, false).equals("none"));
        // stored usb + built-in + no dongle = the tester error; migrate
        check("usb stale migrates", DongleProtocol.irOutputNeedsMigration(
                "usb", true, false));
        check("usb stale resolves builtin", DongleProtocol.resolveIrOutput(
                "usb", true, false, true).equals("builtin"));
        check("usb explicit with dongle kept",
                !DongleProtocol.irOutputNeedsMigration("usb", true, true)
                && DongleProtocol.resolveIrOutput(
                        "usb", true, true, true).equals("usb"));
        check("usb dongle phone kept",
                !DongleProtocol.irOutputNeedsMigration("usb", false, false));
        // invalid/blank/case values normalize + migrate to auto
        check("normalize null", DongleProtocol.normalizeIrOutput(null)
                .equals("auto"));
        check("normalize blank", DongleProtocol.normalizeIrOutput("  ")
                .equals("auto"));
        check("normalize case", DongleProtocol.normalizeIrOutput(" USB ")
                .equals("usb"));
        check("invalid migrates", DongleProtocol.irOutputNeedsMigration(
                "dongle", true, false));
        check("auto no migrate", !DongleProtocol.irOutputNeedsMigration(
                "auto", true, false));
        check("builtin explicit", DongleProtocol.resolveIrOutput(
                "builtin", true, true, true).equals("builtin"));
        check("audio explicit", DongleProtocol.resolveIrOutput(
                "audio2", true, true, true).equals("audio2"));

        // --- Tiqiaa framing: NEC-like pattern ---
        int[] nec = new int[67];
        nec[0] = 9000; nec[1] = 4500;
        for (int i = 2; i < 66; i++) nec[i] = (i % 2 == 0) ? 560 : 560;
        nec[66] = 560;
        List<byte[]> frames = DongleProtocol.tiqiaaFrames(nec);
        check("tiqiaa frames nonempty", !frames.isEmpty());
        byte[] f0 = frames.get(0);
        check("tiqiaa header", f0[0] == 0x02 && f0[1] == f0.length - 2);
        check("tiqiaa ST", f0[5] == 0x53 && f0[6] == 0x54);
        check("tiqiaa D", f0[8] == 0x44 && f0[9] == 0x00);
        // 9000us mark = 562 units -> chunks 127,127,127,127,54 with high bit
        check("tiqiaa mark chunks", (f0[10] & 0xFF) == 0xFF && (f0[14] & 0xFF) == (54 | 0x80));
        byte[] last = frames.get(frames.size() - 1);
        check("tiqiaa EN tail", last[last.length - 2] == 0x45 && last[last.length - 1] == 0x4E);
        check("tiqiaa frame count fields", f0[3] == frames.size() && f0[4] == 1);
        byte[] hs = DongleProtocol.tiqiaaHandshake();
        check("tiqiaa handshake", hs.length == 11 && hs[5] == 0x53 && hs[10] == 0x4E);

        // --- ElkSmart ---
        check("elk identify", Arrays.equals(DongleProtocol.elkIdentify(),
                new byte[]{(byte) 0xFC, (byte) 0xFC, (byte) 0xFC, (byte) 0xFC}));
        check("elk subtype d552", DongleProtocol.elkSubtype(
                new byte[]{(byte) 0xFC, (byte) 0xFC, (byte) 0xFC, (byte) 0xFC, 0x70, 0x01}, 6)
                == DongleProtocol.ELK_D552);
        check("elk subtype d226", DongleProtocol.elkSubtype(
                new byte[]{(byte) 0xFC, (byte) 0xFC, (byte) 0xFC, (byte) 0xFC, 0x02, (byte) 0xAA}, 6)
                == DongleProtocol.ELK_D226);
        List<byte[]> elk = DongleProtocol.elkFrames(DongleProtocol.ELK_D552, 38000, nec);
        check("elk header", elk.get(0)[0] == (byte) 0xFF && elk.get(0)[3] == (byte) 0xFF);
        List<byte[]> elk226 = DongleProtocol.elkFrames(DongleProtocol.ELK_D226, 38000, nec);
        check("elk d226 frames", !elk226.isEmpty() && elk226.get(0)[0] == (byte) 0xFF);
        check("elk frame sizes", elk.stream().allMatch(f -> f.length <= 63));

        // --- audio PCM ---
        short[] pcm = DongleProtocol.audioPcm(38000, new int[]{9000, 4500, 560, 560}, true);
        check("audio length", pcm.length > 2 * (14620 * 48 / 1000));
        boolean anti = true, silentSpace = true;
        for (int i = 0; i < 400; i++) if (pcm[i * 2] != -pcm[i * 2 + 1]) anti = false;
        int spaceStart = 9000 * 48 / 1000;
        for (int i = spaceStart + 5; i < spaceStart + 100; i++)
            if (pcm[i * 2] != 0) silentSpace = false;
        check("audio anti-phase", anti);
        check("audio space silent", silentSpace);
        short[] mono = DongleProtocol.audioPcm(38000, new int[]{9000, 4500}, false);
        boolean inPhase = true;
        for (int i = 0; i < 400; i++) if (mono[i * 2] != mono[i * 2 + 1]) inPhase = false;
        check("audio mono in-phase", inPhase);

        // --- streaming catalog ---
        check("services", StreamingProtocol.SERVICES.length == 10);
        check("netflix roku", StreamingProtocol.service("netflix").rokuId == 12);
        check("disney pkg", StreamingProtocol.service("disney").androidPackage
                .equals("com.disney.disneyplus"));
        check("search url enc", StreamingProtocol.searchUrl(
                StreamingProtocol.service("youtube"), "breaking bad")
                .equals("https://www.youtube.com/results?search_query=breaking%20bad"));
        check("roku launch", StreamingProtocol.rokuLaunchUrl("192.168.1.5", 12)
                .equals("http://192.168.1.5:8060/launch/12"));
        check("roku search", StreamingProtocol.rokuSearchUrl("192.168.1.5", "the office")
                .contains("keyword=the%20office&launch=true"));
        List<String[]> apps = StreamingProtocol.parseRokuApps(
                "<apps><app id=\"12\" type=\"appl\">Netflix</app>"
                + "<app id=\"999\" type=\"appl\">Discovery+</app></apps>");
        check("roku apps parse", apps.size() == 2 && apps.get(1)[0].equals("999"));
        check("roku match installed", StreamingProtocol.rokuAppId(
                StreamingProtocol.service("discovery"), apps) == 999);
        check("roku fallback id", StreamingProtocol.rokuAppId(
                StreamingProtocol.service("hulu"), apps) == 2285);
        check("samsung launch", StreamingProtocol.samsungLaunchUrl("10.0.0.2", "11101200001")
                .equals("http://10.0.0.2:8001/api/v2/applications/11101200001"));
        check("samsung token", "abc123".equals(StreamingProtocol.parseSamsungToken(
                "{\"event\":\"ms.channel.connect\",\"data\":{\"token\":\"abc123\"}}")));
        check("samsung key json", StreamingProtocol.samsungKeyJson("KEY_SEARCH")
                .contains("SendRemoteKey"));
        check("lg register", StreamingProtocol.lgRegisterJson("k1")
                .contains("\"client-key\":\"k1\"")
                && StreamingProtocol.lgRegisterJson(null).contains("LAUNCH"));
        check("lg launch", StreamingProtocol.lgLaunchJson("r", "netflix")
                .contains("ssap://system.launcher/launch"));
        check("lg client key", "xyz".equals(StreamingProtocol.parseLgClientKey(
                "{\"type\":\"registered\",\"payload\":{\"client-key\":\"xyz\"}}")));
        check("adb auth sign first", StreamingProtocol.adbAuthAction(false,false,false)==2);
        check("adb auth pubkey on 2nd token", StreamingProtocol.adbAuthAction(true,false,false)==3);
        check("adb auth pubkey first retry", StreamingProtocol.adbAuthAction(false,false,true)==3);
        check("adb auth sign after pubkey", StreamingProtocol.adbAuthAction(false,true,true)==2);
        check("adb auth sign after pubkey normal", StreamingProtocol.adbAuthAction(false,true,false)==2);
        check("adb launch", StreamingProtocol.adbLaunchCommand(StreamingProtocol.service("netflix"))
                .contains("com.netflix.ninja"));
        check("adb search", StreamingProtocol.adbSearchCommand(
                StreamingProtocol.service("disney"), "moana").contains("disneyplus.com/search"));

        // --- ADB wire ---
        byte[] pkt = StreamingProtocol.adbPacket(StreamingProtocol.ADB_CNXN, 0x01000000, 262144,
                "host::x\0".getBytes("UTF-8"));
        check("adb packet len", pkt.length == 24 + 8);
        check("adb magic", StreamingProtocol.readLe(pkt, 20)
                == (StreamingProtocol.ADB_CNXN ^ 0xFFFFFFFF));
        check("adb crc", StreamingProtocol.readLe(pkt, 16)
                == 104+111+115+116+58+58+120);
        // pubkey payload: generate a real key and verify structure decodes
        java.security.KeyPairGenerator gen = java.security.KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        java.security.interfaces.RSAPublicKey rsa =
                (java.security.interfaces.RSAPublicKey) gen.generateKeyPair().getPublic();
        byte[] pub = StreamingProtocol.adbPublicKeyPayload(
                rsa.getModulus(), rsa.getPublicExponent(), "cc@phone");
        String pubStr = new String(pub, "UTF-8");
        byte[] raw = java.util.Base64.getDecoder().decode(pubStr.split(" ")[0]);
        check("adb pubkey size", raw.length == 4 + 4 + 256 + 256 + 4);
        check("adb pubkey words", StreamingProtocol.readLe(raw, 0) == 64);
        check("adb pubkey exponent", StreamingProtocol.readLe(raw, raw.length - 4) == 65537);
        // modulus round-trip (little endian)
        byte[] modLe = Arrays.copyOfRange(raw, 8, 8 + 256);
        byte[] modBe = new byte[256];
        for (int i = 0; i < 256; i++) modBe[i] = modLe[255 - i];
        check("adb pubkey modulus", new BigInteger(1, modBe).equals(rsa.getModulus()));

        // --- WebSocket framing ---
        byte[] frame = StreamingProtocol.wsTextFrame("hello");
        check("ws frame header", frame[0] == (byte) 0x81 && (frame[1] & 0x80) != 0
                && (frame[1] & 0x7F) == 5);
        // server-style unmasked frame decode
        byte[] server = new byte[]{(byte) 0x81, 0x05, 'h', 'e', 'l', 'l', 'o'};
        String[] dec = StreamingProtocol.wsDecodeFrame(server, server.length);
        check("ws decode", dec != null && dec[0].equals("hello")
                && Integer.parseInt(dec[1]) == 7);
        check("ws decode incomplete", StreamingProtocol.wsDecodeFrame(server, 4) == null);
        String hsReq = StreamingProtocol.wsHandshakeRequest("10.0.0.2", 8002, "/api");
        check("ws handshake", hsReq.contains("Upgrade: websocket")
                && hsReq.contains("Sec-WebSocket-Key:"));


        // --- ADB identity persistence (v4.7 regression) ---
        // Simulate store -> app restart -> load: encoded keypair must reload
        // byte-identical and produce the identical pubkey payload, or Fire TV
        // re-prompts "Allow USB debugging?" on every launch.
        {
            java.security.KeyPair kp = gen.generateKeyPair();
            java.security.KeyFactory kf2 = java.security.KeyFactory.getInstance("RSA");
            String privB64 = java.util.Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded());
            String pubB64 = java.util.Base64.getEncoder().encodeToString(kp.getPublic().getEncoded());
            for (int restart = 0; restart < 3; restart++) {
                java.security.KeyPair reloaded = new java.security.KeyPair(
                        kf2.generatePublic(new java.security.spec.X509EncodedKeySpec(
                                java.util.Base64.getDecoder().decode(pubB64))),
                        kf2.generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(
                                java.util.Base64.getDecoder().decode(privB64))));
                java.security.interfaces.RSAPublicKey r2 =
                        (java.security.interfaces.RSAPublicKey) reloaded.getPublic();
                byte[] payload2 = StreamingProtocol.adbPublicKeyPayload(
                        r2.getModulus(), r2.getPublicExponent(), "couchcommander@phone");
                byte[] payload1 = StreamingProtocol.adbPublicKeyPayload(
                        ((java.security.interfaces.RSAPublicKey) kp.getPublic()).getModulus(), ((java.security.interfaces.RSAPublicKey) kp.getPublic()).getPublicExponent(), "couchcommander@phone");
                check("adb identity stable restart " + restart, Arrays.equals(payload1, payload2));
                // Fingerprint (Settings diagnostic) must be restart-stable.
                java.security.interfaces.RSAPublicKey r1 =
                        (java.security.interfaces.RSAPublicKey) kp.getPublic();
                check("adb fingerprint stable restart " + restart,
                        StreamingProtocol.adbKeyFingerprint(r1.getModulus(),
                                r1.getPublicExponent(), "couchcommander@phone")
                        .equals(StreamingProtocol.adbKeyFingerprint(r2.getModulus(),
                                r2.getPublicExponent(), "couchcommander@phone")));
                // Signature from reloaded private key, built the AOSP way
                // (token IS the SHA-1 digest), verifies against original public.
                byte[] tok = new byte[20]; new java.security.SecureRandom().nextBytes(tok);
                java.security.interfaces.RSAPrivateKey rp =
                        (java.security.interfaces.RSAPrivateKey) reloaded.getPrivate();
                byte[] sgn = StreamingProtocol.adbSignToken(
                        rp.getPrivateExponent(), rp.getModulus(), tok);
                // MD5 fingerprint = TV prompt value: MD5 of decoded binary
                // struct, colon format, stable, != MD5 of base64 payload.
                String md5fp = StreamingProtocol.adbMd5Fingerprint(
                        r1.getModulus(), r1.getPublicExponent());
                byte[] md5want = java.security.MessageDigest.getInstance("MD5")
                        .digest(StreamingProtocol.adbPublicKeyBinary(
                                r1.getModulus(), r1.getPublicExponent()));
                StringBuilder md5sb = new StringBuilder();
                for (int i = 0; i < md5want.length; i++) {
                    if (i > 0) md5sb.append(':');
                    md5sb.append(String.format("%02X", md5want[i] & 0xFF));
                }
                check("adb MD5 fingerprint value restart " + restart,
                        md5fp.equals(md5sb.toString()));
                check("adb MD5 fingerprint format restart " + restart,
                        md5fp.matches("([0-9A-F]{2}:){15}[0-9A-F]{2}"));
                check("adb MD5 fingerprint stable restart " + restart,
                        md5fp.equals(StreamingProtocol.adbMd5Fingerprint(
                                r2.getModulus(), r2.getPublicExponent())));
                check("adb signature verifies restart " + restart,
                        StreamingProtocol.adbVerifyToken(r1.getPublicExponent(),
                                r1.getModulus(), tok, sgn));
            }
        }
        // --- ADB AUTH signature format (v4.8 regression) ---
        // adbd: RSA_verify(NID_sha1, token, 20, sig, ...) -- token treated as
        // the digest. SHA1withRSA hashes again and must NOT verify; that was
        // the repeat "Allow USB debugging?" prompt on Fire TV.
        {
            java.security.KeyPair kp = gen.generateKeyPair();
            java.security.interfaces.RSAPrivateKey rp =
                    (java.security.interfaces.RSAPrivateKey) kp.getPrivate();
            java.security.interfaces.RSAPublicKey ru =
                    (java.security.interfaces.RSAPublicKey) kp.getPublic();
            byte[] tok = new byte[20];
            for (int i = 0; i < 20; i++) tok[i] = (byte) i;
            // Encoded message structure: 00 01 FF..FF 00 DigestInfo token
            byte[] em = StreamingProtocol.adbAuthEncodedMessage(tok, 256);
            check("adb EM header", em[0] == 0 && em[1] == 1 && em[2] == (byte) 0xFF);
            int sep = 256 - 15 - 20 - 1;
            check("adb EM separator", em[sep] == 0 && em[sep - 1] == (byte) 0xFF);
            // Exact DigestInfo prefix, asserted independently of the code
            // under test. Last byte MUST be 0x14 (20 = SHA-1 digest size);
            // v4.8 shipped 0x10 and adbd rejected every signature while
            // self-consistent tests passed.
            byte[] wantPrefix = {0x30,0x21,0x30,0x09,0x06,0x05,0x2B,0x0E,
                    0x03,0x02,0x1A,0x05,0x00,0x04,0x14};
            check("adb EM digestinfo exact prefix", Arrays.equals(
                    Arrays.copyOfRange(em, sep + 1, sep + 16), wantPrefix));
            check("adb EM token verbatim", Arrays.equals(
                    Arrays.copyOfRange(em, 256 - 20, 256), tok));
            byte[] sig = StreamingProtocol.adbSignToken(
                    rp.getPrivateExponent(), rp.getModulus(), tok);
            check("adb sig length", sig.length == 256);
            check("adb sig verifies adbd-style", StreamingProtocol.adbVerifyToken(
                    ru.getPublicExponent(), ru.getModulus(), tok, sig));
            // Independent check: raw public-key decrypt recovers the EM.
            javax.crypto.Cipher rawCipher = javax.crypto.Cipher.getInstance("RSA/ECB/NoPadding");
            rawCipher.init(javax.crypto.Cipher.DECRYPT_MODE, kp.getPublic());
            check("adb sig raw decrypt = EM", Arrays.equals(rawCipher.doFinal(sig), em));
            // The old buggy construction must fail adbd-style verification.
            java.security.Signature sg = java.security.Signature.getInstance("SHA1withRSA");
            sg.initSign(kp.getPrivate()); sg.update(tok);
            check("old SHA1withRSA sig rejected adbd-style",
                    !StreamingProtocol.adbVerifyToken(ru.getPublicExponent(),
                            ru.getModulus(), tok, sg.sign()));
            // Wrong token must fail too.
            byte[] tok2 = tok.clone(); tok2[0] ^= 1;
            check("adb sig wrong token rejected", !StreamingProtocol.adbVerifyToken(
                    ru.getPublicExponent(), ru.getModulus(), tok2, sig));
            // Pubkey Montgomery fields: n0inv * modulus == -1 (mod 2^32),
            // rr == 2^(2*2048) mod modulus (little-endian in payload).
            byte[] payload = StreamingProtocol.adbPublicKeyPayload(
                    ru.getModulus(), ru.getPublicExponent(), "couchcommander@phone");
            String payloadStr = new String(payload, "UTF-8");
            check("adb pubkey payload terminator", payloadStr.endsWith(" couchcommander@phone\0"));
            byte[] rawKey = java.util.Base64.getDecoder().decode(payloadStr.split(" ")[0]);
            BigInteger two32 = BigInteger.ONE.shiftLeft(32);
            BigInteger n0inv = BigInteger.valueOf(
                    StreamingProtocol.readLe(rawKey, 4) & 0xFFFFFFFFL);
            check("adb pubkey n0inv", n0inv.multiply(ru.getModulus()).mod(two32)
                    .equals(two32.subtract(BigInteger.ONE)));
            byte[] rrLe = Arrays.copyOfRange(rawKey, 8 + 256, 8 + 512);
            byte[] rrBe = new byte[256];
            for (int i = 0; i < 256; i++) rrBe[i] = rrLe[255 - i];
            check("adb pubkey rr", new BigInteger(1, rrBe).equals(
                    BigInteger.ONE.shiftLeft(4096).mod(ru.getModulus())));
        }
        // --- ADB pubkey format/name (v7.36: key sent, no prompt) ---
        // Simulate adbd + framework exactly: adbd requires NUL-terminated
        // key string; AdbDebuggingManager splits on whitespace and
        // base64-decodes field 0 for the MD5 fingerprint. A name with
        // whitespace/newline would corrupt that parse -> no prompt.
        {
            java.security.KeyPair kp = gen.generateKeyPair();
            java.security.interfaces.RSAPublicKey ru =
                    (java.security.interfaces.RSAPublicKey) kp.getPublic();
            byte[] payload = StreamingProtocol.adbPublicKeyPayload(
                    ru.getModulus(), ru.getPublicExponent(),
                    StreamingProtocol.ADB_KEY_NAME);
            String s = new String(payload, "US-ASCII");
            check("adb key name constant",
                    "couchcommander@phone".equals(StreamingProtocol.ADB_KEY_NAME));
            check("adb pubkey payload 722 bytes", payload.length == 722);
            check("adb pubkey payload shape",
                    s.length()==722 && s.charAt(700)==' ' && s.endsWith(" couchcommander@phone"+ (char)0));
            check("adb pubkey no newline", s.indexOf('\n') < 0 && s.indexOf('\r') < 0);
            String[] fields = s.split("\\s+");
            check("adb framework split fields", fields.length == 2
                    && fields[0].length() == 700
                    && "couchcommander@phone".equals(fields[1].replace("\0", "")));
            byte[] rawFw = java.util.Base64.getDecoder().decode(fields[0]);
            check("adb framework decode 524", rawFw.length == 524);
            check("adb framework MD5 = prompt MD5",
                    StreamingProtocol.adbMd5Fingerprint(ru.getModulus(),
                            ru.getPublicExponent()).length() == 47);
            // Name sanitization: whitespace/control/missing @ can never
            // break the single-token user@host shape.
            check("adb key name spaces", "my_phone@tv".equals(
                    StreamingProtocol.adbKeyName("my phone@tv")));
            check("adb key name newline", StreamingProtocol
                    .adbKeyName("a\nb@c").indexOf('\n') < 0);
            check("adb key name empty", StreamingProtocol.ADB_KEY_NAME
                    .equals(StreamingProtocol.adbKeyName("")));
            check("adb key name null", StreamingProtocol.ADB_KEY_NAME
                    .equals(StreamingProtocol.adbKeyName(null)));
            check("adb key name no at", "bob@phone".equals(
                    StreamingProtocol.adbKeyName("bob")));
            byte[] dirty = StreamingProtocol.adbPublicKeyPayload(
                    ru.getModulus(), ru.getPublicExponent(), "evil name\n@x");
            String ds = new String(dirty, "US-ASCII");
            check("adb dirty name payload safe",
                    ds.split("\\s+").length == 2 && ds.indexOf('\n') < 0);
            // No-prompt diagnosis: debugging is ON, prompt not shown.
            String timeout = StreamingProtocol.adbPromptNotAnswered(true, "AA:BB");
            check("adb no-prompt timeout diagnosis",
                    timeout.contains("never answered")
                    && timeout.contains("Pair Android TV with TV code")
                    && timeout.contains("Revoke USB debugging"));
            String closed = StreamingProtocol.adbPromptNotAnswered(false, "AA:BB");
            check("adb no-prompt closed diagnosis",
                    closed.contains("closed the connection"));
        }
        // --- TV discovery helpers (v4.8: Fire TV ignores SSDP) ---
        {
            byte[] q = StreamingProtocol.mdnsQuery("_amzn-wplay._tcp.local");
            check("mdns qdcount", q[4] == 0 && q[5] == 1);
            check("mdns first label", q[12] == 11
                    && new String(q, 13, 11, "UTF-8").equals("_amzn-wplay"));
            check("mdns qtype ptr", q[q.length - 4] == 0 && q[q.length - 3] == 12
                    && q[q.length - 2] == 0 && q[q.length - 1] == 1);
            check("mdns root label", q[q.length - 5] == 0);
            check("mdns firetv guess", "firetv".equals(
                    StreamingProtocol.tvPlatformForMdns("x_amzn-wplay._tcp.local")[1]));
            check("mdns androidtv guess", "androidtv".equals(
                    StreamingProtocol.tvPlatformForMdns("_androidtvremote2._tcp")[1]));
            check("mdns cast guess", "androidtv".equals(
                    StreamingProtocol.tvPlatformForMdns("_googlecast._tcp")[1]));
            check("mdns unknown null", StreamingProtocol.tvPlatformForMdns("hello") == null);
            java.util.List<String> hosts = StreamingProtocol.subnetHosts("192.168.1.50");
            check("subnet hosts count", hosts.size() == 253);
            check("subnet excludes self/network/broadcast",
                    !hosts.contains("192.168.1.50") && !hosts.contains("192.168.1.0")
                    && !hosts.contains("192.168.1.255") && hosts.contains("192.168.1.1"));
            // mDNS parse: Cast PTR+TXT fn=/md= -> real name + model
            {
                java.io.ByteArrayOutputStream mpkt = new java.io.ByteArrayOutputStream();
                java.util.function.Consumer<String> name = n -> {
                    for (String lab : n.split("\\.")) {
                        byte[] b = lab.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                        mpkt.write(b.length); mpkt.write(b, 0, b.length);
                    }
                    mpkt.write(0);
                };
                java.util.function.IntConsumer u16 = v -> {
                    mpkt.write((v >>> 8) & 0xFF); mpkt.write(v & 0xFF);
                };
                u16.accept(0); u16.accept(0x8400); u16.accept(0);
                u16.accept(2); u16.accept(0); u16.accept(0);
                // PTR _googlecast._tcp.local -> Bedroom TV-abc12345._googlecast...
                name.accept("_googlecast._tcp.local");
                u16.accept(12); u16.accept(1); u16.accept(0); u16.accept(120);
                java.io.ByteArrayOutputStream rd = new java.io.ByteArrayOutputStream();
                for (String lab : "Bedroom TV-abc12345._googlecast._tcp.local".split("\\.")) {
                    byte[] b = lab.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    rd.write(b.length); rd.write(b, 0, b.length);
                }
                rd.write(0);
                u16.accept(rd.size()); mpkt.write(rd.toByteArray(), 0, rd.size());
                // TXT on the instance with fn/md
                name.accept("Bedroom TV-abc12345._googlecast._tcp.local");
                u16.accept(16); u16.accept(1); u16.accept(0); u16.accept(120);
                java.io.ByteArrayOutputStream txt = new java.io.ByteArrayOutputStream();
                for (String kv : new String[]{"fn=Bedroom TV",
                        "md=Chromecast with Google TV", "id=abc"}) {
                    byte[] b = kv.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    txt.write(b.length); txt.write(b, 0, b.length);
                }
                u16.accept(txt.size()); mpkt.write(txt.toByteArray(), 0, txt.size());
                byte[] data = mpkt.toByteArray();
                String[] hit = StreamingProtocol.parseMdnsTv(data, data.length);
                check("mdns cast name+model", hit != null
                        && hit[0].equals("Bedroom TV (Chromecast with Google TV)")
                        && hit[1].equals("androidtv") && hit[2].equals("Bedroom TV"));
                check("mdns label brand fallback",
                        StreamingProtocol.tvDisplayLabel("", "Sony BRAVIA XR", "Android TV")
                                .equals("Sony BRAVIA XR"));
                check("mdns label generic fallback",
                        StreamingProtocol.tvDisplayLabel("Android TV", "", "Android TV")
                                .equals("Android TV"));
                check("mdns clean instance",
                        StreamingProtocol.cleanInstanceName("Living_Room-0123abcd")
                                .equals("Living Room"));
            }
            check("subnet bad ip empty", StreamingProtocol.subnetHosts("nope").isEmpty()
                    && StreamingProtocol.subnetHosts("999.1.1.1").isEmpty());
        }
        System.out.println("TestDongleStreaming: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
