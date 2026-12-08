package chat.bb10.vocc;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * Small HTTP helper for API 18.
 *
 * Android 4.3 supports TLS 1.2 but does not enable it by default, and its
 * system CA store predates Let's Encrypt. We therefore:
 *   - explicitly enable TLS 1.2/1.1/1.0 on every socket,
 *   - add the ISRG Root X1/X2 certificates bundled in assets/ to the trust
 *     store, so modern HTTPS deployments still verify on BB10,
 *   - optionally trust everything (self-signed server) when the user asks.
 */
final class Net {

    static final class HttpError extends IOException {
        final int status;

        HttpError(int status, String body) {
            super(buildMessage(status, body));
            this.status = status;
        }

        private static String buildMessage(int status, String body) {
            String text = body == null ? "" : body.replaceAll("\\s+", " ").trim();
            if (text.length() > 200) text = text.substring(0, 200);
            return "HTTP " + status + (text.length() > 0 ? ": " + text : "");
        }
    }

    private static final HostnameVerifier STRICT_HOSTS =
            HttpsURLConnection.getDefaultHostnameVerifier();

    private static final X509TrustManager TRUST_ALL = new X509TrustManager() {
        public void checkClientTrusted(X509Certificate[] chain, String authType) {
        }

        public void checkServerTrusted(X509Certificate[] chain, String authType) {
        }

        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    };

    private static X509TrustManager strictManager;

    private Net() {
    }

    static synchronized void configureTls(Context context, boolean allowInsecure) {
        try {
            X509TrustManager manager;
            if (allowInsecure) {
                manager = TRUST_ALL;
            } else {
                if (strictManager == null) {
                    strictManager = new CompositeTrustManager(
                            systemTrustManager(), bundledTrustManager(context));
                }
                manager = strictManager;
            }
            SSLContext ssl = SSLContext.getInstance("TLS");
            ssl.init(null, new TrustManager[]{manager}, new SecureRandom());
            HttpsURLConnection.setDefaultSSLSocketFactory(
                    new TlsFactory(ssl.getSocketFactory()));
            HttpsURLConnection.setDefaultHostnameVerifier(
                    allowInsecure ? ALLOW_ALL_HOSTS : STRICT_HOSTS);
        } catch (Exception ignored) {
            // Keep whatever the platform default is.
        }
    }

    private static final HostnameVerifier ALLOW_ALL_HOSTS = new HostnameVerifier() {
        public boolean verify(String hostname, SSLSession session) {
            return true;
        }
    };

    private static X509TrustManager systemTrustManager() throws Exception {
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(
                TrustManagerFactory.getDefaultAlgorithm());
        tmf.init((KeyStore) null);
        return firstX509(tmf);
    }

