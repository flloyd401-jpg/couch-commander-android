import com.tookus.irremote.AtvRemoteProtocol;
import java.io.ByteArrayInputStream;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.List;
import java.util.Map;

/** Unit tests: Android TV Remote v2 pairing/remote protobuf + secret + cert. */
public class TestAtvRemote {
    static int pass = 0, fail = 0;
    static void check(String name, boolean ok) {
        if (ok) pass++; else { fail++; System.out.println("FAIL: " + name); }
    }
    static Map<Integer, List<Object[]>> undelimit(byte[] framed) {
        int pos = 0; long len = 0; int shift = 0;
        while (true) {
            int b = framed[pos++] & 0xFF;
            len |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) break;
            shift += 7;
        }
        check("framing length", len == framed.length - pos);
        byte[] body = new byte[(int) len];
        System.arraycopy(framed, pos, body, 0, (int) len);
        return AtvRemoteProtocol.decode(body);
    }
    public static void main(String[] args) throws Exception {
        // pairing request envelope
        Map<Integer, List<Object[]>> m = undelimit(
                AtvRemoteProtocol.pairingRequest("com.tookus.irremote", "Couch Commander"));
        check("pair version", AtvRemoteProtocol.varint(m, 1, 0) == 2);
        check("pair status", AtvRemoteProtocol.pairingStatus(m) == 200);
        check("pair request field", AtvRemoteProtocol.has(m, 10));
        check("pair service", "com.tookus.irremote".equals(
                AtvRemoteProtocol.string(AtvRemoteProtocol.message(m, 10), 1)));
        check("pair client", "Couch Commander".equals(
                AtvRemoteProtocol.string(AtvRemoteProtocol.message(m, 10), 2)));
        // option / configuration
        m = undelimit(AtvRemoteProtocol.pairingOption());
        check("option field", AtvRemoteProtocol.has(m, 20));
        check("option role", AtvRemoteProtocol.varint(
                AtvRemoteProtocol.message(m, 20), 3, 0) == 1);
        m = undelimit(AtvRemoteProtocol.pairingConfiguration());
        check("config field", AtvRemoteProtocol.has(m, 30));
        check("config role", AtvRemoteProtocol.varint(
                AtvRemoteProtocol.message(m, 30), 2, 0) == 1);
        // secret message round-trip
        byte[] secret = new byte[32];
        for (int i = 0; i < 32; i++) secret[i] = (byte) i;
        m = undelimit(AtvRemoteProtocol.pairingSecret(secret));
        check("secret field", AtvRemoteProtocol.has(m, 40));
        check("secret bytes", java.util.Arrays.equals(secret,
                AtvRemoteProtocol.bytes(AtvRemoteProtocol.message(m, 40), 1)));
        // code format / normalize
        check("code normalize", "A1B2C3".equals(
                AtvRemoteProtocol.normalizeCode(" a1-b2 c3 ")));
        check("code valid", AtvRemoteProtocol.validCodeFormat("A1B2C3"));
        check("code invalid", !AtvRemoteProtocol.validCodeFormat("A1B2CG"));
        check("code short", !AtvRemoteProtocol.validCodeFormat("A1B2"));
        // secret derivation: construct a code whose check byte matches
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair client = gen.generateKeyPair(), server = gen.generateKeyPair();
        RSAPublicKey cp = (RSAPublicKey) client.getPublic();
        RSAPublicKey sp = (RSAPublicKey) server.getPublic();
        // brute the 2 nonce bytes until a code validates, then verify
        String goodCode = null; byte[] goodSecret = null;
        for (int nonce = 0; nonce < 65536 && goodCode == null; nonce++) {
            // try all check bytes for this nonce via a dummy first byte:
            // computeSecret only returns non-null on check-byte match, so
            // scan check byte too (256x) -- instead compute digest path
            // by trying check=digest unknown; use nonce scan with each
            // possible check byte short-circuited by first success.
            for (int chk = 0; chk < 256; chk++) {
                String code = String.format("%02X%04X", chk, nonce);
                byte[] s = AtvRemoteProtocol.computeSecret(cp, sp, code);
                if (s != null) { goodCode = code; goodSecret = s; break; }
            }
        }
        check("secret found", goodCode != null && goodSecret.length == 32);
        check("secret deterministic", java.util.Arrays.equals(goodSecret,
                AtvRemoteProtocol.computeSecret(cp, sp, goodCode.toLowerCase())));
        String badCode = String.format("%02X%s",
                (Integer.parseInt(goodCode.substring(0, 2), 16) + 1) & 0xFF,
                goodCode.substring(2));
        check("secret bad check byte", AtvRemoteProtocol.computeSecret(cp, sp, badCode) == null);
        check("secret swapped keys differ",
                AtvRemoteProtocol.computeSecret(sp, cp, goodCode) == null
                || !java.util.Arrays.equals(goodSecret,
                        AtvRemoteProtocol.computeSecret(sp, cp, goodCode)));
        // remote messages
        m = undelimit(AtvRemoteProtocol.remoteKeyInject(24));
        check("key field", AtvRemoteProtocol.has(m, 10));
        check("key code", AtvRemoteProtocol.varint(
                AtvRemoteProtocol.message(m, 10), 1, 0) == 24);
        check("key direction short", AtvRemoteProtocol.varint(
                AtvRemoteProtocol.message(m, 10), 2, 0) == 3);
        m = undelimit(AtvRemoteProtocol.remoteConfigure("m", "v", "p", "7.24"));
        check("configure field", AtvRemoteProtocol.has(m, 1));
        check("configure code", AtvRemoteProtocol.varint(
                AtvRemoteProtocol.message(m, 1), 1, 0) == 622);
        m = undelimit(AtvRemoteProtocol.remotePingResponse(12345));
        check("ping resp", AtvRemoteProtocol.varint(
                AtvRemoteProtocol.message(m, 9), 1, 0) == 12345);
        m = undelimit(AtvRemoteProtocol.remoteAppLink("https://example.com"));
        check("app link", "https://example.com".equals(
                AtvRemoteProtocol.string(AtvRemoteProtocol.message(m, 90), 1)));
        check("text key a", AtvRemoteProtocol.textKeyCode('a') == 29);
        check("text key space", AtvRemoteProtocol.textKeyCode(' ') == 62);
        check("text key none", AtvRemoteProtocol.textKeyCode('~') == -1);
        // identity cert parses + verifies + carries RSA key
        byte[][] id = AtvRemoteProtocol.generateIdentity();
        X509Certificate cert = (X509Certificate) CertificateFactory
                .getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(id[1]));
        check("cert subject", cert.getSubjectX500Principal().getName()
                .contains("Couch Commander"));
        check("cert rsa 2048", ((RSAPublicKey) cert.getPublicKey())
                .getModulus().bitLength() >= 2047);
        boolean verified = true;
        try { cert.verify(cert.getPublicKey()); } catch (Exception e) { verified = false; }
        check("cert self-signed verifies", verified);
        cert.checkValidity();
        check("cert validity ok", true);
        check("priv pkcs8", id[0].length > 1000);
        System.out.println("TestAtvRemote: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
