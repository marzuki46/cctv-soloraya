package id.cctv.jateng;

import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Presence: menghitung pengguna APK yang sedang membuka aplikasi (pojok kanan atas).
 *
 * Mode 1 (disarankan bila server sendiri sudah online): HTTP ke presence-server.js
 *   server ini — isi HTTP_BASE_URL dengan URL dasar server, mis.
 *   "https://cctv.example.com" (endpoint /api/presence/heartbeat & /count).
 * Mode 2 (bawaan, tanpa server sendiri): MQTT peer-to-peer lewat broker publik
 *   test.mosquitto.org — tiap instalasi mengirim heartbeat anonim (UUID acak lokal,
 *   tanpa data pribadi) ke topik aplikasi & menghitung UUID unik dalam 90 detik terakhir.
 */
public final class PresenceClient {

    /** Kosong = mode MQTT publik. Isi URL server sendiri untuk mode HTTP. */
    public static final String HTTP_BASE_URL = "";

    private static final String MQTT_HOST = "test.mosquitto.org";
    private static final int MQTT_PORT = 1883;
    private static final int MQTTS_PORT = 8883;
    private static final String MQTT_TOPIC = "cctv-soloraya/presence/v1";
    private static final long WINDOW_MS = 90_000L;
    private static final long HEARTBEAT_MS = 30_000L;

    public interface Callback {
        void onCount(int online);
    }

    private final CctvDatabase db;
    private final Callback callback;
    private final String installId;
    private final Map<String, Long> seen =
            Collections.synchronizedMap(new HashMap<String, Long>());
    private volatile boolean running;
    private volatile Socket socket;
    private Thread thread;
    private int lastCount = -1;

    public PresenceClient(CctvDatabase db, Callback callback) {
        this.db = db;
        this.callback = callback;
        String id = "";
        if (db != null) {
            try {
                id = db.getSetting("install_id", "");
            } catch (Exception ignored) {
            }
        }
        if (id == null || id.isEmpty()) {
            id = UUID.randomUUID().toString();
            if (db != null) {
                try {
                    db.putSetting("install_id", id);
                } catch (Exception ignored) {
                }
            }
        }
        this.installId = id;
    }

    public String installId() {
        return installId;
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        // Sengaja tidak memasang diri sendiri di peta seen sebelum benar-benar
        // tersambung: chip menampilkan "…" sampai koneksi pertama berhasil,
        // bukan angka 1 palsu saat offline/terputus.
        String base = HTTP_BASE_URL == null ? "" : HTTP_BASE_URL.trim();
        thread = new Thread(() -> {
            if (!base.isEmpty()) httpLoop(base.replaceAll("/+$", ""));
            else mqttLoop();
        }, "presence");
        thread.setDaemon(true);
        thread.start();
    }

    public synchronized void stop() {
        running = false;
        Socket s = socket;
        socket = null;
        if (s != null) {
            try {
                s.close();
            } catch (Exception ignored) {
            }
        }
        if (thread != null) thread.interrupt();
    }

    private void reportCount() {
        long now = System.currentTimeMillis();
        List<String> stale = new ArrayList<>();
        int count;
        synchronized (seen) {
            for (Map.Entry<String, Long> e : seen.entrySet()) {
                if (now - e.getValue() > WINDOW_MS) stale.add(e.getKey());
            }
            for (String k : stale) seen.remove(k);
            count = seen.size();
        }
        if (count != lastCount) {
            lastCount = count;
            if (callback != null) callback.onCount(count);
        }
    }

    /* ------------------------------------------------------------ HTTP mode */

