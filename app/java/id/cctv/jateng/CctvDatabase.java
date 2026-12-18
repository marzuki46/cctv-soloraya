package id.cctv.jateng;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Penyimpanan lokal di HP memakai SQLite (bukan SQLMap — SQLMap adalah alat
 * pengujian injeksi SQL, tidak dipakai untuk menyimpan data aplikasi).
 *
 * Tabel:
 *  - cameras        : salinan titik kamera dari API + status terakhir + favorit + aktif
 *  - settings       : kunci-nilai (kota aktif/terpasang, versi migrasi, dsb.)
 *  - view_history   : memori topik jangka panjang (riwayat tontonan untuk anti-duplikasi)
 *  - reasoning_log  : jejak penalaran CognitiveEngine (audit, tanpa data karangan)
 *
 * Semua query memakai parameter terikat (?), tidak ada concatenasi input pengguna.
 */
public final class CctvDatabase extends SQLiteOpenHelper {

    private static final String DB_NAME = "cctv_jateng.db";
    private static final int DB_VERSION = 3;

    private static CctvDatabase instance;

    public static synchronized CctvDatabase get(Context ctx) {
        if (instance == null) {
            instance = new CctvDatabase(ctx.getApplicationContext());
            instance.purgePortalFallback();
        }
        return instance;
    }

    /**
     * Buang baris fallback lama Wonogiri yang menunjuk ke halaman daftar portal
     * (bukan pemutar kamera). Baris semacam ini membuat ketuk kartu membuka
     * website yang bisa di-scroll, bukan video. Dijalankan sekali per proses.
     */
    private void purgePortalFallback() {
        try {
            getWritableDatabase().delete("cameras",
                    "source=? AND page_url LIKE ?",
                    new String[]{"wonogiri",
                            "https://smartcity.wonogirikab.go.id%"});
        } catch (Exception ignored) {
        }
    }

