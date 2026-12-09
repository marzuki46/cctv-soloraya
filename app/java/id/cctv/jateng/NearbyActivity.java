package id.cctv.jateng;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * CCTV Terdekat: izin lokasi pengguna → jarak haversine ke kamera berkoordinat
 * (saat ini publik hanya Sukoharjo yang menyediakan lat/lng per titik).
 * Solo/Wonogiri tidak dikarang koordinatnya — dijelaskan apa adanya di UI.
 */
public class NearbyActivity extends Activity {

    private static final int REQ_LOCATION = 42;

    private CctvDatabase db;
    private ExecutorService pool;
    private Handler ui;
    private TextView tvLocStatus;
    private TextView tvInfo;
    private LinearLayout listBox;
    private MapPointsView mapView;

    private LocationManager lm;
    private Location best;
    private LocationListener listener;
    private final Runnable locateTimeout = () -> {
        stopLocating();
        if (best != null) {
            onGotLocation(best);
        } else {
            if (tvLocStatus != null) {
                tvLocStatus.setText("Lokasi belum tersedia — aktifkan GPS/ketuk pin lagi. "
                        + "(Emulator: adb emu geo fix <lng> <lat>)");
            }
            build(null);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(0xFFFFFFFF);
        getWindow().setNavigationBarColor(0xFFF4F7FC);
        setContentView(R.layout.activity_nearby);

        db = CctvDatabase.get(this);
        pool = Executors.newFixedThreadPool(2);
        ui = new Handler(Looper.getMainLooper());
        lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);

        tvLocStatus = findViewById(R.id.tvLocStatus);
        tvInfo = findViewById(R.id.tvNearbyInfo);
        listBox = findViewById(R.id.nearbyList);
        mapView = findViewById(R.id.mapView);

        findViewById(R.id.btnBackNearby).setOnClickListener(v -> finish());
        findViewById(R.id.btnLocRefresh).setOnClickListener(v -> ensurePermissionOrFetch());

        ensurePermissionOrFetch();
    }

    @Override
    protected void onDestroy() {
        stopLocating();
        if (pool != null) pool.shutdownNow();
        super.onDestroy();
    }

    /* ------------------------------------------------------------ izin & lokasi */

    private boolean hasLocationPermission() {
        if (android.os.Build.VERSION.SDK_INT < 23) return true;
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED;
    }

