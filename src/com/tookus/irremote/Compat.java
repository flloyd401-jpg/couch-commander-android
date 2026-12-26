package com.tookus.irremote;

import android.os.Build;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Back-compat helpers so the app runs on Android 4.4 (API 19), the first
 * release with ConsumerIrManager. java.util.function, Map.getOrDefault /
 * merge / computeIfAbsent, List.sort and Comparator.comparing only exist
 * from API 24, so the app uses these tiny local equivalents instead.
 * TLS 1.2 exists on API 19 but is not enabled by default until API 20;
 * Tls12SocketFactory turns it on so online search / Govee cloud / Hue
 * discovery still work on 4.4 (some modern servers also need newer root
 * CAs than 4.4 ships — those calls can still fail there, gracefully).
 */
final class Compat {
    private Compat() {}

    interface StrCallback { void accept(String s); }
    interface IntCallback { void accept(int i); }
    interface PairCallback { void accept(int a, int b); }
    interface StateCallback { void accept(SmartLightProtocol.State s); }

    static <K, V> V getOrDefault(java.util.Map<K, V> map, K key, V def) {
        V v = map.get(key);
        return v != null ? v : def;
    }

    /** Wrap an SSLSocketFactory so created sockets enable TLS 1.2 (and
     *  1.3 where the platform has it). No-op wrapper on API 20+, where
     *  TLS 1.2 is already the default; still harmless to apply. */
    static SSLSocketFactory tls12Factory(SSLSocketFactory base) {
        if (Build.VERSION.SDK_INT >= 20) return base;
        return new Tls12SocketFactory(base);
    }

    /** Default-factory variant for plain HTTPS calls. */
    static SSLSocketFactory tls12DefaultFactory() {
        try {
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, null, null);
            return tls12Factory(ctx.getSocketFactory());
        } catch (NoSuchAlgorithmException | KeyManagementException e) {
            return (SSLSocketFactory) SSLSocketFactory.getDefault();
        }
    }

    /** If conn is HTTPS and we're pre-API-20, enable TLS 1.2 on it. */
    static void enableTls12(java.net.HttpURLConnection conn) {
        if (Build.VERSION.SDK_INT < 20
                && conn instanceof javax.net.ssl.HttpsURLConnection) {
            ((javax.net.ssl.HttpsURLConnection) conn)
                    .setSSLSocketFactory(tls12DefaultFactory());
        }
    }

    private static final class Tls12SocketFactory extends SSLSocketFactory {
        private final SSLSocketFactory base;
        Tls12SocketFactory(SSLSocketFactory base) { this.base = base; }

        private Socket enable(Socket s) {
            if (s instanceof SSLSocket) {
                SSLSocket ssl = (SSLSocket) s;
                List<String> want = new ArrayList<>(
                        Arrays.asList(ssl.getSupportedProtocols()));
                want.retainAll(Arrays.asList("TLSv1.3", "TLSv1.2"));
                if (!want.isEmpty())
                    ssl.setEnabledProtocols(want.toArray(new String[0]));
            }
            return s;
        }

        @Override public String[] getDefaultCipherSuites() {
            return base.getDefaultCipherSuites();
        }
        @Override public String[] getSupportedCipherSuites() {
            return base.getSupportedCipherSuites();
        }
        @Override public Socket createSocket(Socket s, String host, int port,
                boolean autoClose) throws IOException {
            return enable(base.createSocket(s, host, port, autoClose));
        }
        @Override public Socket createSocket(String host, int port)
                throws IOException, UnknownHostException {
            return enable(base.createSocket(host, port));
        }
        @Override public Socket createSocket(String host, int port,
                InetAddress localHost, int localPort)
                throws IOException, UnknownHostException {
            return enable(base.createSocket(host, port, localHost, localPort));
        }
        @Override public Socket createSocket(InetAddress host, int port)
                throws IOException {
            return enable(base.createSocket(host, port));
        }
        @Override public Socket createSocket(InetAddress address, int port,
                InetAddress localAddress, int localPort) throws IOException {
            return enable(base.createSocket(address, port, localAddress, localPort));
        }
        @Override public Socket createSocket() throws IOException {
            return enable(base.createSocket());
        }
    }
    /** Returns true only for loopback, link-local, site-local (RFC 1918/ULA), or .local hosts. */
    public static boolean isLocalLanHost(String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase(java.util.Locale.US);
        if (h.endsWith(".local") || h.equals("localhost")) return true;
        try {
            java.net.InetAddress addr = java.net.InetAddress.getByName(host);
            return addr.isSiteLocalAddress() || addr.isLoopbackAddress() || addr.isLinkLocalAddress();
        } catch (Exception e) {
            return false;
        }
    }
}