    private void httpLoop(String base) {
        while (running) {
            try {
                String payload = "{\"id\":\"" + installId + "\"}";
                HttpURLConnection c = (HttpURLConnection) new URL(
                        base + "/api/presence/heartbeat").openConnection();
                c.setRequestMethod("POST");
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty("User-Agent", Http.UA);
                byte[] body = payload.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                OutputStream out = c.getOutputStream();
                out.write(body);
                out.close();
                int code = c.getResponseCode();
                if (code >= 200 && code < 300) {
                    String text = readAll(c.getInputStream());
                    JSONObject j = new JSONObject(text);
                    int online = j.optInt("online", -1);
                    if (online >= 0) {
                        synchronized (seen) {
                            seen.clear();
                            for (int i = 0; i < online; i++) {
                                seen.put("srv-" + i, System.currentTimeMillis());
                            }
                            seen.put(installId, System.currentTimeMillis());
                        }
                        reportCount();
                    }
                }
                c.disconnect();
            } catch (Exception ignored) {
            }
            sleepQuiet(HEARTBEAT_MS);
        }
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        try {
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            in.close();
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /* ------------------------------------------------------------ MQTT mode */

    private void mqttLoop() {
        while (running) {
            Socket s = null;
            try {
                s = connectSocket();
                socket = s;
                s.setSoTimeout(3000);
                OutputStream out = s.getOutputStream();
                DataInputStream in = new DataInputStream(s.getInputStream());

                sendConnect(out);
                Packet connack = readPacketFull(in);
                if (connack == null || connack.type != 2
                        || connack.payload == null || connack.payload.length < 2
                        || connack.payload[1] != 0) {
                    throw new Exception("CONNACK ditolak: "
                            + (connack == null ? "null"
                            : "type=" + connack.type + " code="
                            + (connack.payload == null || connack.payload.length < 2
                            ? "?" : connack.payload[1])));
                }
                Log.i("CCTV-Presence", "terhubung ke broker " + MQTT_HOST
                        + " port " + s.getPort());
                sendSubscribe(out);
                publishHeartbeat(out);
                seen.put(installId, System.currentTimeMillis());
                reportCount();

                long lastBeat = System.currentTimeMillis();
                while (running) {
                    Packet p;
                    try {
                        p = readPacketFull(in);
                    } catch (java.net.SocketTimeoutException timeout) {
                        long now = System.currentTimeMillis();
                        if (now - lastBeat >= HEARTBEAT_MS) {
                            publishHeartbeat(out);
                            seen.put(installId, System.currentTimeMillis());
                            lastBeat = now;
                        }
                        reportCount();
                        continue;
                    }
                    if (p == null) break;
                    if (p.type == 3) handlePublish(p.payload);
                    reportCount();
                }
            } catch (Exception e) {
                Log.w("CCTV-Presence", "koneksi putus, coba lagi: " + e.getMessage());
                synchronized (seen) {
                    seen.clear();
                }
                reportCount();
            } finally {
                socket = null;
                if (s != null) {
                    try {
                        s.close();
                    } catch (Exception ignored) {
                    }
                }
            }
            sleepQuiet(5000);
        }
    }

    private static final Pattern ID_RE =
            Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"");

    private void handlePublish(byte[] payload) {
        try {
            String text = new String(payload, StandardCharsets.UTF_8);
            Matcher m = ID_RE.matcher(text);
            if (m.find()) {
                String id = m.group(1);
                if (id.length() <= 80) seen.put(id, System.currentTimeMillis());
            }
        } catch (Exception ignored) {
        }
    }

    /** Utamakan MQTT-TLS (8883, tidak mudah diblokir carrier), fallback polos 1883. */
    private Socket connectSocket() throws Exception {
        try {
            SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            SSLSocket tls = (SSLSocket) factory.createSocket(MQTT_HOST, MQTTS_PORT);
            try {
                SSLParameters params = tls.getSSLParameters();
                params.setServerNames(
                        Collections.singletonList(new SNIHostName(MQTT_HOST)));
                tls.setSSLParameters(params);
            } catch (Exception ignored) {
            }
            tls.startHandshake();
            Log.i("CCTV-Presence", "MQTT TLS terhubung");
            return tls;
        } catch (Exception tlsErr) {
            Log.w("CCTV-Presence", "TLS gagal (" + tlsErr.getMessage()
                    + "), fallback MQTT polos");
            return new Socket(MQTT_HOST, MQTT_PORT);
        }
    }

    private void sendConnect(OutputStream out) throws Exception {
        String clientId = "cctv-" + installId;
        if (clientId.length() > 48) clientId = clientId.substring(0, 48);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeUtf8(body, "MQTT");
        body.write(4);          // protokol 3.1.1
        body.write(0x02);       // clean session
        body.write(0);
        body.write(60);         // keepalive 60s
        writeUtf8(body, clientId);
        writePacket(out, 0x10, body.toByteArray());
    }

    private void sendSubscribe(OutputStream out) throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(0);
        body.write(1);          // packet id
        writeUtf8(body, MQTT_TOPIC);
        body.write(0);          // QoS 0
        writePacket(out, 0x82, body.toByteArray());
    }

    private void publishHeartbeat(OutputStream out) throws Exception {
        String payload = "{\"id\":\"" + installId + "\",\"ts\":"
                + (System.currentTimeMillis() / 1000) + "}";
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeUtf8(body, MQTT_TOPIC);
        body.write(payload.getBytes(StandardCharsets.UTF_8));
        writePacket(out, 0x30, body.toByteArray());
        // PINGREQ sekalian agar sesi broker tetap hidup
        out.write(0xC0);
        out.write(0);
        out.flush();
    }

    private static void writeUtf8(ByteArrayOutputStream out, String s) throws Exception {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        out.write((b.length >> 8) & 0xFF);
        out.write(b.length & 0xFF);
        out.write(b);
    }

    private static void writePacket(OutputStream out, int header, byte[] body)
            throws Exception {
        out.write(header);
        int len = body.length;
        do {
            int digit = len % 128;
            len /= 128;
            if (len > 0) digit |= 0x80;
            out.write(digit);
        } while (len > 0);
        out.write(body);
        out.flush();
    }

    private byte[] readPacket(DataInputStream in) throws Exception {
        Packet p = readPacketFull(in);
        return p == null ? null : p.payload;
    }

    private static final class Packet {
        int type;
        byte[] payload;
        byte[] rawBody;
    }

    private Packet readPacketFull(DataInputStream in) throws Exception {
        int first = in.read();
        if (first < 0) return null;
        int multiplier = 1;
        int remaining = 0;
        int digit;
        do {
            digit = in.read();
            if (digit < 0) return null;
            remaining += (digit & 127) * multiplier;
            multiplier *= 128;
            if (multiplier > 128 * 128 * 128) throw new Exception("Paket MQTT terlalu besar");
        } while ((digit & 128) != 0);
        byte[] body = new byte[remaining];
        in.readFully(body);
        Packet p = new Packet();
        p.type = (first >> 4) & 0x0F;
        p.rawBody = body;
        if (p.type == 3) {
            if (body.length >= 2) {
                int topicLen = ((body[0] & 0xFF) << 8) | (body[1] & 0xFF);
                int start = 2 + topicLen;
                int off = start;
                int qos = (first >> 1) & 0x03;
                if (qos > 0) off += 2; // packet id untuk QoS 1/2
                if (off <= body.length) {
                    byte[] pl = new byte[body.length - off];
                    System.arraycopy(body, off, pl, 0, pl.length);
                    p.payload = pl;
                } else {
                    p.payload = new byte[0];
                }
            } else {
                p.payload = new byte[0];
            }
        } else {
            p.payload = body;
        }
        return p;
    }

    private void sleepQuiet(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