    private void ensurePermissionOrFetch() {
        if (android.os.Build.VERSION.SDK_INT >= 23 && !hasLocationPermission()) {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
            if (tvLocStatus != null) tvLocStatus.setText("Meminta izin lokasi…");
            build(null);
            return;
        }
        fetchLocation();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_LOCATION) return;
        boolean granted = grantResults.length > 0;
        for (int r : grantResults) if (r != PackageManager.PERMISSION_GRANTED) granted = false;
        if (granted) {
            fetchLocation();
        } else {
            if (tvLocStatus != null) {
                tvLocStatus.setText("Izin lokasi ditolak — jarak tidak dapat dihitung. "
                        + "Ketuk pin untuk meminta izin lagi.");
            }
            build(null);
        }
    }

    private Location pickLastKnown() {
        if (lm == null) return null;
        Location bestLoc = null;
        String[] providers = {LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER};
        for (String p : providers) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (bestLoc == null || l.getTime() > bestLoc.getTime())) {
                    bestLoc = l;
                }
            } catch (Exception ignored) {
            }
        }
        return bestLoc;
    }

    private void fetchLocation() {
        if (tvLocStatus != null) tvLocStatus.setText("Mencari lokasi kamu…");
        best = pickLastKnown();
        if (best != null && System.currentTimeMillis() - best.getTime() < 5 * 60 * 1000L) {
            onGotLocation(best);
            return;
        }
        stopLocating();
        listener = new LocationListener() {
            @Override
            public void onLocationChanged(Location loc) {
                if (loc == null) return;
                if (best == null || loc.getTime() > best.getTime()) best = loc;
                stopLocating();
                onGotLocation(best);
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(String provider) {
            }

            @Override
            public void onProviderDisabled(String provider) {
            }
        };
        try {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0, 0, listener,
                        Looper.getMainLooper());
            }
        } catch (Exception ignored) {
        }
        try {
            lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 0, 0, listener,
                    Looper.getMainLooper());
        } catch (Exception ignored) {
        }
        ui.postDelayed(locateTimeout, 9000);
    }

    private void stopLocating() {
        ui.removeCallbacks(locateTimeout);
        if (lm != null && listener != null) {
            try {
                lm.removeUpdates(listener);
            } catch (Exception ignored) {
            }
        }
        listener = null;
    }

    private void onGotLocation(Location loc) {
        if (loc == null) return;
        best = loc;
        String acc = loc.hasAccuracy()
                ? " · akurasi ±" + Math.round(loc.getAccuracy()) + " m" : "";
        if (tvLocStatus != null) {
            tvLocStatus.setText(String.format(Locale.US, "Lokasi: %.5f, %.5f%s",
                    loc.getLatitude(), loc.getLongitude(), acc));
        }
        build(loc);
    }

    /* ------------------------------------------------------------ daftar */

    private static final class NearItem {
        Camera camera;
        double distanceKm = Double.NaN;
    }

    private void build(final Location loc) {
        pool.execute(() -> {
            final List<Camera> all = db.allCameras();
            final List<NearItem> items = new ArrayList<>();
            int withCoords = 0;
            for (Camera c : all) {
                if (!c.enabled) continue;
                if (!c.hasCoords()) continue;
                withCoords++;
                NearItem ni = new NearItem();
                ni.camera = c;
                if (loc != null) {
                    ni.distanceKm = haversineKm(loc.getLatitude(), loc.getLongitude(),
                            c.lat, c.lng);
                }
                items.add(ni);
            }
            if (loc != null) {
                Collections.sort(items, (a, b) -> Double.compare(
                        Double.isNaN(a.distanceKm) ? Double.MAX_VALUE : a.distanceKm,
                        Double.isNaN(b.distanceKm) ? Double.MAX_VALUE : b.distanceKm));
            } else {
                Collections.sort(items, (a, b) ->
                        a.camera.name.compareToIgnoreCase(b.camera.name));
            }
            final int fWith = withCoords;
            final int fTotal = all.size();
            ui.post(() -> populate(items, loc, fWith, fTotal));
        });
    }

    private void populate(List<NearItem> items, Location loc, int withCoords, int total) {
        listBox.removeAllViews();

        if (tvInfo != null) {
            if (total == 0) {
                tvInfo.setText("Belum ada data kamera di SQLite. Buka Beranda dulu "
                        + "(tab Sukoharjo) agar titik & koordinatnya tersimpan, lalu kembali ke sini.");
            } else if (loc == null) {
                tvInfo.setText(withCoords + " kamera berkoordinat (Sukoharjo) ditampilkan "
                        + "urut nama. Jarak memerlukan izin lokasi. Solo, Wonogiri, Klaten, dan Sragen belum "
                        + "menyediakan koordinat per kamera di sumber publik.");
            } else {
                tvInfo.setText(withCoords + " kamera berkoordinat terdekat dari lokasimu. "
                        + "Jarak dihitung haversine dari koordinat publik Dishub. "
                        + "Solo, Wonogiri, Klaten, dan Sragen belum punya koordinat per titik, jadi tidak dikarang.");
            }
        }

        double[] user = loc == null ? null
                : new double[]{loc.getLatitude(), loc.getLongitude()};
        java.util.List<Camera> mapCams = new ArrayList<>();
        for (NearItem ni : items) mapCams.add(ni.camera);
        if (mapView != null) mapView.setData(mapCams, user, items.isEmpty() ? -1 : 0);

        if (items.isEmpty()) {
            TextView hint = new TextView(this);
            hint.setText(total == 0
                    ? "Belum ada kamera tersimpan — buka tab Sukoharjo di Beranda terlebih dahulu."
                    : "Tidak ada kamera berkoordinat yang sedang diaktifkan.");
            hint.setTextColor(Color.parseColor("#58708F"));
            hint.setTextSize(13f);
            listBox.addView(hint);
            return;
        }

        for (final NearItem ni : items) {
            final Camera c = ni.camera;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.bg_card_ripple);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(10);
            row.setLayoutParams(rlp);
            row.setClickable(true);
            row.setFocusable(true);

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView name = new TextView(this);
            name.setText(c.name);
            name.setTextColor(Color.parseColor("#12263F"));
            name.setTextSize(13.5f);
            name.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                    android.graphics.Typeface.NORMAL));
            texts.addView(name);
            TextView meta = new TextView(this);
            StringBuilder mb = new StringBuilder(Src.label(c.source));
            if (c.online == Boolean.TRUE) mb.append(" · online");
            else if (c.online == Boolean.FALSE) mb.append(" · nonaktif pada uji terakhir");
            if (c.pingMs != null) mb.append(" · ").append(c.pingMs).append(" ms");
            meta.setText(mb.toString());
            meta.setTextColor(Color.parseColor("#58708F"));
            meta.setTextSize(11f);
            texts.addView(meta);
            row.addView(texts);

            TextView dist = new TextView(this);
            dist.setText(Double.isNaN(ni.distanceKm) ? "—" : formatDistance(ni.distanceKm));
            dist.setTextColor(Color.parseColor("#1F6FEB"));
            dist.setTextSize(13f);
            dist.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                    android.graphics.Typeface.NORMAL));
            dist.setPadding(dp(8), 0, dp(4), 0);
            row.addView(dist);

            TextView maps = new TextView(this);
            maps.setText("Maps ↗");
            maps.setTextColor(Color.parseColor("#14914F"));
            maps.setTextSize(12f);
            maps.setPadding(dp(10), dp(10), dp(4), dp(10));
            maps.setOnClickListener(v -> {
                try {
                    String q = Uri.encode(c.name == null ? "" : c.name);
                    String uri = "geo:" + c.lat + "," + c.lng + "?q=" + q;
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(uri)));
                } catch (Exception e) {
                    Toast.makeText(NearbyActivity.this,
                            "Aplikasi Maps tidak ditemukan.", Toast.LENGTH_SHORT).show();
                }
            });
            row.addView(maps);

            row.setOnClickListener(v -> openCamera(c));
            listBox.addView(row);
        }
    }

    private void openCamera(final Camera c) {
        pool.execute(() -> {
            try {
                db.recordView(c, CognitiveEngine.topicHash(c.name));
            } catch (Exception ignored) {
            }
        });
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra("source", c.source);
        i.putExtra("id", c.id);
        i.putExtra("name", c.name);
        i.putExtra("liveType", c.liveType);
        i.putExtra("liveUrl", c.liveUrl);
        i.putExtra("pageUrl", c.pageUrl);
        i.putExtra("youtubeUrl", c.youtubeUrl);
        i.putExtra("twitchUrl", c.twitchUrl);
        i.putExtra("ping", c.pingMs == null ? -1L : c.pingMs);
        startActivity(i);
    }

    /* ------------------------------------------------------------ util */

    public static double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        double R = 6371.0088;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * R * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }

    public static String formatDistance(double km) {
        if (Double.isNaN(km)) return "—";
        if (km < 1.0) return Math.round(km * 1000) + " m";
        try {
            return String.format(new Locale("in", "ID"), "%.1f km", km);
        } catch (Exception e) {
            return String.format(Locale.US, "%.1f km", km);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
