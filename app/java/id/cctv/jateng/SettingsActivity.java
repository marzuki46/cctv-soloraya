package id.cctv.jateng;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SettingsActivity extends Activity {

    private CctvDatabase db;
    private ExecutorService pool;
    private Handler ui;
    private LinearLayout content;
    private LinearLayout cameraList;
    private TextView tvBrain;
    private TextView tvDataInfo;
    private Button btnLoadCams;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(0xFF0A1424);
        getWindow().setNavigationBarColor(0xFF070D18);
        setContentView(R.layout.activity_settings);

        db = CctvDatabase.get(this);
        pool = Executors.newFixedThreadPool(3);
        ui = new Handler(Looper.getMainLooper());
        content = findViewById(R.id.settingsContent);

        findViewById(R.id.btnBackSettings).setOnClickListener(v -> finish());

        buildUi();
        refreshBrain();
        refreshDataInfo();
        populateCameras(db.allCameras());
    }

    @Override
    protected void onDestroy() {
        if (pool != null) pool.shutdownNow();
        super.onDestroy();
    }

    /* ------------------------------------------------------------ UI builder */

    private void buildUi() {
        content.removeAllViews();

        // --- Kota yang ditampilkan
        LinearLayout cityCard = card();
        cityCard.addView(section("Kota yang Ditampilkan"));
        cityCard.addView(body("Aktifkan kota yang ingin muncul sebagai tab di Beranda. "
                + "Kota nonaktif disembunyikan (relatif lebih ringan & fokus)."));
        for (final String s : Src.ALL) {
            boolean on = db.isCityEnabled(s);
            LinearLayout row = switchRow(Src.label(s),
                    s.equals(Src.SUKOHARJO) ? "Dishub Sukoharjo · MJPEG"
                            : s.equals(Src.SOLO) ? "ATCS Solo · FLV"
                            : "Smart City Wonogiri · Pemutar resmi",
                    on, (btn, checked) -> {
                        db.setCityEnabled(s, checked);
                        Toast.makeText(SettingsActivity.this,
                                Src.label(s) + (checked ? " ditampilkan" : " disembunyikan"),
                                Toast.LENGTH_SHORT).show();
                    });
            cityCard.addView(row);
        }
        content.addView(cityCard);

        // --- Kamera yang diaktifkan
        LinearLayout camCard = card();
        camCard.addView(section("Kamera yang Diaktifkan"));
        camCard.addView(body("Nonaktifkan kamera yang tidak perlu dipantau. "
                + "Kamera nonaktif tidak muncul di Beranda. Data tersimpan di SQLite HP ini."));
        btnLoadCams = ghostButton("Muat / Segarkan Data Kamera");
        btnLoadCams.setOnClickListener(v -> loadCameraData());
        camCard.addView(btnLoadCams);
        cameraList = new LinearLayout(this);
        cameraList.setOrientation(LinearLayout.VERTICAL);
        cameraList.setPadding(0, dp(8), 0, 0);
        camCard.addView(cameraList);
        content.addView(camCard);

        // --- Otak aplikasi
        LinearLayout brainCard = card();
        brainCard.addView(section("🧠 Otak Aplikasi — Smart Cognitive Engine"));
        tvBrain = body("");
        tvBrain.setTextColor(0xFFC7D6EF);
        brainCard.addView(tvBrain);
        Button analyze = ghostButton("Analisis Ulang Sekarang");
        analyze.setOnClickListener(v -> {
            refreshBrain();
            Toast.makeText(this, "Analisis selesai — hanya dari fakta SQLite & ping.",
                    Toast.LENGTH_SHORT).show();
        });
        brainCard.addView(analyze);
        content.addView(brainCard);

        // --- Data di HP
        LinearLayout dataCard = card();
        dataCard.addView(section("Data di HP (SQLite)"));
        tvDataInfo = body("");
        dataCard.addView(tvDataInfo);
        Button clear = ghostButton("Hapus Riwayat Tontonan & Log");
        clear.setOnClickListener(v -> {
            db.clearHistory();
            refreshDataInfo();
            refreshBrain();
            Toast.makeText(this, "Riwayat tontonan dibersihkan.", Toast.LENGTH_SHORT).show();
        });
        dataCard.addView(clear);
        content.addView(dataCard);

        // --- Pembaruan & Tentang
        LinearLayout updateCard = card();
        updateCard.addView(section("Pembaruan & Tentang"));
        updateCard.addView(body("Periksa GitHub Release terbaru. "
                + "Versi baru diunduh & dipasang lewat installer sistem Android."));
        Button upd = primaryButton("🔄 Perbarui ke Versi Terbaru");
        upd.setOnClickListener(v -> UpdateFlow.check(this));
        updateCard.addView(upd);
        Button about = ghostButton("Tentang & Promo — Tri Marzuki");
        about.setOnClickListener(v ->
                startActivity(new Intent(this, AboutActivity.class)));
        updateCard.addView(about);
        content.addView(updateCard);
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundResource(R.drawable.bg_card);
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        l.setLayoutParams(lp);
        return l;
    }

    private TextView section(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.parseColor("#EAF1FF"));
        t.setTextSize(15f);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        return t;
    }

    private TextView body(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.parseColor("#8FA1BD"));
        t.setTextSize(12.5f);
        t.setLineSpacing(0, 1.25f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        t.setLayoutParams(lp);
        return t;
    }

    private Button ghostButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor("#EAF1FF"));
        b.setTextSize(12.5f);
        b.setBackgroundResource(R.drawable.bg_btn_ghost);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(42));
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private Button primaryButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(13f);
        b.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        b.setBackgroundResource(R.drawable.bg_btn);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(44));
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private LinearLayout switchRow(String title, String desc, boolean checked,
                                   CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, 0);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(Color.parseColor("#EAF1FF"));
        t.setTextSize(13.5f);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        texts.addView(t);
        if (desc != null && !desc.isEmpty()) {
            TextView d = new TextView(this);
            d.setText(desc);
            d.setTextColor(Color.parseColor("#8FA1BD"));
            d.setTextSize(11.5f);
            texts.addView(d);
        }
        row.addView(texts);

        Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener(listener);
        row.addView(sw);
        return row;
    }

    /* ------------------------------------------------------------ data kamera */

    private void populateCameras(List<Camera> cameras) {
        if (cameraList == null) return;
        cameraList.removeAllViews();
        if (cameras == null || cameras.isEmpty()) {
            TextView hint = body("Belum ada data kamera di SQLite. "
                    + "Ketuk \"Muat / Segarkan Data Kamera\", atau buka kota di Beranda terlebih dahulu.");
            cameraList.addView(hint);
            return;
        }
        for (final String src : Src.ALL) {
            final List<Camera> group = new ArrayList<>();
            for (Camera c : cameras) if (src.equals(c.source)) group.add(c);
            if (group.isEmpty()) continue;

            TextView head = new TextView(this);
            head.setText(Src.label(src) + " · " + group.size() + " kamera");
            head.setTextColor(Color.parseColor("#3D9BFF"));
            head.setTextSize(12f);
            head.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                    android.graphics.Typeface.NORMAL));
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            hl.topMargin = dp(14);
            head.setLayoutParams(hl);
            cameraList.addView(head);

            for (final Camera c : group) {
                String meta = "#" + c.id
                        + (c.online == Boolean.TRUE ? " · online"
                        : c.online == Boolean.FALSE ? " · nonaktif" : " · belum terverifikasi")
                        + (c.pingMs != null ? " · " + c.pingMs + " ms" : "")
                        + (c.favorite ? " · ★ favorit" : "");
                LinearLayout row = switchRow(c.name, meta, c.enabled,
                        (btn, checked) -> {
                            c.enabled = checked;
                            pool.execute(() -> db.setCameraEnabled(c.key(), checked, c));
                        });
                cameraList.addView(row);
            }
        }
    }

    private void loadCameraData() {
        if (btnLoadCams != null) {
            btnLoadCams.setEnabled(false);
            btnLoadCams.setText("Memuat data kamera…");
        }
        Toast.makeText(this, "Memuat data kamera dari sumber resmi…",
                Toast.LENGTH_SHORT).show();
        pool.execute(() -> {
            StringBuilder err = new StringBuilder();
            int total = 0;
            for (String s : Src.ALL) {
                if (!db.isCityEnabled(s)) continue;
                try {
                    List<Camera> list = Repo.load(s);
                    db.saveAll(list);
                    total += list.size();
                } catch (Exception e) {
                    if (err.length() > 0) err.append("; ");
                    err.append(Src.label(s)).append(": ").append(e.getMessage());
                }
            }
            final int fTotal = total;
            final String fErr = err.toString();
            ui.post(() -> {
                if (btnLoadCams != null) {
                    btnLoadCams.setEnabled(true);
                    btnLoadCams.setText("Muat / Segarkan Data Kamera");
                }
                populateCameras(db.allCameras());
                refreshDataInfo();
                refreshBrain();
                if (fErr.isEmpty()) {
                    Toast.makeText(SettingsActivity.this,
                            "Selesai: " + fTotal + " kamera tersimpan di SQLite.",
                            Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(SettingsActivity.this,
                            "Sebagian gagal: " + fErr, Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    /* ------------------------------------------------------------ otak & info */

    private void refreshBrain() {
        if (tvBrain == null) return;
        try {
            List<Camera> cams = db.allCameras();
            StringBuilder sb = new StringBuilder();
            sb.append("Sinkronisasi waktu: ").append(CognitiveEngine.todayLabel());
            if (CognitiveEngine.isClockSuspicious()) {
                sb.append(" ⚠️ Tahun jam perangkat ").append(CognitiveEngine.currentYear())
                        .append(" terdeteksi tidak wajar.");
            } else {
                sb.append(" · tahun aktif ").append(CognitiveEngine.currentYear()).append(" ✓");
            }
            sb.append("\nMemori topik: ").append(db.distinctTopicCount())
                    .append(" topik unik · ").append(cams.size())
                    .append(" titik tersimpan di SQLite.");
            sb.append("\n").append(CognitiveEngine.recommendNext(cams, db));
            List<String> logs = db.recentReasoning(3);
            if (!logs.isEmpty()) {
                sb.append("\nLog penalaran terakhir:");
                for (String log : logs) sb.append("\n• ").append(log);
            }
            sb.append("\nPrinsip: hanya fakta SQLite/ping — tidak ada nama, waktu, atau angka karangan.");
            tvBrain.setText(sb.toString());
        } catch (Exception e) {
            tvBrain.setText("Engine belum dapat membaca SQLite: " + e.getMessage());
        }
    }

    private void refreshDataInfo() {
        if (tvDataInfo == null) return;
        try {
            int cams = db.allCameras().size();
            int favs = db.favoriteKeys().size();
            int topics = db.distinctTopicCount();
            tvDataInfo.setText(cams + " kamera tersimpan · " + favs
                    + " favorit · " + topics + " topik dalam memori tontonan.\n"
                    + "Database SQLite di penyimpanan internal aplikasi.");
        } catch (Exception e) {
            tvDataInfo.setText("Tidak dapat membaca database: " + e.getMessage());
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
