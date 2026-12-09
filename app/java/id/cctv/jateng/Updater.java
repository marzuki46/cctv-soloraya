package id.cctv.jateng;

import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tombol "Perbarui": memeriksa GitHub Release terbaru di
 * https://github.com/marzuki46/cctv-soloraya/releases
 * lalu (dengan persetujuan pengguna) mengunduh aset .apk dan membuka installer.
 *
 * Anti-halusinasi: versi dibandingkan dari tag release vs versionName terpasang;
 * unduhan hanya dari URL aset resmi API GitHub release tersebut.
 */
public final class Updater {

    public static final String REPO = "marzuki46/cctv-soloraya";
    public static final String REPO_URL = "https://github.com/" + REPO;
    public static final String LATEST_API =
            "https://api.github.com/repos/" + REPO + "/releases/latest";

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);

    private Updater() {}

    public static final class Info {
        public String tag = "";
        public String version = "";
        public String notes = "";
        public String pageUrl = REPO_URL + "/releases";
        public String apkName = "";
        public String apkUrl = "";
        public long apkSize;
        public boolean newer;
        public String currentVersion = "";
    }

    public interface Callback {
        void onChecking();

        void onResult(Info info, String message);

        void onError(String message);
    }

    public static String currentVersionName(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (Exception e) {
            return "";
        }
    }

    public static int compareVersions(String a, String b) {
        int[] pa = parseVersion(a);
        int[] pb = parseVersion(b);
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int x = i < pa.length ? pa[i] : 0;
            int y = i < pb.length ? pb[i] : 0;
            if (x != y) return x < y ? -1 : 1;
        }
        return 0;
    }

    private static int[] parseVersion(String v) {
        if (v == null) return new int[0];
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        String[] parts = s.split("[^0-9]+");
        java.util.List<Integer> out = new java.util.ArrayList<>();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            try {
                out.add(Integer.parseInt(p));
            } catch (Exception ignored) {
            }
        }
        int[] r = new int[out.size()];
        for (int i = 0; i < out.size(); i++) r[i] = out.get(i);
        return r;
    }

    public static void checkAsync(final Context ctx, final Callback cb) {
        final Context app = ctx.getApplicationContext();
        if (cb != null) cb.onChecking();
        POOL.execute(() -> {
            try {
                Http.Res r = Http.get(LATEST_API,
                        Http.h("Accept", "application/vnd.github+json",
                                "X-GitHub-Api-Version", "2022-11-28"),
                        15000, false);
                if (r.error != null || r.code != 200) {
                    Log.e("CCTV-Updater", "HTTP " + r.code + " error=" + r.error);
                    if (cb != null) {
                        cb.onError("Tidak dapat memeriksa pembaruan (HTTP " + r.code
                                + (r.error != null ? " · " + r.error : "") + ")."
                                + " Periksa internet, lalu coba lagi.");
                    }
                    return;
                }
                JSONObject j = new JSONObject(r.text());
                Info info = new Info();
                info.tag = j.optString("tag_name", "");
                info.version = info.tag;
                info.notes = j.optString("body", "");
                String html = j.optString("html_url", "");
                if (!html.isEmpty()) info.pageUrl = html;
                info.currentVersion = currentVersionName(app);

                JSONArray assets = j.optJSONArray("assets");
                if (assets != null) {
                    JSONObject best = null;
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.optJSONObject(i);
                        if (a == null) continue;
                        String name = a.optString("name", "");
                        if (!name.toLowerCase(Locale.ROOT).endsWith(".apk")) continue;
                        if (best == null
                                || name.toLowerCase(Locale.ROOT).contains("cctv")) {
                            best = a;
                            if (name.toLowerCase(Locale.ROOT).contains("cctv")) break;
                        }
                    }
                    if (best != null) {
                        info.apkName = best.optString("name", "");
                        info.apkUrl = best.optString("browser_download_url", "");
                        info.apkSize = best.optLong("size", 0L);
                    }
                }

                String remote = info.version;
                info.newer = !remote.isEmpty()
                        && compareVersions(remote, info.currentVersion) > 0
                        && !info.apkUrl.isEmpty();

                String msg;
                if (info.newer) {
                    msg = "Versi terbaru " + info.tag + " tersedia"
                            + (info.apkSize > 0
                            ? " (" + String.format(Locale.US, "%.2f MB", info.apkSize / 1048576.0) + ")"
                            : "")
                            + ". Terpasang sekarang: v" + info.currentVersion + ".";
                } else if (info.apkUrl.isEmpty()) {
                    msg = "Rilis terbaru " + (info.tag.isEmpty() ? "belum ada" : info.tag)
                            + " belum menyediakan APK. Terpasang: v" + info.currentVersion + ".";
                } else {
                    msg = "Sudah versi terbaru (v" + info.currentVersion
                            + ", rilis " + info.tag + ").";
                }
                if (cb != null) cb.onResult(info, msg);
                Log.i("CCTV-Updater", "check ok tag=" + info.tag
                        + " current=" + info.currentVersion + " newer=" + info.newer);
            } catch (Exception e) {
                Log.e("CCTV-Updater", "check gagal: " + e.getMessage(), e);
                if (cb != null) {
                    cb.onError("Pemeriksaan pembaruan gagal: " + e.getMessage());
                }
            }
        });
    }

    public interface Progress {
        void onProgress(int percent);
    }

    public interface Done {
        void onDone(File apk, String error);
    }

    /** Unduh APK release ke cache. Harus dipanggil dari background thread. */
    public static File downloadApk(Context ctx, Info info, Progress progress)
            throws Exception {
        if (info == null || info.apkUrl == null || info.apkUrl.isEmpty()) {
            throw new Exception("URL APK kosong");
        }
        File dir = ApkFileProvider.updatesDir(ctx);
        String name = info.apkName == null || info.apkName.isEmpty()
                ? "cctv-update.apk" : info.apkName;
        name = name.replace("/", "_").replace("..", "_");
        File out = new File(dir, name);
        File tmp = new File(dir, name + ".part");
        if (tmp.exists()) tmp.delete();

        HttpURLConnection c = (HttpURLConnection) new URL(info.apkUrl).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setRequestProperty("User-Agent", Http.UA);
        c.setRequestProperty("Accept", "application/octet-stream,*/*");
        try {
            int code = c.getResponseCode();
            if (code < 200 || code >= 400) {
                throw new Exception("Unduhan gagal (HTTP " + code + ")");
            }
            long total = c.getContentLengthLong();
            InputStream in = c.getInputStream();
            FileOutputStream fos = new FileOutputStream(tmp);
            try {
                byte[] buf = new byte[16 * 1024];
                long done = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    fos.write(buf, 0, n);
                    done += n;
                    if (progress != null && total > 0) {
                        progress.onProgress((int) Math.min(100, done * 100 / total));
                    }
                }
            } finally {
                fos.flush();
                fos.close();
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
            if (out.exists()) out.delete();
            if (!tmp.renameTo(out)) throw new Exception("Gagal menyimpan APK unduhan");
            return out;
        } finally {
            c.disconnect();
        }
    }

    public static boolean canInstallApps(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return true;
        try {
            return ctx.getPackageManager().canRequestPackageInstalls();
        } catch (Exception e) {
            return false;
        }
    }

    public static void requestInstallPermission(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + ctx.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception ignored) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
            } catch (Exception ignored2) {
            }
        }
    }

    public static boolean openInstaller(Context ctx, File apk) {
        try {
            Uri uri = ApkFileProvider.uriFor(ctx, apk);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Download di background dengan dialog progres, lalu buka installer. Pakai dari UI thread. */
    public static void downloadAndInstall(final android.app.Activity act,
                                          final Info info, final Runnable afterError) {
        if (!canInstallApps(act)) {
            requestInstallPermission(act);
            if (afterError != null) afterError.run();
            return;
        }
        final ProgressDialog dlg = new ProgressDialog(act);
        dlg.setTitle("Mengunduh pembaruan");
        dlg.setMessage(info.tag + " · " + info.apkName);
        dlg.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        dlg.setIndeterminate(info.apkSize <= 0);
        dlg.setMax(100);
        dlg.setCanceledOnTouchOutside(false);
        final android.os.Handler ui = new android.os.Handler(
                android.os.Looper.getMainLooper());
        dlg.show();
        POOL.execute(() -> {
            try {
                File apk = downloadApk(act, info, pct -> ui.post(() -> {
                    dlg.setIndeterminate(false);
                    dlg.setProgress(pct);
                }));
                ui.post(() -> {
                    try {
                        dlg.dismiss();
                    } catch (Exception ignored) {
                    }
                    if (!canInstallApps(act)) {
                        requestInstallPermission(act);
                        if (afterError != null) afterError.run();
                        return;
                    }
                    if (!openInstaller(act, apk)) {
                        android.widget.Toast.makeText(act,
                                "Installer tidak ditemukan. Buka release di browser.",
                                android.widget.Toast.LENGTH_LONG).show();
                        try {
                            act.startActivity(new Intent(Intent.ACTION_VIEW,
                                    Uri.parse(info.pageUrl)));
                        } catch (Exception ignored) {
                        }
                    }
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    try {
                        dlg.dismiss();
                    } catch (Exception ignored) {
                    }
                    android.widget.Toast.makeText(act,
                            "Unduhan gagal: " + e.getMessage(),
                            android.widget.Toast.LENGTH_LONG).show();
                    if (afterError != null) afterError.run();
                });
            }
        });
    }
}
