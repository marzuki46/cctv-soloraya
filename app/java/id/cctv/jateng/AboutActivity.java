package id.cctv.jateng;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public class AboutActivity extends Activity {

    private CctvDatabase db;
    private TextView tvBrain;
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

        tvBrain = findViewById(R.id.tvBrainAbout);
        tvUpdateStatus = findViewById(R.id.tvUpdateStatus);
        TextView tvVersion = findViewById(R.id.tvVersionAbout);
        String ver = Updater.currentVersionName(this);
        tvVersion.setText("CCTV Soloraya v" + ver
                + " · Dibuat oleh Tri Marzuki · Dibagikan gratis");
        if (tvUpdateStatus != null) {
            tvUpdateStatus.setText("Versi terpasang: v" + ver
                    + ". Ketuk Perbarui untuk memeriksa GitHub Release terbaru.");
        }

        findViewById(R.id.btnAnalyzeAbout).setOnClickListener(v -> refreshBrain(true));
        findViewById(R.id.btnUpdateAbout).setOnClickListener(v ->
                UpdateFlow.check(this, tvUpdateStatus));

        refreshBrain(false);
    }

    private void refreshBrain(boolean announce) {
        if (tvBrain == null) return;
        try {
            List<Camera> cams = db.allCameras();
            String rec = CognitiveEngine.recommendNext(cams, db);
            StringBuilder sb = new StringBuilder();
            sb.append("1) Sinkronisasi Waktu Aktual — ")
                    .append(CognitiveEngine.todayLabel());
            if (CognitiveEngine.isClockSuspicious()) {
                sb.append(" ⚠️ Jam perangkat terdeteksi tidak wajar (tahun ")
                        .append(CognitiveEngine.currentYear()).append(").");
            } else {
                sb.append(" · tahun aktif ").append(CognitiveEngine.currentYear()).append(".");
            }
            sb.append("\n\n2) Memori Topik Jangka Panjang — ")
                    .append(cams.size()).append(" titik kamera tersimpan di SQLite, ")
                    .append(db.distinctTopicCount())
                    .append(" topik unik pernah ditonton. Rekomendasi menghindari duplikasi tontonan <24 jam.");
            sb.append("\n\n3) Perencanaan Outline 2 Tahap — Tahap 1 merancang konteks + pain point, "
                    + "Tahap 2 mengeksekusi hanya dari fakta SQLite/ping terverifikasi.");
            sb.append("\n\n").append(rec);
            tvBrain.setText(sb.toString());
            if (announce) {
                db.logReasoning("about-analyze", "",
                        "Analisis dari halaman Tentang: " + rec);
                Toast.makeText(this, "Analisis selesai (grounded dari SQLite).",
                        Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            tvBrain.setText("Otak aplikasi belum dapat membaca SQLite: " + e.getMessage()
                    + "\n\n1) Waktu dikunci dari jam perangkat. 2) Riwayat tersimpan lokal. "
                    + "3) Outline 2 tahap hanya memakai fakta tersimpan.");
        }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "Tidak dapat membuka tautan.", Toast.LENGTH_SHORT).show();
        }
    }
}