    private static X509TrustManager bundledTrustManager(Context context) throws Exception {
        KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
        store.load(null, null);
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        String[] files = {"isrgrootx1.pem", "isrgrootx2.pem"};
        for (int i = 0; i < files.length; i++) {
            InputStream in = null;
            try {
                if (context == null) continue;
                in = context.getAssets().open(files[i]);
                Certificate cert = cf.generateCertificate(in);
                store.setCertificateEntry(files[i], cert);
            } catch (Exception ignored) {
                // Missing asset is fine; fall back to the system store.
            } finally {
                closeQuietly(in);
            }
        }
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(
                TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(store);
        return firstX509(tmf);
    }

    private static X509TrustManager firstX509(TrustManagerFactory tmf) throws Exception {
        TrustManager[] managers = tmf.getTrustManagers();
        for (int i = 0; i < managers.length; i++) {
            if (managers[i] instanceof X509TrustManager) {
                return (X509TrustManager) managers[i];
            }
        }
        throw new CertificateException("no X509TrustManager");
    }

    static final class CompositeTrustManager implements X509TrustManager {
        private final X509TrustManager first;
        private final X509TrustManager second;

        CompositeTrustManager(X509TrustManager first, X509TrustManager second) {
            this.first = first;
            this.second = second;
        }

        public void checkClientTrusted(X509Certificate[] chain, String authType)
                throws CertificateException {
            try {
                first.checkClientTrusted(chain, authType);
            } catch (CertificateException e) {
                second.checkClientTrusted(chain, authType);
            }
        }

        public void checkServerTrusted(X509Certificate[] chain, String authType)
                throws CertificateException {
            try {
                first.checkServerTrusted(chain, authType);
            } catch (CertificateException e) {
                second.checkServerTrusted(chain, authType);
            }
        }

        public X509Certificate[] getAcceptedIssuers() {
            X509Certificate[] a = first.getAcceptedIssuers();
            X509Certificate[] b = second.getAcceptedIssuers();
            X509Certificate[] all = new X509Certificate[a.length + b.length];
            System.arraycopy(a, 0, all, 0, a.length);
            System.arraycopy(b, 0, all, a.length, b.length);
            return all;
        }
    }

    static final class TlsFactory extends SSLSocketFactory {
        private final SSLSocketFactory base;

        TlsFactory(SSLSocketFactory base) {
            this.base = base;
        }

        public String[] getDefaultCipherSuites() {
            return base.getDefaultCipherSuites();
        }

        public String[] getSupportedCipherSuites() {
            return base.getSupportedCipherSuites();
        }

        public Socket createSocket() throws IOException {
            return tune(base.createSocket());
        }

        public Socket createSocket(Socket socket, String host, int port, boolean autoClose)
                throws IOException {
            return tune(base.createSocket(socket, host, port, autoClose));
        }

        public Socket createSocket(String host, int port) throws IOException {
            return tune(base.createSocket(host, port));
        }

        public Socket createSocket(String host, int port, InetAddress localHost, int localPort)
                throws IOException {
            return tune(base.createSocket(host, port, localHost, localPort));
        }

        public Socket createSocket(InetAddress host, int port) throws IOException {
            return tune(base.createSocket(host, port));
        }

        public Socket createSocket(InetAddress address, int port, InetAddress localAddress,
                                   int localPort) throws IOException {
            return tune(base.createSocket(address, port, localAddress, localPort));
        }

        private Socket tune(Socket socket) {
            if (!(socket instanceof SSLSocket)) return socket;
            SSLSocket ssl = (SSLSocket) socket;
            List<String> protocols = new ArrayList<String>();
            String[] supportedProtocols = ssl.getSupportedProtocols();
            for (int i = 0; i < supportedProtocols.length; i++) {
                String p = supportedProtocols[i];
                if ("TLSv1.2".equals(p) || "TLSv1.1".equals(p) || "TLSv1".equals(p)) {
                    protocols.add(p);
                }
            }
            if (!protocols.isEmpty()) {
                ssl.setEnabledProtocols(protocols.toArray(new String[protocols.size()]));
            }
            List<String> ciphers = new ArrayList<String>(
                    Arrays.asList(ssl.getEnabledCipherSuites()));
            String[] supportedCiphers = ssl.getSupportedCipherSuites();
            for (int i = 0; i < supportedCiphers.length; i++) {
                String c = supportedCiphers[i];
                if (c.contains("_ECDHE_") && c.contains("_GCM_") && !ciphers.contains(c)) {
                    ciphers.add(c);
                }
            }
            ssl.setEnabledCipherSuites(ciphers.toArray(new String[ciphers.size()]));
            return ssl;
        }
    }

    /**
     * Android 4.3 and older throw IOException("no authentication challenges
     * found") instead of returning 401 when the response has no
     * WWW-Authenticate header. VoceChat's login/renew endpoints do that.
     */
    static boolean isAuthChallenge(IOException e) {
        String message = e.getMessage();
        return message != null
                && message.toLowerCase(java.util.Locale.US)
                        .contains("authentication challenges");
    }

    static int responseCode(HttpURLConnection conn) throws IOException {
        try {
            return conn.getResponseCode();
        } catch (IOException e) {
            if (isAuthChallenge(e)) return 401;
            throw e;
        }
    }

    static String request(Session session, String method, String path, String body,
                          String contentType) throws IOException {
        return request(session, method, path, body, contentType, null);
    }

    static String request(Session session, String method, String path, String body,
                          String contentType, Map<String, String> extraHeaders)
            throws IOException {
        URL url = new URL(session.getServer() + "/api" + path);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        try {
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestMethod(method);
            conn.setUseCaches(false);
            conn.setRequestProperty("User-Agent", "vocc-bb10/1.0 (BlackBerry 10)");
            String token = session.getToken();
            if (token != null && token.length() > 0) {
                conn.setRequestProperty("X-API-Key", token);
            }
            if (contentType != null) {
                conn.setRequestProperty("Content-Type", contentType);
            }
            if (extraHeaders != null) {
                for (Map.Entry<String, String> entry : extraHeaders.entrySet()) {
                    conn.setRequestProperty(entry.getKey(), entry.getValue());
                }
            }
            if (body != null) {
                byte[] bytes = body.getBytes("UTF-8");
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(bytes.length);
                OutputStream os = conn.getOutputStream();
                try {
                    os.write(bytes);
                    os.flush();
                } finally {
                    closeQuietly(os);
                }
            }
            int code = responseCode(conn);
            InputStream in = null;
            try {
                in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            } catch (IOException e) {
                if (isAuthChallenge(e)) {
                    throw new HttpError(401, "");
                }
                throw e;
            }
            String text = readAll(in);
            closeQuietly(in);
            if (code < 200 || code >= 300) {
                throw new HttpError(code, text);
            }
            return text;
        } finally {
            conn.disconnect();
        }
    }

    static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) >= 0) {
            out.write(buffer, 0, n);
        }
        return out.toString("UTF-8");
    }

    static void closeQuietly(java.io.Closeable closeable) {
        if (closeable == null) return;
        try {
            closeable.close();
        } catch (IOException ignored) {
        }
    }
}
