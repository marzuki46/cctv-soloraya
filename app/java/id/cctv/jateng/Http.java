package id.cctv.jateng;

import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/** Klien HTTP kecil tanpa dependency. */
public final class Http {

    public static final String UA =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36";

    private static SSLSocketFactory trustAll;

    private Http() {}

    public static final class Res {
        public int code;
        public String contentType;
        public byte[] data;
        public long ms;
        public String error;

        public boolean ok() {
            return error == null && code >= 200 && code < 400;
        }

        public String text() {
            return data == null ? "" : new String(data, StandardCharsets.UTF_8);
        }
    }

    public static Map<String, String> h(String... kv) {
        LinkedHashMap<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    public static Res get(String url, Map<String, String> headers, int timeoutMs, boolean insecure) {
        long t0 = SystemClock.elapsedRealtime();
        String current = url;
        // HttpURLConnection bawaan TIDAK mengikuti redirect lintas-protokol
        // (mis. Solo: https /index.php/cctv -> http /cctv = 301). Ikuti manual
        // sampai 5 kali; target http ditulis ulang ke https (cleartext dilarang).
        for (int hop = 0; hop <= 5; hop++) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(current).openConnection();
                if (c instanceof HttpsURLConnection) {
                    HttpsURLConnection s = (HttpsURLConnection) c;
                    if (insecure) {
                        s.setSSLSocketFactory(trustAll());
                        s.setHostnameVerifier((host, session) -> true);
                    }
                }
                c.setConnectTimeout(timeoutMs);
                c.setReadTimeout(timeoutMs);
                c.setInstanceFollowRedirects(true);
                c.setRequestProperty("User-Agent", UA);
                c.setRequestProperty("Accept", "*/*");
                if (headers != null) {
                    for (Map.Entry<String, String> e : headers.entrySet()) {
                        if (e.getValue() != null) c.setRequestProperty(e.getKey(), e.getValue());
                    }
                }

                int code = c.getResponseCode();
                if (code == 301 || code == 302 || code == 303
                        || code == 307 || code == 308) {
                    String loc = c.getHeaderField("Location");
                    if (loc != null && hop < 5) {
                        URL next = new URL(new URL(current), loc);
                        if ("http".equals(next.getProtocol())) {
                            String q = next.getQuery() == null ? "" : "?" + next.getQuery();
                            next = new URL("https", next.getHost(), next.getPort(),
                                    next.getPath() + q);
                        }
                        current = next.toString();
                        continue;
                    }
                }
                String ct = c.getContentType();

                InputStream in = null;
                try {
                    in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                } catch (Exception ignored) {
                }
                byte[] data = read(in, 4 * 1024 * 1024);

                Res r = new Res();
                r.code = code;
                r.contentType = ct;
                r.data = data;
                r.ms = SystemClock.elapsedRealtime() - t0;
                return r;
            } catch (Exception e) {
                Res r = new Res();
                r.ms = SystemClock.elapsedRealtime() - t0;
                r.error = e.getClass().getSimpleName()
                        + (e.getMessage() != null ? ": " + e.getMessage() : "");
                return r;
            } finally {
                if (c != null) c.disconnect();
            }
        }
        Res r = new Res();
        r.error = "Terlalu banyak redirect";
        r.ms = SystemClock.elapsedRealtime() - t0;
        return r;
    }

    private static byte[] read(InputStream in, int limit) throws IOException {
        if (in == null) return new byte[0];
        ByteArrayOutputStream out = new ByteArrayOutputStream(16 * 1024);
        byte[] buf = new byte[16 * 1024];
        int n;
        int total = 0;
        try {
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > limit) {
                    out.write(buf, 0, Math.max(0, n - (total - limit)));
                    break;
                }
                out.write(buf, 0, n);
            }
        } finally {
            try {
                in.close();
            } catch (Exception ignored) {
            }
        }
        return out.toByteArray();
    }

    private static synchronized SSLSocketFactory trustAll() throws Exception {
        if (trustAll != null) return trustAll;
        TrustManager[] tm = new TrustManager[]{
                new X509TrustManager() {
                    @Override
                    public void checkClientTrusted(X509Certificate[] chain, String authType) {}

                    @Override
                    public void checkServerTrusted(X509Certificate[] chain, String authType) {}

                    @Override
                    public X509Certificate[] getAcceptedIssuers() {
                        return new X509Certificate[0];
                    }
                }
        };
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, tm, new SecureRandom());
        trustAll = ctx.getSocketFactory();
        return trustAll;
    }
}
