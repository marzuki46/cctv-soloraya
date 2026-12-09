package id.cctv.jateng;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Smart Cognitive Reasoning &amp; Anti-Halusinasi Engine — berjalan lokal di HP.
 *
 * Prinsip anti-halusinasi (deterministik, tanpa LLM eksternal):
 *  1. Setiap klaim harus menunjuk fakta yang ada di SQLite / hasil uji Repo.
 *     Bila fakta tidak ada, engine menulis "belum terverifikasi" — tidak mengarang
 *     nama kamera, lokasi, waktu, atau angka ping.
 *  2. Waktu dikunci dari jam perangkat saat runtime (bukan tahun hard-code dari
 *     training data model): tahun, tanggal, dan selisih hanya dari CalendarNow.
 *  3. Inferensi dari nama (mis. kata "simpang" → konteks simpang) selalu dilabeli
 *     "inferensi dari nama titik", bukan fakta lapangan.
 *
 * Alur penalaran 2 tahap (Sequential Reasoning):
 *  Tahap 1 — Outline: konteks titik (fakta DB), status terverifikasi, pain point
 *            berdasarkan kata kunci nama, cek duplikasi terhadap memori topik.
 *  Tahap 2 — Eksekusi: ringkasan final hanya dari fakta Tahap 1 + rekomendasi
 *            berikutnya yang dipilih dari kandidat terverifikasi (ping terendah,
 *            belum lama ditonton). Hasil dicatat ke reasoning_log sebagai audit.
 */
public final class CognitiveEngine {

    private CognitiveEngine() {}

    public static final class Plan {
        public int year;
        public boolean clockSuspicious;
        public String todayLabel;
        public String topicHash;
        /** Tahap 1: arsitektur outline (konteks + pain point + cek duplikasi). */
        public String outlineStage1;
        /** Tahap 2: eksekusi grounded — hanya fakta tersimpan. */
        public String executionStage2;
        public String painPoint;
        public String recommendation;
        public boolean duplicateRisk;
        public int viewCount;
        public long lastViewedAt;
    }

    /* ------------------------------------------------------------ waktu aktual */

    public static int currentYear() {
        return Calendar.getInstance().get(Calendar.YEAR);
    }

    /** Jam perangkat tidak masuk akal (mis. masih 2020-an awal / masa depan jauh). */
    public static boolean isClockSuspicious() {
        int y = currentYear();
        return y < 2025 || y > 2100;
    }

    public static String todayLabel() {
        try {
            SimpleDateFormat f = new SimpleDateFormat(
                    "EEEE, d MMMM yyyy", new Locale("in", "ID"));
            return f.format(new Date());
        } catch (Exception e) {
            return new SimpleDateFormat("d/M/yyyy", Locale.US).format(new Date());
        }
    }

    /* ------------------------------------------------------------ topik */

    /** Normalisasi nama titik menjadi kunci topik yang stabil untuk cek duplikasi. */
    public static String normalizeTopic(String name) {
        if (name == null) return "";
        String s = name.toLowerCase(Locale.ROOT);
        s = s.replace("cctv", " ");
        s = s.replaceAll("[^a-z0-9]+", " ");
        s = s.replaceAll("\\s+", " ").trim();
        // Kata arah dipertahankan karena membedakan titik (mis. "krisak barat" != "krisak utara").
        return s;
    }

