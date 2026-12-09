package id.cctv.jateng;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.TextView;
import android.widget.Toast;

/** Alur UI tombol Perbarui yang dipakai Beranda, Pengaturan, dan Tentang. */
public final class UpdateFlow {

    private UpdateFlow() {}

    public static void check(final Activity act) {
        check(act, null);
    }

    public static void check(final Activity act, final TextView status) {
        if (act == null || act.isFinishing()) return;
        if (status != null) status.setText("Memeriksa GitHub Release terbaru…");
        Toast.makeText(act, "Memeriksa pembaruan…", Toast.LENGTH_SHORT).show();

        Updater.checkAsync(act, new Updater.Callback() {
            @Override
            public void onChecking() {
            }

            @Override
            public void onResult(final Updater.Info info, final String message) {
                act.runOnUiThread(() -> {
                    if (act.isFinishing()) return;
                    if (status != null) status.setText(message);
                    AlertDialog.Builder b = new AlertDialog.Builder(act);
                    b.setTitle(info.newer ? "Pembaruan tersedia" : "Perbarui Aplikasi");
                    String body = message;
                    if (info.notes != null && !info.notes.trim().isEmpty()) {
                        String notes = info.notes.trim();
                        if (notes.length() > 600) notes = notes.substring(0, 600) + "…";
                        body += "\n\nCatatan rilis:\n" + notes;
                    }
                    b.setMessage(body);
                    if (info.newer) {
                        b.setPositiveButton("Unduh & Pasang", (d, w) ->
                                Updater.downloadAndInstall(act, info, null));
                        b.setNeutralButton("Buka Release", (d, w) -> {
                            try {
                                act.startActivity(new android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse(info.pageUrl)));
                            } catch (Exception ignored) {
                            }
                        });
                    }
                    b.setNegativeButton("Tutup", null);
                    b.show();
                });
            }

            @Override
            public void onError(final String message) {
                act.runOnUiThread(() -> {
                    if (act.isFinishing()) return;
                    if (status != null) status.setText(message);
                    // Dialog persisten (bukan Toast sekilas) agar kegagalan terbaca jelas.
                    new AlertDialog.Builder(act)
                            .setTitle("Perbarui Aplikasi")
                            .setMessage(message)
                            .setPositiveButton("Tutup", null)
                            .show();
                });
            }
        });
    }
}
