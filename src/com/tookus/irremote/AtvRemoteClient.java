package com.tookus.irremote;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509KeyManager;
import javax.net.ssl.X509TrustManager;

/**
 * Android TV Remote v2 client: code pairing (6467) + persistent control
 * session (6466) with ping/configure handling. Identity is the stable
 * self-signed cert minted by AtvRemoteProtocol; the TV trusts it after
 * pairing. Shared by MainActivity and CcEngine (widgets).
 */
final class AtvRemoteClient {
    private AtvRemoteClient() {}

    interface Log { void line(String s); }
    static volatile Log log;
    static void log(String s) { Log l = log; if (l != null) l.line(s); }

    static X509Certificate parseCert(byte[] der) throws Exception {
        return (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(der));
    }
    static PrivateKey parseKey(byte[] pkcs8) throws Exception {
        return KeyFactory.getInstance("RSA")
                .generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
    }

    /** TLS socket presenting our client cert; captures the TV's cert. */
    static SSLSocket tlsConnect(String ip, int port, byte[] priv, byte[] certDer,
                                X509Certificate[] serverCertOut,
                                int timeoutMs) throws Exception {
        final X509Certificate cert = parseCert(certDer);
        final PrivateKey key = parseKey(priv);
        X509KeyManager km = new X509KeyManager() {
            public String[] getClientAliases(String t, java.security.Principal[] i) {
                return new String[]{"couchcommander"};
            }
            public String chooseClientAlias(String[] t, java.security.Principal[] i,
                                            Socket s) { return "couchcommander"; }
            public String[] getServerAliases(String t, java.security.Principal[] i) {
                return null;
            }
            public String chooseServerAlias(String t, java.security.Principal[] i,
                                            Socket s) { return null; }
            public X509Certificate[] getCertificateChain(String a) {
                return new X509Certificate[]{cert};
            }
            public PrivateKey getPrivateKey(String a) { return key; }
        };
        X509TrustManager tm = new X509TrustManager() {
            public void checkClientTrusted(X509Certificate[] c, String a) {}
            public void checkServerTrusted(X509Certificate[] c, String a) {
                if (serverCertOut != null && c.length > 0) serverCertOut[0] = c[0];
            }
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        };
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(new KeyManager[]{km}, new TrustManager[]{tm}, new SecureRandom());
        SSLSocket sock = (SSLSocket) Compat.tls12Factory(ctx.getSocketFactory())
                .createSocket();
        sock.connect(new InetSocketAddress(ip, port), timeoutMs);
        sock.setSoTimeout(timeoutMs);
        sock.startHandshake();
        return sock;
    }