    public static String topicHash(String name) {
        String norm = normalizeTopic(name);
        if (norm.isEmpty()) return "";
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(norm.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8 && i < h.length; i++) {
                sb.append(String.format(Locale.US, "%02x", h[i] & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(norm.hashCode());
        }
    }

    /**
     * Pain point audiens berdasarkan kata kunci nama.
     * Ini INFERENSI dari nama, bukan fakta — pemanggil wajib melabelinya demikian.
     */
    public static String painPointFor(String name) {
        String n = " " + normalizeTopic(name) + " ";
        if (containsAny(n, "simpang", "perempatan", "pertigaan", "bundaran", "flyover", "underpass")) {
            return "potensi kepadatan & antrean kendaraan di persimpangan";
        }
        if (containsAny(n, "pasar", "terminal", "stasiun", "bandara", "mal", "pusat")) {
            return "keramaian pejalan kaki & kendaraan tidak teratur";
        }
        if (containsAny(n, "sekolah", "kampus", "universitas")) {
            return "keselamatan anak & mahasiswa saat jam masuk/pulang";
        }
        if (containsAny(n, "jembatan", "sungai", "waduk", "bendungan", "kali")) {
            return "pemantauan debit air, banjir, dan keamanan tepi sungai";
        }
        if (containsAny(n, "kantor", "dinas", "balai", "gedung", "dprd", "bkpsdm")) {
            return "keamanan aset & aktivitas di sekitar perkantoran";
        }
        if (containsAny(n, "jalan", "raya", "tol", "penghubung")) {
            return "kelancaran arus lalu lintas di ruas jalan";
        }
        if (containsAny(n, "tugu", "monumen", "alun", "lapangan", "taman")) {
            return "keramaian ruang publik & titik kumpul";
        }
        return "pemantauan lalu lintas & keamanan area sekitar titik";
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }

    /* ------------------------------------------------------------ penalaran 2 tahap */

    public static Plan plan(Camera c, CctvDatabase db) {
        Plan p = new Plan();
        p.year = currentYear();
        p.clockSuspicious = isClockSuspicious();
        p.todayLabel = todayLabel();
        if (c == null) {
            p.outlineStage1 = "Tanpa titik kamera: penalaran tidak dapat dibangun (anti-halusinasi).";
            p.executionStage2 = "Pilih kamera di Beranda terlebih dahulu agar rekomendasi grounded.";
            p.recommendation = "Belum ada kamera dipilih.";
            p.painPoint = "-";
            return p;
        }

        p.topicHash = topicHash(c.name);
        p.painPoint = painPointFor(c.name);
        String key = c.key();
        long now = System.currentTimeMillis();
        if (db != null) {
            p.viewCount = db.viewCount(key);
            p.lastViewedAt = db.lastViewedAt(key);
        }

        // --- Tahap 1: outline + cek duplikasi terhadap memori topik
        String dupeNote;
        if (db != null && p.viewCount >= 3 && p.lastViewedAt > 0
                && now - p.lastViewedAt < 24L * 60 * 60 * 1000L) {
            p.duplicateRisk = true;
            dupeNote = "duplikasi berisiko: titik ini ditonton " + p.viewCount
                    + "x dan terakhir <24 jam lalu";
        } else if (db != null && db.topicSeenOnOtherCamera(
                p.topicHash, key, now - 7L * 24 * 60 * 60 * 1000L)) {
            p.duplicateRisk = true;
            dupeNote = "topik serupa sudah muncul dari kamera lain dalam 7 hari terakhir";
        } else {
            dupeNote = "belum ada duplikasi terdeteksi pada memori topik";
        }

        StringBuilder o1 = new StringBuilder();
        o1.append("[").append(p.todayLabel).append("]\n");
        o1.append("1) Konteks titik: ").append(displayName(c))
                .append(" (").append(Src.label(c.source)).append(").\n");
        o1.append("2) Status terverifikasi: ").append(statusFactual(c)).append(".\n");
        o1.append("3) Pain point (inferensi dari nama titik): ").append(p.painPoint).append(".\n");
        o1.append("4) Cek duplikasi: ").append(dupeNote).append(".");
        p.outlineStage1 = o1.toString();

        // --- Tahap 2: eksekusi grounded saja (tanpa mengarang)
        StringBuilder o2 = new StringBuilder();
        if (c.online == Boolean.TRUE) {
            o2.append(displayName(c)).append(" terverifikasi online");
            if (c.pingMs != null) o2.append(" (ping ").append(c.pingMs).append(" ms)");
            o2.append(" pada uji terakhir.");
        } else if (c.online == Boolean.FALSE) {
            o2.append(displayName(c)).append(" belum merespons pada uji terakhir");
            if (c.pingError != null && !c.pingError.isEmpty()) {
                o2.append(" (").append(c.pingError).append(")");
            }
            o2.append(" — pantau berkala atau coba ping ulang.");
        } else {
            o2.append(displayName(c)).append(" statusnya belum terverifikasi"
                    + " — jalankan Ping untuk memastikan (engine tidak mengarang status).");
        }
        if (p.viewCount > 0) {
            o2.append(" Riwayat tontonan tersimpan: ").append(p.viewCount).append("x.");
        }
        p.executionStage2 = o2.toString();

        if (p.duplicateRisk && db != null) {
            p.recommendation = recommendNext(db.allCameras(), db);
        } else if (c.online == Boolean.TRUE) {
            p.recommendation = "Prioritas pantau: " + displayName(c)
                    + " — fokus pemantauan: " + p.painPoint + ".";
        } else {
            p.recommendation = "Tonton lewat tab Aktif setelah ping terverifikasi: "
                    + displayName(c) + ".";
        }

        if (db != null) {
            try {
                db.logReasoning("plan", p.topicHash,
                        p.executionStage2 + " | Rekomendasi: " + p.recommendation);
            } catch (Exception ignored) {
            }
        }
        return p;
    }

    private static String displayName(Camera c) {
        return c.name == null || c.name.trim().isEmpty() ? ("Kamera " + c.id) : c.name.trim();
    }

    private static String statusFactual(Camera c) {
        if (c.online == Boolean.TRUE) {
            return "online" + (c.pingMs != null ? " (ping " + c.pingMs + " ms)" : "");
        }
        if (c.online == Boolean.FALSE) {
            return "nonaktif pada uji terakhir"
                    + (c.pingError != null && !c.pingError.isEmpty() ? " (" + c.pingError + ")" : "");
        }
        return "belum terverifikasi";
    }

    /**
     * Rekomendasi berikutnya dari kandidat terverifikasi saja:
     * aktif + terpasang (enabled), ping terendah, diutamakan yang belum ditonton 24 jam.
     * Bila tidak ada kandidat, katakan terus terang — tidak mengarang kamera.
     */
    public static String recommendNext(List<Camera> cameras, CctvDatabase db) {
        if (cameras == null || cameras.isEmpty()) {
            return "Belum ada data kamera tersimpan. Buka Beranda dulu agar SQLite terisi, lalu minta analisis ulang.";
        }
        List<Camera> cand = new ArrayList<>();
        for (Camera c : cameras) {
            if (c.enabled && c.online == Boolean.TRUE) cand.add(c);
        }
        if (cand.isEmpty()) {
            return "Belum ada kamera terverifikasi online saat ini. Jalankan Ping di Beranda, lalu analisis ulang — engine tidak akan mengarang rekomendasi.";
        }
        Collections.sort(cand, (a, b) -> {
            long pa = a.pingMs == null ? Long.MAX_VALUE : a.pingMs;
            long pb = b.pingMs == null ? Long.MAX_VALUE : b.pingMs;
            return Long.compare(pa, pb);
        });
        long now = System.currentTimeMillis();
        Camera pick = null;
        for (Camera c : cand) {
            long last = db == null ? 0L : db.lastViewedAt(c.key());
            if (now - last > 24L * 60 * 60 * 1000L) {
                pick = c;
                break;
            }
        }
        if (pick == null) pick = cand.get(0);
        long last = db == null ? 0L : db.lastViewedAt(pick.key());
        StringBuilder sb = new StringBuilder();
        sb.append("Rekomendasi berikutnya: ").append(displayName(pick))
                .append(" (").append(Src.label(pick.source)).append(")");
        if (pick.pingMs != null) sb.append(" — ping terendah ").append(pick.pingMs).append(" ms");
        if (last == 0L) {
            sb.append(", belum pernah ditonton (dari memori SQLite)");
        } else if (now - last > 24L * 60 * 60 * 1000L) {
            sb.append(", belum ditonton dalam 24 jam terakhir (anti-duplikasi)");
        } else {
            sb.append(", tetapi semua kandidat baru saja ditonton — dipilih yang ping-nya terendah");
        }
        sb.append(".");
        return sb.toString();
    }
}
