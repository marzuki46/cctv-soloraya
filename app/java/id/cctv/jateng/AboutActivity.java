package id.cctv.jateng;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class AboutActivity extends Activity {

    private CctvDatabase db;
    private LinearLayout cityInfoBox;
    private TextView tvUpdateStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(0xFFFFFFFF);
        getWindow().setNavigationBarColor(0xFFF4F7FC);
        setContentView(R.layout.activity_about);
        db = CctvDatabase.get(this);

        findViewById(R.id.btnBackAbout).setOnClickListener(v -> finish());

        Button wa = findViewById(R.id.btnWa);
        wa.setOnClickListener(v -> openUrl(
                "https://wa.me/6282213028718?text="
                        + Repo.enc(getString(R.string.wa_chat))));

        findViewById(R.id.linkSite1).setOnClickListener(v ->
                openUrl("https://trimarzuki.my.id/"));
        findViewById(R.id.linkSite2).setOnClickListener(v ->
                openUrl("https://juki.eu.org/"));

        cityInfoBox = findViewById(R.id.cityInfoBox);
        tvUpdateStatus = findViewById(R.id.tvUpdateStatus);
        TextView tvVersion = findViewById(R.id.tvVersionAbout);
        String ver = Updater.currentVersionName(this);
        tvVersion.setText("CCTV Soloraya v" + ver
                + " · Dibuat oleh Tri Marzuki · Dibagikan gratis");
        if (tvUpdateStatus != null) {
            tvUpdateStatus.setText("Versi terpasang: v" + ver
                    + ". Ketuk Perbarui untuk memeriksa versi terbaru.");
        }

        findViewById(R.id.btnAnalyzeAbout).setOnClickListener(v -> buildCityInfo(true));
        findViewById(R.id.btnUpdateAbout).setOnClickListener(v ->
                UpdateFlow.check(this, tvUpdateStatus));

        buildCityInfo(false);
    }

    private static final class CityData {
        String src;
        String weather;
        int total;
        int on;
        int off;
        final List<String> groupLines = new ArrayList<>();
        final List<String> sampleNames = new ArrayList<>();
    }

    /** Accordion semua wilayah Soloraya: klik kota untuk cuaca + rincian kecamatan. */
    private void buildCityInfo(final boolean announce) {
        if (cityInfoBox == null) return;
        cityInfoBox.removeAllViews();
        cityInfoBox.addView(infoText("Memuat info wilayah…", 12f, "#C7D6EF", false));

        new Thread(() -> {
            final List<CityData> datas = new ArrayList<>();
            for (String src : Src.ALL) {
                CityData d = new CityData();
                d.src = src;
                List<Camera> cams = new ArrayList<>();
                try {
                    for (Camera c : db.allCamerasFor(src)) {
                        if (c.enabled) cams.add(c);
                    }
                } catch (Exception ignored) {
                }
                d.total = cams.size();
                Map<String, Integer> groups = new LinkedHashMap<>();
                for (Camera c : cams) {
                    if (c.online == Boolean.TRUE) d.on++;
                    else if (c.online == Boolean.FALSE) d.off++;
                    if (d.sampleNames.size() < 6 && c.name != null && !c.name.isEmpty()) {
                        d.sampleNames.add(c.name);
                    }
                    String ket = c.ket == null ? "" : c.ket.trim();
                    if (!ket.isEmpty()) {
                        String g = ket;
                        if (g.toLowerCase(java.util.Locale.ROOT).startsWith("kecamatan ")) {
                            g = g.substring("kecamatan ".length()).trim();
                        }
                        Integer n = groups.get(g);
                        groups.put(g, n == null ? 1 : n + 1);
                    }
                }
                boolean hasKecamatan = Src.BOYOLALI.equals(src) || Src.KARANGANYAR.equals(src);
                if (hasKecamatan && !groups.isEmpty()) {
                    List<Map.Entry<String, Integer>> sorted =
                            new ArrayList<>(groups.entrySet());
                    Collections.sort(sorted, (a, b) -> Integer.compare(b.getValue(), a.getValue()));
                    for (Map.Entry<String, Integer> e : sorted) {
                        d.groupLines.add("•  " + e.getKey() + " — " + e.getValue() + " titik");
                    }
                }
                try {
                    d.weather = Weather.forCity(src, db);
                } catch (Exception ignored) {
                }
                datas.add(d);
            }

            runOnUiThread(() -> {
                if (cityInfoBox == null) return;
                cityInfoBox.removeAllViews();
                if (datas.isEmpty()) {
                    cityInfoBox.addView(infoText("Info wilayah belum tersedia.", 12f, "#C7D6EF", false));
                    return;
                }
                for (int i = 0; i < datas.size(); i++) {
                    addCitySection(datas.get(i), i == 0);
                }
                if (announce) {
                    Toast.makeText(AboutActivity.this, "Info diperbarui.",
                            Toast.LENGTH_SHORT).show();
                }
            });
        }, "about-city-info").start();
    }

    private void addCitySection(final CityData d, boolean expanded) {
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);

        View divider = new View(this);
        divider.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        divider.setBackgroundColor(Color.parseColor("#33FFFFFF"));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        dlp.topMargin = dp(10);
        dlp.bottomMargin = dp(4);
        divider.setLayoutParams(dlp);
        section.addView(divider);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(8), 0, dp(8));
        header.setClickable(true);
        header.setFocusable(true);

        TextView emoji = new TextView(this);
        emoji.setText(cityEmoji(d.src));
        emoji.setTextSize(18f);
        emoji.setGravity(Gravity.CENTER);
        emoji.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(34)));
        header.addView(emoji);

        TextView name = new TextView(this);
        name.setText(Src.label(d.src));
        name.setTextColor(Color.WHITE);
        name.setTextSize(14f);
        name.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        nlp.leftMargin = dp(6);
        name.setLayoutParams(nlp);
        header.addView(name);

        TextView counts = new TextView(this);
        counts.setText(d.total + " titik");
        counts.setTextColor(Color.parseColor("#BFD9FF"));
        counts.setTextSize(11f);
        header.addView(counts);

        final TextView chevron = new TextView(this);
        chevron.setText("\u203a");
        chevron.setTextColor(Color.WHITE);
        chevron.setTextSize(20f);
        chevron.setPadding(dp(8), 0, 0, 0);
        chevron.setRotation(expanded ? 90f : 0f);
        header.addView(chevron);
        section.addView(header);

        final LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(36), dp(2), 0, dp(10));
        body.setVisibility(expanded ? View.VISIBLE : View.GONE);

        if (d.weather != null && !d.weather.isEmpty()) {
            body.addView(infoText(d.weather, 12.5f, "#D7E6FA", false));
        }
        String summary = d.total == 0
                ? "Belum dimuat — buka kota ini di Beranda dahulu."
                : (d.total + " titik · " + d.on + " aktif · " + d.off + " off");
        body.addView(infoText(summary, 12.5f, "#D7E6FA", true));

        if (!d.groupLines.isEmpty()) {
            body.addView(infoText("Per kecamatan", 12f, "#FFFFFF", true));
            for (String g : d.groupLines) {
                body.addView(infoText(g, 12f, "#C7D6EF", false));
            }
        } else if (!d.sampleNames.isEmpty()) {
            body.addView(infoText("Contoh titik pantau", 12f, "#FFFFFF", true));
            for (String n : d.sampleNames) {
                body.addView(infoText("•  " + n, 12f, "#C7D6EF", false));
            }
            if (d.total > d.sampleNames.size()) {
                body.addView(infoText("…dan " + (d.total - d.sampleNames.size())
                        + " titik lainnya di Beranda.", 11.5f, "#9FB6D8", false));
            }
        }
        section.addView(body);

        header.setOnClickListener(v -> {
            boolean nowVisible = body.getVisibility() != View.VISIBLE;
            body.setVisibility(nowVisible ? View.VISIBLE : View.GONE);
            chevron.animate().rotation(nowVisible ? 90f : 0f).setDuration(180).start();
        });

        cityInfoBox.addView(section);
    }

    private TextView infoText(String text, float sizeSp, String colorHex, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sizeSp);
        t.setTextColor(Color.parseColor(colorHex));
        t.setLineSpacing(dp(4), 1.15f);
        t.setPadding(0, dp(2), 0, dp(2));
        if (bold) {
            t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                    android.graphics.Typeface.NORMAL));
        }
        return t;
    }

    private static String cityEmoji(String src) {
        if (Src.SUKOHARJO.equals(src)) return "🏘️";
        if (Src.SOLO.equals(src)) return "🏙️";
        if (Src.WONOGIRI.equals(src)) return "⛰️";
        if (Src.KARANGANYAR.equals(src)) return "🏔️";
        if (Src.SRAGEN.equals(src)) return "🌾";
        if (Src.BOYOLALI.equals(src)) return "🥛";
        if (Src.KLATEN.equals(src)) return "🏺";
        return "📍";
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "Tidak dapat membuka tautan.", Toast.LENGTH_SHORT).show();
        }
    }
}
