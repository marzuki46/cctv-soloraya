package id.cctv.jateng;

import android.graphics.Bitmap;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pengambil data dan uji kamera untuk tiga sumber. */
public final class Repo {

    public static final String SUKO_SITE = "https://cctv-dishub.sukoharjokab.go.id";
    public static final String SUKO_REF = SUKO_SITE + "/";
    private static final String SUKO_ZM = "https://zmcctv.sukoharjokab.go.id";

    public static final String SOLO_SITE = "https://ccroom-dishub.surakarta.go.id";
    public static final String SOLO_PAGE = SOLO_SITE + "/cctv";
    private static final String SOLO_REF = SOLO_SITE + "/";

    public static final String WONO_PAGE =
            "https://smartcity.wonogirikab.go.id/smart-governance/cctv/22";
    public static final String WONO_BASE = "https://smartcctv.wonogirikab.go.id/";

    private Repo() {}

    /* ---------------------------------------------------------------- token */

    private static String tokenCache;
    private static long tokenExp;

    public static synchronized String token() {
        long now = System.currentTimeMillis();
        if (tokenCache != null && tokenExp - now > 5 * 60 * 1000L) return tokenCache;

        Http.Res r = Http.get(SUKO_SITE + "/cctv/stream-token",
                Http.h("Referer", SUKO_REF, "Accept", "application/json"), 12000, false);
        if (!r.ok()) return null;

        try {
            JSONObject j = new JSONObject(r.text());
            String t = j.optString("token", "");
            if (t.isEmpty()) return null;

            long exp = now + 100 * 60 * 1000L;
            try {
                String[] parts = t.split("\\.");
                if (parts.length > 1) {
                    byte[] raw = Base64.decode(parts[1],
                            Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
                    JSONObject p = new JSONObject(new String(raw, "UTF-8"));
                    if (p.has("exp")) exp = p.getLong("exp") * 1000L;
                }
            } catch (Exception ignored) {
            }

            tokenCache = t;
            tokenExp = exp;
            return t;
        } catch (Exception e) {
            return null;
        }
    }

    /* ---------------------------------------------------------------- sumber */

    public static List<Camera> load(String source) throws Exception {
        if (Src.SUKOHARJO.equals(source)) return loadSukoharjo();
        if (Src.SOLO.equals(source)) return loadSolo();
        if (Src.KARANGANYAR.equals(source)) return loadKaranganyar();
        if (Src.BOYOLALI.equals(source)) return loadBoyolali();
        if (Src.KLATEN.equals(source)) return loadKlaten();
        if (Src.SRAGEN.equals(source)) return loadSragen();
        return loadWonogiri();
    }

    private static List<Camera> loadSukoharjo() throws Exception {
        Http.Res r = Http.get(SUKO_SITE + "/",
                Http.h("Referer", SUKO_REF, "Accept", "text/html"), 15000, false);
        if (!r.ok()) throw new IOException("Halaman Sukoharjo HTTP " + r.code);

        String html = r.text();
        String json = null;
        Matcher tag = Pattern.compile("<script[^>]*id=\"data-cctv\"[^>]*>",
                Pattern.CASE_INSENSITIVE).matcher(html);
        if (tag.find()) {
            int start = tag.end();
            int end = html.indexOf("</script>", start);
            if (end > start) json = html.substring(start, end).trim();
        }
        if (json == null || json.isEmpty()) throw new IOException("Data kamera Sukoharjo tidak ditemukan");

        List<Camera> out = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(json);
            JSONArray arr = root.optJSONArray("titik");
            if (arr == null) arr = root.optJSONArray("data");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Camera c = new Camera();
                    c.source = Src.SUKOHARJO;
                    c.id = String.valueOf(o.optInt("id", i + 1));
                    c.name = o.optString("nama", "Kamera " + c.id).trim();
                    c.slug = o.optString("slug", "");
                    try {
                        c.lat = o.optDouble("lat", Double.NaN);
                        c.lng = o.optDouble("lng", Double.NaN);
                    } catch (Exception ignored) {
                    }
                    Object yt = o.opt("youtube");
                    c.youtubeUrl = yt instanceof String ? (String) yt : "";
                    Object tw = o.opt("twitch");
                    c.twitchUrl = tw instanceof String ? (String) tw : "";
                    c.ket = "Dishub";
                    c.referer = SUKO_REF;
                    c.liveType = "mjpeg";
                    c.liveUrl = c.id;
                    c.pageUrl = SUKO_SITE + "/";
                    c.snapUrl = SUKO_ZM + "/zm/cgi-bin/nph-zms";
                    if (!c.name.isEmpty()) out.add(c);
                }
            }
        } catch (Exception e) {
            throw new IOException("JSON kamera Sukoharjo rusak: " + e.getMessage());
        }

        if (out.isEmpty()) throw new IOException("Daftar kamera Sukoharjo kosong");

        Set<String> aktif = sukoharjoStatus();
        if (aktif != null) {
            for (Camera c : out) {
                boolean on = aktif.contains(c.id);
                c.online = on;
                c.onlineResmi = on;
            }
        }
        appendPantauExtras(out);
        return out;
    }

    /**
     * Endpoint publik non-resmi (agregator PantauJalan / Jasa Marga) untuk
     * segmen tol terdekat Sukoharjo (JSN KM 514–526 Solo–Ngawi). Diambil segar
     * setiap muat agar URL playback yang berotasi tetap benar; kegagalan di sini
     * tidak pernah menggagalkan daftar resmi Dishub. Bila upstream tol sedang
     * mati, entri tetap tampil sebagai NONAKTIF secara jujur dan otomatis
     * berubah hidup saat playlist-nya kembali merespons.
     */
    private static void appendPantauExtras(List<Camera> out) {
        try {
            Http.Res r = Http.get("https://pantaujalan.id/cari?q=Ngawi",
                    Http.h("Accept", "text/html"), 20000, false);
            if (r == null || !r.ok()) return;
            String text = r.text();
            Matcher m = Pattern.compile(
                    "name:\"([^\"]{2,80})\"[^}]{0,700}?playbackUrl:\"([^\"]+)\"")
                    .matcher(text);
            Set<String> seen = new HashSet<>();
            for (Camera c : out) seen.add(c.name);
            while (m.find()) {
                String name = m.group(1).trim();
                String url = m.group(2).trim();
                if (!name.startsWith("(JSN) KM 514")
                        && !name.startsWith("(JSN) KM 520")
                        && !name.startsWith("(JSN) KM 526")) continue;
                if (seen.contains(name) || url.isEmpty()) continue;
                seen.add(name);
                Camera c = new Camera();
                c.source = Src.SUKOHARJO;
                c.slug = name.toLowerCase(java.util.Locale.ROOT)
                        .replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
                c.id = "tol-" + c.slug;
                c.name = name;
                c.ket = "Tol Solo-Ngawi · PantauJalan";
                c.liveType = "hls";
                c.liveUrl = url;
                c.pageUrl = "https://pantaujalan.id/cctv/jawa-tengah/sragen/solo-ngawi-"
                        + c.slug;
                c.online = null;
                out.add(c);
            }
        } catch (Exception ignored) {
        }
    }

    private static Set<String> sukoharjoStatus() {
        Http.Res r = Http.get(SUKO_SITE + "/cctv/status",
                Http.h("Referer", SUKO_REF, "Accept", "application/json"), 10000, false);
        if (!r.ok()) return null;
        try {
            JSONObject j = new JSONObject(r.text());
            JSONArray a = j.optJSONArray("aktif");
            if (a == null) return null;
            Set<String> set = new HashSet<>();
            for (int i = 0; i < a.length(); i++) set.add(String.valueOf(a.get(i)));
            return set;
        } catch (Exception e) {
            return null;
        }
    }

    private static List<Camera> loadSolo() throws Exception {
        Http.Res r = Http.get(SOLO_PAGE,
                Http.h("Referer", SOLO_REF, "Accept", "text/html"), 20000, false);
        if (!r.ok()) throw new IOException("Halaman Solo HTTP " + r.code);

        String html = r.text();
        String marker = "<div class=\"cctv-thumb";
        LinkedHashMap<String, Camera> map = new LinkedHashMap<>();

        int idx = 0;
        while ((idx = html.indexOf(marker, idx)) >= 0) {
            int next = html.indexOf(marker, idx + marker.length());
            String block = html.substring(idx, next > idx ? next : Math.min(html.length(), idx + 5000));
            idx += marker.length();

            String id = attr(block, "data-id");
            if (id == null || id.isEmpty()) continue;
            String name = attr(block, "data-name");
            if (name == null || name.trim().isEmpty()) name = "Kamera " + id;
            name = decode(name).trim();
            String stream = attr(block, "data-stream-url");
            if (stream != null) stream = decode(stream).trim();

            Camera c = map.get(id);
            if (c == null) {
                c = new Camera();
                c.source = Src.SOLO;
                c.id = id;
                c.name = name;
                c.ket = "ATCS";
                c.referer = SOLO_REF;
                c.liveType = "flv";
                c.liveUrl = stream == null ? "" : stream;
                c.pageUrl = SOLO_PAGE;
                c.snapUrl = thumbnailSolo(name);
                map.put(id, c);
            }
            if (stream != null && !stream.isEmpty() && (c.liveUrl == null || c.liveUrl.isEmpty())) {
                c.liveUrl = stream;
            }

            // Portal hanya merender <img thumb.jpg> / badge LIVE untuk kamera yang hidup.
            boolean hidup = (block.contains("<img") && block.contains("thumb.jpg"))
                    || block.contains(">LIVE<");
            if (hidup) {
                c.online = true;
                c.onlineResmi = true;
            } else if (c.online == null) {
                c.online = false;
                c.onlineResmi = false;
            }
        }

        if (map.isEmpty()) throw new IOException("Daftar kamera Solo kosong");
        return new ArrayList<>(map.values());
    }

    private static List<Camera> loadWonogiri() throws Exception {
        // Halaman daftar sangat besar (±3,6 MB) dan kadang dibalik Cloudflare.
        // Coba 3 kali; kalau tetap gagal, LEMPAR error agar aplikasi menampilkan
        // cache/halaman gagal yang jujur — jangan pernah menyuntikkan kamera
        // fallback yang menunjuk halaman daftar portal (website scrollable).
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            if (attempt > 0) {
                try {
                    Thread.sleep(1200);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            List<Camera> out = fetchWonogiri();
            if (!out.isEmpty()) return out;
            last = new IOException("Daftar kamera Wonogiri kosong dari halaman resmi");
        }
        throw last != null ? last
                : new IOException("Daftar kamera Wonogiri tidak terbaca");
    }

    private static List<Camera> fetchWonogiri() {
        List<Camera> out = new ArrayList<>();
        try {
            Http.Res r = Http.get(WONO_PAGE, Http.h(
                    "Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                    "Accept-Language", "id-ID,id;q=0.9,en;q=0.8"), 30000, true);
            if (r.ok()) {
                String html = r.text();
                Matcher m = Pattern.compile(
                        "data-src=\"(https://smartcctv\\.wonogirikab\\.go\\.id/[^\"]+?)\"[^>]*?data-nama=\"([^\"]*)\"",
                        Pattern.CASE_INSENSITIVE).matcher(html);
                LinkedHashMap<String, Camera> map = new LinkedHashMap<>();
                while (m.find()) {
                    String url = decode(m.group(1)).trim();
                    String name = decode(m.group(2)).trim();
                    if (map.containsKey(url)) continue;

                    Camera c = new Camera();
                    c.source = Src.WONOGIRI;
                    c.id = uuid(url);
                    c.name = name.isEmpty() ? "Kamera " + (map.size() + 1) : name;
                    c.ket = "Pemutar resmi";
                    c.liveType = "iframe";
                    c.liveUrl = url;
                    c.pageUrl = url;
                    c.online = null;
                    map.put(url, c);
                }
                out.addAll(map.values());
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /* --------------------------------------------------------------- kota baru */

    public static final String KRA_SITE = "https://cctv.karanganyarkab.go.id";

    /** Dataset JS resmi Diskominfo Karanganyar: 31 titik, koordinat + HLS + status. */
    private static List<Camera> loadKaranganyar() throws Exception {
        Http.Res r = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            r = Http.get(KRA_SITE + "/assets/js/cameras.js",
                    Http.h("Accept", "text/javascript"), 30000, false);
            if (r != null && r.ok()) break;
            try {
                Thread.sleep(1500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (r == null || !r.ok()) {
            throw new IOException("Dataset Karanganyar HTTP " + (r == null ? 0 : r.code)
                    + (r != null && r.error != null ? " (" + r.error + ")" : ""));
        }
        String js = r.text();

        List<int[]> spans = new ArrayList<>();
        List<String[]> heads = new ArrayList<>();
        Matcher m = Pattern.compile(
                "\\{\\s*id:\\s*\"([^\"]+)\"\\s*,\\s*nama:\\s*\"([^\"]+)\"").matcher(js);
        while (m.find()) {
            spans.add(new int[]{m.start(), m.end()});
            heads.add(new String[]{m.group(1), m.group(2)});
        }
        List<Camera> out = new ArrayList<>();
        for (int i = 0; i < heads.size(); i++) {
            int start = spans.get(i)[0];
            int end = i + 1 < spans.size() ? spans.get(i + 1)[0]
                    : Math.min(js.length(), start + 3000);
            String block = js.substring(start, end);
            String slug = field(block, "slug:\\s*\"([^\"]+)\"");
            String hls = field(block, "hls_url:\\s*\"([^\"]+)\"");
            String status = field(block, "status:\\s*\"([^\"]+)\"");
            String wilayah = field(block, "wilayah:\\s*\"([^\"]+)\"");

            Camera c = new Camera();
            c.source = Src.KARANGANYAR;
            c.id = heads.get(i)[0];
            c.name = decode(heads.get(i)[1]).trim();
            c.slug = slug == null ? "" : slug;
            c.ket = wilayah == null || wilayah.isEmpty() ? "Diskominfo" : wilayah;
            c.lat = parseDouble(field(block, "lat:\\s*(-?[0-9]+(?:\\.[0-9]+)?)"));
            c.lng = parseDouble(field(block, "lng:\\s*(-?[0-9]+(?:\\.[0-9]+)?)"));
            c.liveType = "hls";
            c.liveUrl = hls == null ? "" : (hls.startsWith("http") ? hls : KRA_SITE + hls);
            c.pageUrl = KRA_SITE + "/#" + c.slug;
            boolean on = "online".equals(status);
            c.online = on;
            c.onlineResmi = on;
            if (!c.name.isEmpty()) out.add(c);
        }
        if (out.isEmpty()) throw new IOException("Daftar kamera Karanganyar kosong");
        return out;
    }

    /** API publik Pantau Boyolali: device_list JSON (nama, HLS, lat/lng, kecamatan). */
    private static List<Camera> loadBoyolali() throws Exception {
        Http.Res r = Http.get("https://pantau.boyolali.go.id/page/device_list",
                Http.h("Accept", "application/json"), 20000, true);
        if (!r.ok()) throw new IOException("Daftar Boyolali HTTP " + r.code);
        JSONArray arr;
        try {
            String txt = r.text().trim();
            if (txt.startsWith("[")) {
                arr = new JSONArray(txt);
            } else {
                JSONObject root = new JSONObject(txt);
                arr = root.optJSONArray("data");
                if (arr == null) throw new IOException("Format Boyolali tidak dikenal");
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("JSON Boyolali rusak: " + e.getMessage());
        }
        List<Camera> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Object del = o.opt("deleted_at");
            if (del instanceof String && !((String) del).isEmpty()
                    && !"null".equals(del)) continue;
            if (!"1".equals(o.optString("isactive", ""))) continue;
            String url = o.optString("url", "");
            if (url.isEmpty()) continue;
            Camera c = new Camera();
            c.source = Src.BOYOLALI;
            c.id = o.optString("id", String.valueOf(i + 1));
            c.name = o.optString("device", "Kamera " + c.id).trim();
            c.ket = o.optString("kecamatan", "Dishub Boyolali");
            c.lat = parseDouble(o.optString("latitude", ""));
            c.lng = parseDouble(o.optString("longitude", ""));
            c.liveType = "hls";
            c.liveUrl = url;
            c.pageUrl = "https://pantau.boyolali.go.id/";
            c.online = true;
            c.onlineResmi = true;
            if (!c.name.isEmpty()) out.add(c);
        }
        if (out.isEmpty()) throw new IOException("Daftar kamera Boyolali kosong");
        return out;
    }

    /** API Pemkab Klaten (Origin resmi wajib): cameras/home HLS per titik. */
    private static List<Camera> loadKlaten() throws Exception {
        Http.Res r = Http.get(
                "https://cctv-api.rpd.my.id/api/cameras/home?page=1&size=200",
                Http.h("Origin", "https://cctv.klaten.go.id",
                        "Referer", "https://cctv.klaten.go.id/",
                        "Accept", "application/json"),
                20000, true);
        if (!r.ok()) throw new IOException("API Klaten HTTP " + r.code);
        JSONArray arr;
        try {
            JSONObject root = new JSONObject(r.text());
            arr = root.optJSONArray("data");
            if (arr == null) throw new IOException("Format data Klaten tidak dikenal");
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("JSON Klaten rusak: " + e.getMessage());
        }
        List<Camera> filtered = new ArrayList<>();
        List<Camera> all = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String url = o.optString("url_stream", "");
            if (url.isEmpty()) continue;
            Camera c = new Camera();
            c.source = Src.KLATEN;
            c.id = o.optString("id", String.valueOf(i + 1));
            c.name = o.optString("name", "Kamera " + c.id).trim();
            JSONObject grp = o.optJSONObject("camera_group");
            c.ket = grp != null ? grp.optString("name", "Pemkab Klaten") : "Pemkab Klaten";
            c.lat = parseDouble(o.optString("latitude", ""));
            c.lng = parseDouble(o.optString("longitude", ""));
            c.liveType = "hls";
            c.liveUrl = url;
            c.pageUrl = "https://cctv.klaten.go.id/";
            c.online = null;
            if (!c.name.isEmpty()) all.add(c);
            if ("5".equals(String.valueOf(o.opt("domain_id")))) filtered.add(c);
        }
        List<Camera> out = !filtered.isEmpty() ? filtered : all;
        if (out.isEmpty()) throw new IOException("Daftar kamera Klaten kosong");
        return out;
    }

    /**
     * Sragen belum menyediakan daftar kamera web publik yang dapat dipantau per titik;
     * yang resmi adalah kanal YouTube Dishub Sragen (live multi-kamera ATCS).
     * Nama titik di bawah adalah lokasi ATCS Dishub &amp; CCTV Diskominfo Sragen yang
     * dipublikasikan Dishub — semuanya dibuka lewat live resmi yang sama,
     * tidak mengarang URL stream per titik.
     */
    private static List<Camera> loadSragen() {
        List<Camera> out = new ArrayList<>();
        String live = "https://www.youtube.com/@dishubsragenofficial/live";
        // Embed siaran terakhir channel resmi (pola embed YouTube per docs).
        // /live saat offline membuka halaman channel berisi video lama — embed
        // langsung jauh lebih bersih. Status live tetap dicek dari /live.
        String embed = "https://www.youtube.com/embed/9un71bTxT7M";

        Camera montage = new Camera();
        montage.source = Src.SRAGEN;
        montage.id = "live";
        montage.name = "Dishub Sragen (YouTube Live)";
        montage.ket = "YouTube resmi";
        montage.liveType = "youtube";
        montage.liveUrl = embed;
        montage.youtubeUrl = embed;
        montage.pageUrl = live;
        montage.online = null;
        out.add(montage);

        String[][] points = {
                {"Simpang Tiga Pungkruk", "ATCS Dishub"},
                {"Simpang Tiga Gambiran", "ATCS Dishub"},
                {"Simpang Tiga Beloran", "ATCS Dishub"},
                {"Simpang Tiga DKK", "ATCS Dishub"},
                {"Simpang Empat Poltas Kota", "ATCS Dishub"},
                {"Simpang Empat Alun-alun", "ATCS Dishub"},
                {"Simpang Empat Terminal Lama", "ATCS Dishub"},
                {"Simpang Empat Pilangsari", "ATCS Dishub"},
                {"Simpang Tiga Harmoni", "Diskominfo"},
                {"Simpang Empat SMPN 6 Sragen", "Diskominfo"},
                {"Simpang Empat Alun-alun Selatan", "Diskominfo"},
                {"Simpang Empat Spesial", "Diskominfo"},
                {"Persimpangan Meteor", "Diskominfo"},
        };
        for (String[] p : points) {
            Camera c = new Camera();
            c.source = Src.SRAGEN;
            c.id = p[0].toLowerCase(java.util.Locale.ROOT)
                    .replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
            c.name = p[0];
            c.ket = p[1] + " · via YouTube";
            c.liveType = "youtube";
            c.liveUrl = embed;
            c.youtubeUrl = embed;
            c.pageUrl = live;
            c.online = null;
            out.add(c);
        }
        // Satu kali cek live: semua entri memakai feed YouTube resmi yang sama,
        // jadi statusnya mengikuti isLiveNow dari halaman live channel.
        try {
            Http.Res r = Http.get(live, Http.h("Accept", "text/html"), 12000, false);
            boolean liveNow = r != null && r.ok()
                    && r.text().contains("\"isLiveNow\":true");
            if (r != null && r.ok()) {
                for (Camera c : out) {
                    c.online = liveNow;
                    c.onlineResmi = liveNow;
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static String field(String block, String regex) {
        Matcher m = Pattern.compile(regex).matcher(block);
        return m.find() ? m.group(1) : null;
    }

    private static double parseDouble(String s) {
        if (s == null) return Double.NaN;
        try {
            double v = Double.parseDouble(s.trim());
            return v == 0.0 ? Double.NaN : v;
        } catch (Exception e) {
            return Double.NaN;
        }
    }

    /* --------------------------------------------------------------- uji kamera */

    public static final class Result {
        public boolean ok;
        /** Bila true, kegagalan uji tidak membalik status resmi (mis. portal Solo LIVE). */
        public boolean keepOnline;
        public long ms;
        public int code;
        public String error;
        public Bitmap bmp;
    }

    public static Result test(Camera c) {
        Result out = new Result();
        Http.Res r;

        if ("hls".equals(c.liveType)) {
            java.util.Map<String, String> hdrs = Src.KARANGANYAR.equals(c.source)
                    ? Http.h("Referer", KRA_SITE + "/",
                            "Origin", KRA_SITE, "Accept", "application/vnd.apple.mpegurl")
                    : Http.h("Accept", "application/vnd.apple.mpegurl");
            boolean insecure = Src.BOYOLALI.equals(c.source) || Src.KLATEN.equals(c.source);
            r = Http.get(c.liveUrl, hdrs, 9000, insecure);
            out.code = r.code;
            out.ms = r.ms;
            String body = r.text();
            out.ok = r.error == null && r.code == 200 && body.contains("#EXTM3U");
            if (!out.ok) {
                out.error = r.error != null ? r.error
                        : (r.code == 200 ? "Playlist bukan HLS" : ("HTTP " + r.code));
            }
            return out;
        }

        if ("youtube".equals(c.liveType)) {
            String url = c.pageUrl == null ? WONO_PAGE : c.pageUrl;
            r = Http.get(url, Http.h("Accept", "text/html"), 12000, false);
            out.code = r.code;
            out.ms = r.ms;
            String body = r.text();
            out.ok = r.error == null && r.code == 200
                    && body.contains("\"isLiveNow\":true");
            if (!out.ok) {
                out.error = r.error != null ? r.error
                        : "Live YouTube sedang tidak siaran";
            }
            return out;
        }

        if ("iframe".equals(c.liveType)) {
            String url = c.pageUrl == null ? WONO_PAGE : c.pageUrl;
            r = Http.get(url, Http.h("Accept", "text/html"), 12000, false);
            out.code = r.code;
            out.ms = r.ms;
            if (Src.SRAGEN.equals(c.source)) {
                String body = r.text();
                out.ok = r.error == null && r.code == 200
                        && body.contains("\"isLiveNow\":true");
                if (!out.ok) {
                    out.error = r.error != null ? r.error
                            : "Live YouTube sedang tidak siaran";
                }
                return out;
            }
            out.ok = r.error == null && r.code > 0 && r.code < 500 && r.code != 404;
            if (!out.ok) out.error = r.error != null ? r.error : ("HTTP " + r.code);
            return out;
        }

        r = snapshot(c);
        out.code = r.code;
        out.ms = r.ms;
        if (r.error == null && r.ok() && ImageUtil.isJpeg(r.data)) {
            Bitmap b = ImageUtil.decode(r.data, 480);
            if (b != null) {
                out.bmp = b;
                out.ok = true;
                return out;
            }
        }
        out.ok = false;
        // Portal Solo menandai LIVE; thumbnail yang lambat/gagal dibuat server
        // tidak boleh membalik kamera LIVE menjadi "0 aktif" di aplikasi.
        if (Src.SOLO.equals(c.source) && c.onlineResmi == Boolean.TRUE) {
            out.keepOnline = true;
        }
        out.error = r.error != null ? r.error
                : (r.ok() ? "Bukan gambar kamera" : ("HTTP " + r.code));
        return out;
    }

    public static Http.Res snapshot(Camera c) {
        if (Src.SUKOHARJO.equals(c.source)) {
            String tok = token();
            if (tok == null) {
                Http.Res r = new Http.Res();
                r.error = "Token kamera gagal diambil";
                return r;
            }
            String url = SUKO_ZM + "/zm/cgi-bin/nph-zms?mode=single&monitor=" + enc(c.id)
                    + "&scale=100&maxfps=5&buffer=1000&token=" + enc(tok);
            return Http.get(url, Http.h("Referer", SUKO_REF, "Accept", "image/jpeg"), 9000, false);
        }

        // Solo
        String url = thumbnailSolo(c.name) + "?t=" + System.currentTimeMillis();
        return Http.get(url, Http.h("Referer", SOLO_REF, "Accept", "image/jpeg"), 12000, false);
    }

    /** Sama seperti pemutar web Dishub: skala penuh (100) agar tajam di layar HP. */
    public static String mjpegUrl(String id, String token) {
        return SUKO_ZM + "/zm/cgi-bin/nph-zms?mode=jpeg&monitor=" + enc(id)
                + "&scale=100&maxfps=5&buffer=1000&token=" + enc(token);
    }

    public static Map<String, String> sukoHeaders() {
        return Http.h("Referer", SUKO_REF, "Accept", "multipart/x-mixed-replace, image/jpeg");
    }

    public static String thumbnailSolo(String name) {
        return SOLO_SITE + "/stream/" + enc(name) + "/thumb.jpg";
    }

    public static List<Camera> demo() {
        return new ArrayList<>();
    }

    /* --------------------------------------------------------------- util */

    private static String attr(String block, String name) {
        Matcher m = Pattern.compile(name + "=\"([^\"]*)\"").matcher(block);
        return m.find() ? m.group(1) : null;
    }

    private static String uuid(String url) {
        Matcher m = Pattern.compile("([0-9a-fA-F-]{36})\\.html").matcher(url);
        if (m.find()) return m.group(1);
        String s = url.replaceAll("/+$", "");
        int i = s.lastIndexOf('/');
        return i >= 0 ? s.substring(i + 1) : s;
    }

    public static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return "";
        }
    }

    private static String decode(String s) {
        if (s == null) return "";
        return s.replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&#x27;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ");
    }
}
