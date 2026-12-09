package id.cctv.jateng;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Cuaca pengguna-facing dari Open-Meteo (gratis, tanpa API key) untuk koordinat
 * kamera / titik tengah kota. Hasil di-cache 30 menit di SQLite (settings);
 * bila jaringan gagal, cache terakhir dipakai dan diberi label "terakhir".
 * Tidak pernah mengarang cuaca: sumbernya selalu respons API / cache stempel waktu.
 */
public final class Weather {

    private static final long TTL_MS = 30 * 60 * 1000L;

    private Weather() {}

    public static String forCamera(Camera c, CctvDatabase db) {
        if (c == null) return null;
        if (c.hasCoords()) {
            String key = String.format(Locale.US, "geo_%.2f_%.2f", c.lat, c.lng);
            return summary(key, c.lat, c.lng, db);
        }
        return forCity(c.source, db);
    }

    public static String forCity(String source, CctvDatabase db) {
        double[] cent = Src.centroid(source);
        if (cent == null) return null;
        return summary("city_" + source, cent[0], cent[1], db);
    }

    private static String summary(String cacheKey, double lat, double lng, CctvDatabase db) {
        if (db != null) {
            try {
                String cached = db.getSetting("weather_sum_" + cacheKey, "");
                long at = 0;
                try {
                    at = Long.parseLong(db.getSetting("weather_at_" + cacheKey, "0"));
                } catch (Exception ignored) {
                }
                if (!cached.isEmpty() && System.currentTimeMillis() - at < TTL_MS) {
                    return cached;
                }
                String fresh = fetch(lat, lng);
                if (fresh != null) {
                    db.putSetting("weather_sum_" + cacheKey, fresh);
                    db.putSetting("weather_at_" + cacheKey,
                            String.valueOf(System.currentTimeMillis()));
                    return fresh;
                }
                if (!cached.isEmpty()) return cached + " (terakhir)";
            } catch (Exception ignored) {
                return fetch(lat, lng);
            }
        }
        return fetch(lat, lng);
    }

    private static String fetch(double lat, double lng) {
        String url = "https://api.open-meteo.com/v1/forecast?latitude="
                + String.format(Locale.US, "%.4f", lat)
                + "&longitude=" + String.format(Locale.US, "%.4f", lng)
                + "&current=temperature_2m,relative_humidity_2m,precipitation,weather_code,wind_speed_10m"
                + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                + "&forecast_days=1&timezone=Asia%2FJakarta";
        Http.Res r = Http.get(url, Http.h("Accept", "application/json"), 12000, false);
        if (r.error != null || !r.ok()) return null;
        try {
            JSONObject j = new JSONObject(r.text());
            JSONObject cur = j.optJSONObject("current");
            if (cur == null) return null;
            double temp = cur.optDouble("temperature_2m", Double.NaN);
            int code = cur.optInt("weather_code", -1);
            int humidity = cur.optInt("relative_humidity_2m", -1);

            int prob = -1;
            double tMax = Double.NaN;
            JSONObject daily = j.optJSONObject("daily");
            if (daily != null) {
                JSONArray probs = daily.optJSONArray("precipitation_probability_max");
                if (probs != null && probs.length() > 0 && !probs.isNull(0)) {
                    prob = probs.optInt(0, -1);
                }
                JSONArray maxs = daily.optJSONArray("temperature_2m_max");
                if (maxs != null && maxs.length() > 0) tMax = maxs.optDouble(0, Double.NaN);
            }

            StringBuilder sb = new StringBuilder();
            sb.append(emojiFor(code)).append(' ');
            if (!Double.isNaN(temp)) sb.append(Math.round(temp)).append("°C ");
            sb.append(descFor(code));
            if (prob >= 0) sb.append(" · peluang hujan ").append(prob).append('%');
            else if (code >= 51 && code <= 67 || code >= 80 && code <= 82) {
                sb.append(" · sedang/telah hujan");
            }
            if (humidity >= 0) sb.append(" · lembap ").append(humidity).append('%');
            if (!Double.isNaN(tMax)) sb.append(" · maks ").append(Math.round(tMax)).append("°C");
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    public static String emojiFor(int code) {
        if (code == 0) return "☀️";
        if (code == 1 || code == 2) return "🌤️";
        if (code >= 80 && code <= 82) return "🌦️";
        if (code >= 51 && code <= 67) return "🌧️";
        if (code >= 95) return "⛈️";
        if (code >= 71 && code <= 86) return "🌨️";
        return "☁️";
    }

    public static String descFor(int code) {
        switch (code) {
            case 0: return "Cerah";
            case 1: return "Cerah berawan";
            case 2: return "Cerah berawan";
            case 3: return "Berawan";
            case 45:
            case 48: return "Berkabut";
            case 51:
            case 53:
            case 55:
            case 56:
            case 57: return "Gerimis";
            case 61: return "Hujan ringan";
            case 63: return "Hujan sedang";
            case 65: return "Hujan deras";
            case 66:
            case 67: return "Hujan membeku";
            case 71:
            case 73:
            case 75:
            case 77:
            case 85:
            case 86: return "Salju";
            case 80: return "Hujan gerimis lokal";
            case 81: return "Hujan lokal";
            case 82: return "Hujan deras lokal";
            case 95: return "Badai petir";
            case 96:
            case 99: return "Badai petir & hujan es";
            default: return "Cuaca";
        }
    }
}
