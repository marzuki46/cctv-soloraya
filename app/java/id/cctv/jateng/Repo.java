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
    public static final String SOLO_PAGE = SOLO_SITE + "/index.php/cctv";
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
        return out;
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

            // Portal hanya merender <img thumb.jpg> untuk kamera yang benar-benar hidup.
            boolean hidup = block.contains("<img") && block.contains("thumb.jpg");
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

    private static List<Camera> loadWonogiri() {
        List<Camera> out = new ArrayList<>();
        try {
            Http.Res r = Http.get(WONO_PAGE, Http.h("Accept", "text/html"), 20000, true);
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

        if (out.isEmpty()) {
            for (String name : WONO_FALLBACK) {
                Camera c = new Camera();
                c.source = Src.WONOGIRI;
                c.id = name.replace(' ', '-').toLowerCase();
                c.name = name;
                c.ket = "Pemutar resmi";
                c.liveType = "iframe";
                c.liveUrl = WONO_PAGE;
                c.pageUrl = WONO_PAGE;
                c.online = null;
                out.add(c);
            }
        }
        return out;
    }

    private static final String[] WONO_FALLBACK = {
            "BKPSDM", "Disnaker", "DPRD", "Giri Krida Bakti", "Giriwono Utara",
            "GudangSeng Barat", "GudangSeng Timur", "Klampisan Selatan", "Krisak Barat",
            "Krisak Selatan", "Krisak Utara", "Ngadirojo Barat", "Ngadirojo Timur",
            "Pokoh Barat", "Pokoh Selatan", "Ponten Barat", "Ponten Selatan",
            "Ponten Timur", "Ponten Utara", "Simpang Giri Krida Bakti"
    };

    /* --------------------------------------------------------------- uji kamera */

    public static final class Result {
        public boolean ok;
        public long ms;
        public int code;
        public String error;
        public Bitmap bmp;
    }

    public static Result test(Camera c) {
        Result out = new Result();
        Http.Res r;

        if (Src.WONOGIRI.equals(c.source)) {
            String url = c.pageUrl == null ? WONO_PAGE : c.pageUrl;
            r = Http.get(url, Http.h("Accept", "text/html"), 8000, false);
            out.code = r.code;
            out.ms = r.ms;
            out.ok = r.error == null && r.code > 0 && r.code < 500 && r.code != 404;
            if (!out.ok) out.error = r.error != null ? r.error : ("HTTP " + r.code);
            return out;
        }

        r = snapshot(c);
        out.code = r.code;
        out.ms = r.ms;
        if (r.error == null && r.ok() && ImageUtil.isJpeg(r.data)) {
            Bitmap b = ImageUtil.decode(r.data, 640);
            if (b != null) {
                out.bmp = b;
                out.ok = true;
                return out;
            }
        }
        out.ok = false;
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
        return Http.get(url, Http.h("Referer", SOLO_REF, "Accept", "image/jpeg"), 6000, false);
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