    /** Read one varint-delimited protobuf body. Null on clean EOF. */
    static byte[] readDelimited(InputStream in) throws Exception {
        long len = 0; int shift = 0; boolean any = false;
        while (shift < 35) {
            int b = in.read();
            if (b < 0) return null;
            any = true;
            len |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) break;
            shift += 7;
        }
        if (!any || len < 0 || len > 1024 * 1024)
            throw new Exception("bad message length " + len);
        byte[] body = new byte[(int) len];
        int off = 0;
        while (off < body.length) {
            int n = in.read(body, off, body.length - off);
            if (n < 0) throw new Exception("TV closed the connection");
            off += n;
        }
        return body;
    }
    static void writeAll(OutputStream out, byte[] data) throws Exception {
        synchronized (out) { out.write(data); out.flush(); }
    }

    // ---------- pairing (6467) ----------
    /** One in-flight pairing: handshake done, TV showing the code. */
    static final class Pairing {
        final String ip;
        final SSLSocket sock;
        final OutputStream out;
        final InputStream in;
        final RSAPublicKey clientPub, serverPub;
        final String serverName;
        Pairing(String ip, SSLSocket s, RSAPublicKey c, RSAPublicKey sv,
                String name) throws Exception {
            this.ip = ip; sock = s; out = s.getOutputStream();
            in = s.getInputStream(); clientPub = c; serverPub = sv;
            serverName = name;
        }
        void close() { try { sock.close(); } catch (Exception ignored) {} }
    }
    static Pairing beginPairing(String ip, byte[] priv, byte[] certDer)
            throws Exception {
        X509Certificate[] server = new X509Certificate[1];
        SSLSocket sock = tlsConnect(ip, AtvRemoteProtocol.PAIRING_PORT,
                priv, certDer, server, 8000);
        try {
            OutputStream out = sock.getOutputStream();
            InputStream in = sock.getInputStream();
            writeAll(out, AtvRemoteProtocol.pairingRequest(
                    "com.tookus.irremote", "Couch Commander"));
            java.util.Map<Integer, java.util.List<Object[]>> ack =
                    expect(in, AtvRemoteProtocol.PM_REQUEST_ACK, "pairing request");
            String serverName = AtvRemoteProtocol.string(
                    AtvRemoteProtocol.message(ack, AtvRemoteProtocol.PM_REQUEST_ACK), 1);
            log("6467 request ack from " + (serverName.isEmpty() ? ip : serverName));
            writeAll(out, AtvRemoteProtocol.pairingOption());
            expect(in, AtvRemoteProtocol.PM_OPTION, "pairing options");
            writeAll(out, AtvRemoteProtocol.pairingConfiguration());
            expect(in, AtvRemoteProtocol.PM_CONFIGURATION_ACK, "pairing configuration");
            log("6467 configuration ack -- code should be on the TV");
            if (server[0] == null) throw new Exception("TV sent no certificate");
            RSAPublicKey clientPub = (RSAPublicKey) parseCert(certDer).getPublicKey();
            RSAPublicKey serverPub = (RSAPublicKey) server[0].getPublicKey();
            sock.setSoTimeout(180000); // human typing the code
            return new Pairing(ip, sock, clientPub, serverPub, serverName);
        } catch (Exception e) {
            try { sock.close(); } catch (Exception ignored) {}
            throw e;
        }
    }
    static java.util.Map<Integer, java.util.List<Object[]>> expect(
            InputStream in, int field, String what) throws Exception {
        byte[] raw = readDelimited(in);
        if (raw == null) throw new Exception("TV closed during " + what
                + " -- is this an Android/Google TV with the remote service on?");
        java.util.Map<Integer, java.util.List<Object[]>> m =
                AtvRemoteProtocol.decode(raw);
        int status = AtvRemoteProtocol.pairingStatus(m);
        if (status != AtvRemoteProtocol.STATUS_OK)
            throw new Exception("Pairing " + what + ": "
                    + AtvRemoteProtocol.statusText(status));
        if (!AtvRemoteProtocol.has(m, field))
            throw new Exception("Pairing " + what + ": unexpected reply");
        return m;
    }
    /** Submit the code; on success the TV now trusts our cert on 6466. */
    static void finishPairing(Pairing p, String code) throws Exception {
        byte[] secret = AtvRemoteProtocol.computeSecret(
                p.clientPub, p.serverPub, code);
        if (secret == null) throw new Exception(
                "That code doesn't match this TV -- check the 6 characters "
                + "on the TV screen and try again");
        writeAll(p.out, AtvRemoteProtocol.pairingSecret(secret));
        expect(p.in, AtvRemoteProtocol.PM_SECRET_ACK, "pairing secret");
        log("6467 paired with " + p.ip);
        p.close();
    }

    // ---------- control session (6466) ----------
    private static SSLSocket sessionSock;
    private static OutputStream sessionOut;
    private static String sessionIp;
    private static volatile boolean configured;
    private static volatile Boolean started;
    private static volatile int volumeLevel = -1, volumeMax = -1;
    private static volatile boolean volumeMuted;

    static synchronized void closeSession() {
        try { if (sessionSock != null) sessionSock.close(); }
        catch (Exception ignored) {}
        sessionSock = null; sessionOut = null; sessionIp = null;
        configured = false; started = null;
    }
    static synchronized OutputStream ensureSession(String ip, byte[] priv,
                                                   byte[] certDer)
            throws Exception {
        if (sessionSock != null && ip.equals(sessionIp)
                && sessionSock.isConnected() && !sessionSock.isClosed())
            return sessionOut;
        closeSession();
        X509Certificate[] server = new X509Certificate[1];
        SSLSocket sock = tlsConnect(ip, AtvRemoteProtocol.REMOTE_PORT,
                priv, certDer, server, 6000);
        sock.setSoTimeout(0); // reader thread owns reads; pings keep it alive
        sessionSock = sock; sessionOut = sock.getOutputStream();
        sessionIp = ip; configured = false; started = null;
        final InputStream in = sock.getInputStream();
        final OutputStream out = sessionOut;
        Thread reader = new Thread(() -> readerLoop(ip, in, out),
                "atv-remote-reader");
        reader.setDaemon(true);
        reader.start();
        // Wait for the configure handshake so the first key isn't dropped.
        long deadline = System.currentTimeMillis() + 2500;
        while (!configured && System.currentTimeMillis() < deadline
                && !sock.isClosed()) {
            try { Thread.sleep(50); } catch (Exception ignored) {}
        }
        log("6466 session to " + ip + (configured ? " configured"
                : " (no configure yet)"));
        return sessionOut;
    }
    static void readerLoop(String ip, InputStream in, OutputStream out) {
        try {
            while (true) {
                byte[] raw = readDelimited(in);
                if (raw == null) break;
                java.util.Map<Integer, java.util.List<Object[]>> m =
                        AtvRemoteProtocol.decode(raw);
                if (AtvRemoteProtocol.has(m, AtvRemoteProtocol.RM_PING_REQUEST)) {
                    long val = AtvRemoteProtocol.varint(
                            AtvRemoteProtocol.message(m,
                                    AtvRemoteProtocol.RM_PING_REQUEST), 1, 0);
                    writeAll(out, AtvRemoteProtocol.remotePingResponse(val));
                } else if (AtvRemoteProtocol.has(m, AtvRemoteProtocol.RM_CONFIGURE)) {
                    writeAll(out, AtvRemoteProtocol.remoteConfigure(
                            "Couch Commander", "Tookus",
                            "com.tookus.irremote", "7.24"));
                    writeAll(out, AtvRemoteProtocol.remoteSetActive());
                    configured = true;
                } else if (AtvRemoteProtocol.has(m, AtvRemoteProtocol.RM_START)) {
                    started = AtvRemoteProtocol.varint(
                            AtvRemoteProtocol.message(m,
                                    AtvRemoteProtocol.RM_START), 1, 0) != 0;
                } else if (AtvRemoteProtocol.has(m,
                        AtvRemoteProtocol.RM_SET_VOLUME)) {
                    java.util.Map<Integer, java.util.List<Object[]>> v =
                            AtvRemoteProtocol.message(m,
                                    AtvRemoteProtocol.RM_SET_VOLUME);
                    volumeMax = (int) AtvRemoteProtocol.varint(v, 6, -1);
                    volumeLevel = (int) AtvRemoteProtocol.varint(v, 7, -1);
                    volumeMuted = AtvRemoteProtocol.varint(v, 8, 0) != 0;
                } else if (AtvRemoteProtocol.has(m, AtvRemoteProtocol.RM_ERROR)) {
                    log("6466 TV reported an error message");
                }
            }
        } catch (Exception e) {
            log("6466 session to " + ip + " ended: " + e.getMessage());
        } finally {
            synchronized (AtvRemoteClient.class) {
                if (ip.equals(sessionIp)) closeSession();
            }
        }
    }
    static void sendKey(String ip, byte[] priv, byte[] certDer, int keyCode)
            throws Exception {
        try {
            writeAll(ensureSession(ip, priv, certDer),
                    AtvRemoteProtocol.remoteKeyInject(keyCode));
        } catch (Exception e) {
            closeSession();
            writeAll(ensureSession(ip, priv, certDer),
                    AtvRemoteProtocol.remoteKeyInject(keyCode));
        }
    }
    static void sendAppLink(String ip, byte[] priv, byte[] certDer, String link)
            throws Exception {
        try {
            writeAll(ensureSession(ip, priv, certDer),
                    AtvRemoteProtocol.remoteAppLink(link));
        } catch (Exception e) {
            closeSession();
            writeAll(ensureSession(ip, priv, certDer),
                    AtvRemoteProtocol.remoteAppLink(link));
        }
    }
    static void sendText(String ip, byte[] priv, byte[] certDer, String text)
            throws Exception {
        boolean any = false;
        for (char c : text.toCharArray()) {
            int code = AtvRemoteProtocol.textKeyCode(c);
            if (code < 0) continue;
            sendKey(ip, priv, certDer, code);
            any = true;
            try { Thread.sleep(60); } catch (Exception ignored) {}
        }
        if (!any) throw new Exception("nothing typeable in that text");
    }
    /** 1 = TV started/on, 0 = standby, null = no answer. */
    static Integer probeStarted(String ip, byte[] priv, byte[] certDer) {
        try {
            ensureSession(ip, priv, certDer);
            long deadline = System.currentTimeMillis() + 1800;
            while (started == null && System.currentTimeMillis() < deadline)
                Thread.sleep(60);
            if (started != null) return started ? 1 : 0;
            return configured ? 1 : null;
        } catch (Exception e) {
            return null;
        }
    }
    static String volumeLine() {
        return volumeMax > 0 ? "volume " + volumeLevel + "/" + volumeMax
                + (volumeMuted ? " muted" : "") : "";
    }
}