    private CctvDatabase(Context ctx) {
        super(ctx, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE cameras ("
                + "cam_key TEXT PRIMARY KEY,"
                + "source TEXT NOT NULL,"
                + "cam_id TEXT NOT NULL,"
                + "name TEXT NOT NULL,"
                + "online INTEGER,"
                + "ping_ms INTEGER,"
                + "enabled INTEGER NOT NULL DEFAULT 1,"
                + "favorite INTEGER NOT NULL DEFAULT 0,"
                + "lat REAL,"
                + "lng REAL,"
                + "youtube TEXT,"
                + "twitch TEXT,"
                + "live_type TEXT,"
                + "live_url TEXT,"
                + "page_url TEXT,"
                + "ket TEXT,"
                + "last_seen INTEGER NOT NULL DEFAULT 0,"
                + "updated_at INTEGER NOT NULL DEFAULT 0)");

        db.execSQL("CREATE TABLE settings ("
                + "key TEXT PRIMARY KEY,"
                + "value TEXT NOT NULL)");

        db.execSQL("CREATE TABLE view_history ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "cam_key TEXT NOT NULL,"
                + "source TEXT NOT NULL,"
                + "name TEXT NOT NULL,"
                + "topic_hash TEXT NOT NULL,"
                + "ping_ms INTEGER,"
                + "viewed_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE reasoning_log ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "created_at INTEGER NOT NULL,"
                + "year INTEGER NOT NULL,"
                + "stage TEXT NOT NULL,"
                + "context_hash TEXT NOT NULL,"
                + "summary TEXT NOT NULL)");

        db.execSQL("CREATE INDEX idx_cameras_source ON cameras(source)");
        db.execSQL("CREATE INDEX idx_history_viewed ON view_history(viewed_at DESC)");
        db.execSQL("CREATE INDEX idx_history_key ON view_history(cam_key)");
        db.execSQL("CREATE INDEX idx_history_hash ON view_history(topic_hash)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            // v2: koordinat publik Dishub (Sukoharjo) + embed YouTube/Twitch per kamera.
            db.execSQL("ALTER TABLE cameras ADD COLUMN lat REAL");
            db.execSQL("ALTER TABLE cameras ADD COLUMN lng REAL");
            db.execSQL("ALTER TABLE cameras ADD COLUMN youtube TEXT");
            db.execSQL("ALTER TABLE cameras ADD COLUMN twitch TEXT");
        }
        if (oldVersion < 3) {
            // v3: cache-first — simpan tipe & URL stream agar daftar dari SQLite
            // bisa langsung diputar/ditampilkan tanpa menunggu jaringan.
            db.execSQL("ALTER TABLE cameras ADD COLUMN live_type TEXT");
            db.execSQL("ALTER TABLE cameras ADD COLUMN live_url TEXT");
            db.execSQL("ALTER TABLE cameras ADD COLUMN page_url TEXT");
            db.execSQL("ALTER TABLE cameras ADD COLUMN ket TEXT");
        }
    }

    /* ------------------------------------------------------------ kamera */

    public synchronized void upsertCamera(Camera c) {
        if (c == null || c.source == null || c.id == null) return;
        SQLiteDatabase db = getWritableDatabase();
        String key = c.key();
        boolean enabled = true;
        boolean fav = c.favorite;
        Cursor cur = db.query("cameras",
                new String[]{"enabled", "favorite"},
                "cam_key=?", new String[]{key}, null, null, null, "1");
        try {
            if (cur.moveToFirst()) {
                enabled = cur.getInt(0) != 0;
                fav = cur.getInt(1) != 0;
            }
        } finally {
            cur.close();
        }

        ContentValues v = new ContentValues();
        v.put("cam_key", key);
        v.put("source", c.source);
        v.put("cam_id", c.id);
        v.put("name", c.name == null ? "" : c.name);
        v.put("online", c.online == null ? null : (c.online ? 1 : 0));
        v.put("ping_ms", c.pingMs == null ? null : c.pingMs);
        v.put("enabled", enabled ? 1 : 0);
        v.put("favorite", fav ? 1 : 0);
        v.put("lat", c.hasCoords() ? c.lat : null);
        v.put("lng", c.hasCoords() ? c.lng : null);
        v.put("youtube", c.youtubeUrl == null ? "" : c.youtubeUrl);
        v.put("twitch", c.twitchUrl == null ? "" : c.twitchUrl);
        v.put("live_type", c.liveType == null ? "" : c.liveType);
        v.put("live_url", c.liveUrl == null ? "" : c.liveUrl);
        v.put("page_url", c.pageUrl == null ? "" : c.pageUrl);
        v.put("ket", c.ket == null ? "" : c.ket);
        v.put("last_seen", System.currentTimeMillis());
        v.put("updated_at", System.currentTimeMillis());
        db.insertWithOnConflict("cameras", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public synchronized void saveAll(List<Camera> cameras) {
        if (cameras == null || cameras.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            // Hapus baris lama satu sumber yang tidak ada lagi di daftar segar
            // (mencegah duplikat/fallback basi menumpuk, mis. kamera Wonogiri).
            java.util.Map<String, Set<String>> keep = new java.util.HashMap<>();
            for (Camera c : cameras) {
                if (c == null || c.source == null || c.key() == null) continue;
                Set<String> s = keep.get(c.source);
                if (s == null) {
                    s = new HashSet<>();
                    keep.put(c.source, s);
                }
                s.add(c.key());
            }
            for (java.util.Map.Entry<String, Set<String>> e : keep.entrySet()) {
                Set<String> keys = e.getValue();
                if (keys.isEmpty()) continue;
                StringBuilder ph = new StringBuilder();
                for (int i = 0; i < keys.size(); i++) {
                    if (i > 0) ph.append(',');
                    ph.append('?');
                }
                db.delete("cameras", "source=? AND cam_key NOT IN (" + ph + ")",
                        concat(e.getKey(), keys));
            }
            for (Camera c : cameras) upsertCamera(c);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static String[] concat(String source, Set<String> keys) {
        String[] out = new String[keys.size() + 1];
        out[0] = source;
        int i = 1;
        for (String k : keys) out[i++] = k;
        return out;
    }

    public synchronized List<Camera> allCameras() {
        return queryCameras(null);
    }

    /** Daftar satu kota dari cache SQLite (untuk tampil instan saat Beranda dibuka). */
    public synchronized List<Camera> allCamerasFor(String source) {
        if (source == null) return new ArrayList<>();
        return queryCameras(source);
    }

    private List<Camera> queryCameras(String source) {
        List<Camera> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        String selection = source == null ? null : "source=?";
        String[] args = source == null ? null : new String[]{source};
        Cursor cur = db.query("cameras",
                new String[]{"cam_key", "source", "cam_id", "name", "online",
                        "ping_ms", "enabled", "favorite", "last_seen",
                        "lat", "lng", "youtube", "twitch",
                        "live_type", "live_url", "page_url", "ket"},
                selection, args, null, null, "name ASC", null);
        try {
            while (cur.moveToNext()) {
                Camera c = new Camera();
                c.source = cur.getString(1);
                c.id = cur.getString(2);
                c.name = cur.getString(3);
                if (!cur.isNull(4)) c.online = cur.getInt(4) != 0;
                if (!cur.isNull(5)) c.pingMs = cur.getLong(5);
                c.enabled = cur.getInt(6) != 0;
                c.favorite = cur.getInt(7) != 0;
                if (!cur.isNull(9)) c.lat = cur.getDouble(9);
                if (!cur.isNull(10)) c.lng = cur.getDouble(10);
                c.youtubeUrl = cur.isNull(11) ? "" : cur.getString(11);
                c.twitchUrl = cur.isNull(12) ? "" : cur.getString(12);
                c.liveType = cur.isNull(13) ? "" : cur.getString(13);
                c.liveUrl = cur.isNull(14) ? "" : cur.getString(14);
                c.pageUrl = cur.isNull(15) ? "" : cur.getString(15);
                c.ket = cur.isNull(16) ? "" : cur.getString(16);
                fillLiveDefaults(c);
                out.add(c);
            }
        } finally {
            cur.close();
        }
        return out;
    }

    /** Baris lama (v2) belum punya URL stream: reka dari pola sumbernya. */
    private static void fillLiveDefaults(Camera c) {
        if (c.liveType != null && !c.liveType.isEmpty()) return;
        if (Src.SUKOHARJO.equals(c.source)) {
            c.liveType = "mjpeg";
            c.liveUrl = c.id;
            if (c.pageUrl == null || c.pageUrl.isEmpty()) c.pageUrl = Repo.SUKO_SITE + "/";
        } else if (Src.SOLO.equals(c.source)) {
            c.liveType = "flv";
            if (c.liveUrl == null || c.liveUrl.isEmpty()) c.liveUrl = "";
            c.pageUrl = Repo.SOLO_PAGE;
        } else if (Src.WONOGIRI.equals(c.source)) {
            c.liveType = "iframe";
            if (c.liveUrl == null || c.liveUrl.isEmpty()) c.liveUrl = Repo.WONO_PAGE;
            if (c.pageUrl == null || c.pageUrl.isEmpty()) c.pageUrl = c.liveUrl;
        } else {
            c.liveType = "iframe";
        }
    }

    public synchronized Set<String> disabledCameraKeys() {
        Set<String> out = new HashSet<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor cur = db.query("cameras", new String[]{"cam_key"},
                "enabled=0", null, null, null, null, null);
        try {
            while (cur.moveToNext()) out.add(cur.getString(0));
        } finally {
            cur.close();
        }
        return out;
    }

    public synchronized boolean isCameraEnabled(String key) {
        if (key == null) return true;
        SQLiteDatabase db = getReadableDatabase();
        Cursor cur = db.query("cameras", new String[]{"enabled"},
                "cam_key=?", new String[]{key}, null, null, null, "1");
        try {
            if (!cur.moveToFirst()) return true; // belum dikenal = tampilkan
            return cur.getInt(0) != 0;
        } finally {
            cur.close();
        }
    }

    public synchronized void setCameraEnabled(String key, boolean enabled, Camera known) {
        if (key == null) return;
        if (known != null) {
            upsertCamera(known);
        }
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("enabled", enabled ? 1 : 0);
        v.put("updated_at", System.currentTimeMillis());
        int rows = db.update("cameras", v, "cam_key=?", new String[]{key});
        if (rows == 0 && known == null) {
            // Baris belum ada: buat stub minimal dari kunci "sumber:id".
            int sep = key.indexOf(':');
            String src = sep > 0 ? key.substring(0, sep) : Src.SUKOHARJO;
            String cid = sep > 0 ? key.substring(sep + 1) : key;
            Camera c = new Camera();
            c.source = src;
            c.id = cid;
            c.name = "Kamera " + cid;
            upsertCamera(c);
            db.update("cameras", v, "cam_key=?", new String[]{key});
        }
    }

    /* ------------------------------------------------------------ favorit */

    public synchronized Set<String> favoriteKeys() {
        Set<String> out = new HashSet<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor cur = db.query("cameras", new String[]{"cam_key"},
                "favorite=1", null, null, null, null, null);
        try {
            while (cur.moveToNext()) out.add(cur.getString(0));
        } finally {
            cur.close();
        }
        return out;
    }

    public synchronized void setFavorite(String key, boolean fav, Camera known) {
        if (key == null) return;
        if (known != null) upsertCamera(known);
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("favorite", fav ? 1 : 0);
        v.put("updated_at", System.currentTimeMillis());
        int rows = db.update("cameras", v, "cam_key=?", new String[]{key});
        if (rows == 0 && known == null) {
            int sep = key.indexOf(':');
            String src = sep > 0 ? key.substring(0, sep) : Src.SUKOHARJO;
            String cid = sep > 0 ? key.substring(sep + 1) : key;
            Camera c = new Camera();
            c.source = src;
            c.id = cid;
            c.name = "Kamera " + cid;
            upsertCamera(c);
            db.update("cameras", v, "cam_key=?", new String[]{key});
        }
    }

    /** Sekali jalan: pindahkan favorit lama dari SharedPreferences ke SQLite. */
    public synchronized int migrateFavorites(Set<String> legacy) {
        if (legacy == null || legacy.isEmpty()) return 0;
        if (!favoriteKeys().isEmpty()) return 0;
        int n = 0;
        for (String k : legacy) {
            setFavorite(k, true, null);
            n++;
        }
        return n;
    }

    /* ------------------------------------------------------------ kota */

    public synchronized boolean isCityEnabled(String source) {
        if (source == null) return true;
        String v = getSetting("city_enabled_" + source, "1");
        return !"0".equals(v);
    }

    public synchronized void setCityEnabled(String source, boolean enabled) {
        if (source == null) return;
        putSetting("city_enabled_" + source, enabled ? "1" : "0");
    }

    public synchronized String getSetting(String key, String def) {
        SQLiteDatabase db = getReadableDatabase();
        Cursor cur = db.query("settings", new String[]{"value"},
                "key=?", new String[]{key}, null, null, null, "1");
        try {
            return cur.moveToFirst() ? cur.getString(0) : def;
        } finally {
            cur.close();
        }
    }

    public synchronized void putSetting(String key, String value) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("key", key);
        v.put("value", value == null ? "" : value);
        db.insertWithOnConflict("settings", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    /* ------------------------------------------------------------ riwayat */

    public synchronized void recordView(Camera c, String topicHash) {
        if (c == null) return;
        upsertCamera(c);
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("cam_key", c.key());
        v.put("source", c.source == null ? "" : c.source);
        v.put("name", c.name == null ? "" : c.name);
        v.put("topic_hash", topicHash == null ? "" : topicHash);
        v.put("ping_ms", c.pingMs);
        v.put("viewed_at", System.currentTimeMillis());
        db.insert("view_history", null, v);
    }

    public synchronized int viewCount(String camKey) {
        if (camKey == null) return 0;
        SQLiteDatabase db = getReadableDatabase();
        Cursor cur = db.query("view_history", new String[]{"COUNT(*)"},
                "cam_key=?", new String[]{camKey}, null, null, null, null);
        try {
            return cur.moveToFirst() ? cur.getInt(0) : 0;
        } finally {
            cur.close();
        }
    }

    public synchronized long lastViewedAt(String camKey) {
        if (camKey == null) return 0L;
        SQLiteDatabase db = getReadableDatabase();
        Cursor cur = db.query("view_history", new String[]{"MAX(viewed_at)"},
                "cam_key=?", new String[]{camKey}, null, null, null, null);
        try {
            return cur.moveToFirst() && !cur.isNull(0) ? cur.getLong(0) : 0L;
        } finally {
            cur.close();
        }
    }

    public static final class ViewRecord {
        public String camKey;
        public String source;
        public String name;
        public String topicHash;
        public long pingMs = -1L;
        public long viewedAt;
    }

    public synchronized List<ViewRecord> recentViews(int limit) {
        List<ViewRecord> out = new ArrayList<>();
        int lim = Math.max(1, Math.min(limit, 200));
        SQLiteDatabase db = getReadableDatabase();
        Cursor cur = db.query("view_history",
                new String[]{"cam_key", "source", "name", "topic_hash", "ping_ms", "viewed_at"},
                null, null, null, null, "viewed_at DESC", String.valueOf(lim));
        try {
            while (cur.moveToNext()) {
                ViewRecord r = new ViewRecord();
                r.camKey = cur.getString(0);
                r.source = cur.getString(1);
                r.name = cur.getString(2);
                r.topicHash = cur.getString(3);
                if (!cur.isNull(4)) r.pingMs = cur.getLong(4);
                r.viewedAt = cur.getLong(5);
                out.add(r);
            }
        } finally {
            cur.close();
        }
        return out;
    }

    public synchronized int distinctTopicCount() {
        SQLiteDatabase db = getReadableDatabase();
        Cursor cur = db.query(true, "view_history", new String[]{"topic_hash"},
                "topic_hash<>''", null, null, null, null, null);
        try {
            return cur.getCount();
        } finally {
            cur.close();
        }
    }

    /** True bila topik ini pernah ditonton lewat kamera lain dalam jendela waktu tertentu. */
    public synchronized boolean topicSeenOnOtherCamera(String topicHash, String excludeKey,
                                                        long sinceMillis) {
        if (topicHash == null || topicHash.isEmpty()) return false;
        SQLiteDatabase db = getReadableDatabase();
        Cursor cur = db.query("view_history", new String[]{"cam_key"},
                "topic_hash=? AND cam_key<>? AND viewed_at>=?",
                new String[]{topicHash, excludeKey == null ? "" : excludeKey,
                        String.valueOf(sinceMillis)},
                null, null, null, "1");
        try {
            return cur.moveToFirst();
        } finally {
            cur.close();
        }
    }

    public synchronized void clearHistory() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("view_history", null, null);
        db.delete("reasoning_log", null, null);
    }

    /* ------------------------------------------------------------ log penalaran */

    public synchronized void logReasoning(String stage, String contextHash, String summary) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("created_at", System.currentTimeMillis());
        v.put("year", java.util.Calendar.getInstance().get(java.util.Calendar.YEAR));
        v.put("stage", stage == null ? "" : stage);
        v.put("context_hash", contextHash == null ? "" : contextHash);
        v.put("summary", summary == null ? "" : summary);
        db.insert("reasoning_log", null, v);
    }

    public synchronized List<String> recentReasoning(int limit) {
        List<String> out = new ArrayList<>();
        int lim = Math.max(1, Math.min(limit, 50));
        SQLiteDatabase db = getReadableDatabase();
        Cursor cur = db.query("reasoning_log",
                new String[]{"created_at", "stage", "summary"},
                null, null, null, null, "created_at DESC", String.valueOf(lim));
        try {
            while (cur.moveToNext()) {
                out.add(cur.getString(1) + " — " + cur.getString(2));
            }
        } finally {
            cur.close();
        }
        return out;
    }
}
