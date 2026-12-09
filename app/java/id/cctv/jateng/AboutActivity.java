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
        tvBrain.setText("Memuat info…");
        new Thread(() -> {
            String text;
            try {
                StringBuilder sb = new StringBuilder();
                sb.append(CognitiveEngine.todayLabel()).append("\n");
                String wx = Weather.forCity(Src.SUKOHARJO, db);
                if (wx != null) sb.append("Sukoharjo: ").append(wx).append("\n");
                String wx2 = Weather.forCity(Src.SOLO, db);
                if (wx2 != null) sb.append("Solo: ").append(wx2).append("\n");
                String rec = CognitiveEngine.recommendNext(db.allCameras(), db);
                sb.append(rec.replace("Rekomendasi berikutnya:", "Tontonan berikutnya:"));
                text = sb.toString();
                if (announce) {
                    db.logReasoning("about-info", "", text);
                }
            } catch (Exception e) {
                text = "Info belum tersedia. Periksa internet lalu muat ulang.";
            }
            final String out = text;
            runOnUiThread(() -> {
                if (tvBrain != null) tvBrain.setText(out);
                if (announce) {
                    Toast.makeText(AboutActivity.this, "Info diperbarui.",
                            Toast.LENGTH_SHORT).show();
                }
            });
        }, "about-info").start();
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "Tidak dapat membuka tautan.", Toast.LENGTH_SHORT).show();
        }
    }
}
