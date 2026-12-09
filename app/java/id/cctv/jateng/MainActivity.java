package id.cctv.jateng;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.LruCache;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity implements CameraAdapter.Host {

    private static final String PREFS = "cctv-jateng";
    private static final String PREF_FAV = "favorit";

    private final List<Camera> all = new ArrayList<>();
    private final Map<String, Integer> cityCounts = new HashMap<>();
    private final Set<String> favs = new HashSet<>();
    private final Set<String> inFlight = Collections.synchronizedSet(new HashSet<String>());
    private PresenceClient presence;

    private CameraAdapter adapter;
    private SharedPreferences prefs;
    private CctvDatabase db;
    private boolean resumedOnce;
    private boolean promoChecked;
    private volatile boolean flinging;
    private final Set<String> pendingThumbs =
            Collections.synchronizedSet(new HashSet<String>());

    private String city = Src.SUKOHARJO;
    private String filter = "online";
    private int generation = 0;
    private boolean loadingNow = true;

    private volatile TestRun run;
    private boolean pingRunning = false;

    private ExecutorService pool;
    private Handler ui;
    private LruCache<String, Bitmap> mem;

    private LinearLayout root;
    private TextView tvCountOn;
    private TextView tvCountOff;
    private TextView tvPresence;
    private TextView tvCityName;
    private EditText etSearch;
    private Button btnPing;
    private ProgressBar barTest;
    private GridView list;
    private LinearLayout headerRow;
    private TextView tvJudul;
    private LinearLayout empty;
    private TextView emptyTitle;
    private TextView emptyText;
    private LinearLayout loading;
    private TextView loadingText;
    private static class TestRun {
        int gen;
        boolean explicit;
        int total;
        int done;
        int ok;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window w = getWindow();
        w.setStatusBarColor(0xFFFFFFFF);
        w.setNavigationBarColor(0xFFF4F7FC);

        ui = new Handler(Looper.getMainLooper());
        pool = Executors.newFixedThreadPool(6);

        // Cache thumbnail: seperempat heap (KB!), dibatasi 16–64 MB.
        // (Versi lama salah satuan MB/KB sehingga cache selalu mentok 8 MB
        //  dan bitmap terus ter-evict -> kartu berkedip "Menyiapkan…".)
        int capKb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 4);
        int finalCap = Math.max(16 * 1024, Math.min(capKb, 64 * 1024));
        mem = new LruCache<String, Bitmap>(finalCap) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };

        setContentView(R.layout.activity_main);

        root = findViewById(R.id.root);
        tvJudul = findViewById(R.id.tvJudul);
        tvCountOn = findViewById(R.id.tvCountOn);
        tvCountOff = findViewById(R.id.tvCountOff);
        tvPresence = findViewById(R.id.tvPresence);
        tvCityName = findViewById(R.id.tvCityName);
        etSearch = findViewById(R.id.etSearch);
        btnPing = findViewById(R.id.btnPing);
        barTest = findViewById(R.id.barTest);
        list = findViewById(R.id.list);
        empty = findViewById(R.id.empty);
        emptyTitle = findViewById(R.id.emptyTitle);
        emptyText = findViewById(R.id.emptyText);
        loading = findViewById(R.id.loading);
        loadingText = findViewById(R.id.loadingText);
        headerRow = findViewById(R.id.headerRow);

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        db = CctvDatabase.get(this);
        Set<String> legacyFavs = prefs.getStringSet(PREF_FAV, new HashSet<String>());
        try {
            db.migrateFavorites(legacyFavs);
        } catch (Exception ignored) {
        }
        favs.addAll(db.favoriteKeys());
        favs.addAll(legacyFavs);
        try {
            if (!db.isCityEnabled(city)) {
                String first = firstEnabledCity();
                if (first != null) city = first;
            }
        } catch (Exception ignored) {
        }

        adapter = new CameraAdapter(this, this, favs);
        list.setAdapter(adapter);
        // Hanya melacak status scroll untuk menunda uji thumbnail saat fling
        // (tanpa mengubah header sama sekali -> tidak ada lompatan layout).
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScroll(AbsListView view, int firstVisibleItem,
                                 int visibleItemCount, int totalItemCount) {
            }

            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
                flinging = scrollState == AbsListView.OnScrollListener.SCROLL_STATE_FLING;
                if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_IDLE) {
                    flushPendingThumbs();
                }
            }
        });

        tvCityName.setOnClickListener(v -> showCityPicker());
        tvCityName.setOnLongClickListener(v -> {
            showFilterPicker();
            return true;
        });
        tvCountOn.setOnClickListener(v -> {
            filter = "online".equals(filter) ? "all" : "online";
            updateHeaderCounts();
            applyFilter();
        });
        tvCountOff.setOnClickListener(v -> {
            filter = "offline".equals(filter) ? "all" : "offline";
            updateHeaderCounts();
            applyFilter();
        });
        findViewById(R.id.btnSearchTop).setOnClickListener(v -> {
            View sr = findViewById(R.id.searchRow);
            if (sr.getVisibility() == View.VISIBLE) {
                sr.setVisibility(View.GONE);
            } else {
                sr.setVisibility(View.VISIBLE);
                etSearch.requestFocus();
            }
        });
        findViewById(R.id.btnPingTop).setOnClickListener(v -> btnPing.performClick());

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                applyFilter();
            }
        });

        btnPing.setOnClickListener(v -> {
            if (pingRunning) {
                cancelTests();
            } else {
                List<Camera> targets = new ArrayList<>();
                for (Camera c : all) {
                    if (c.online != Boolean.FALSE) targets.add(c);
                }
                if (targets.isEmpty()) {
                    Toast.makeText(this, "Tidak ada kamera yang berpotensi aktif.",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                runTests(targets, true, generation);
            }
        });

        findViewById(R.id.btnRefresh).setOnClickListener(v -> {
            if (!loadingNow) loadCity(true);
        });

        findViewById(R.id.navHome).setOnClickListener(v -> {
            styleBottomNav(R.id.navHome);
            if (list != null) list.setSelection(0);
        });
        findViewById(R.id.navNearby).setOnClickListener(v -> {
            styleBottomNav(R.id.navNearby);
            startActivity(new Intent(this, NearbyActivity.class));
        });
        findViewById(R.id.navSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.navAbout).setOnClickListener(v ->
                startActivity(new Intent(this, AboutActivity.class)));

        styleBottomNav(R.id.navHome);
        updateHeaderCounts();

        findViewById(R.id.emptyAction).setOnClickListener(v -> loadCity(true));

        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager) getSystemService(
                                android.view.inputmethod.InputMethodManager.class);
                if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                return true;
            }
            return false;
        });

        int extra = Math.max(0, (getResources().getConfiguration().screenWidthDp - 520) / 2);
        if (extra > 0) {
            int px = dp(extra);
            root.setPadding(px, 0, px, 0);
        }

        presence = new PresenceClient(db, count -> ui.post(() -> {
            if (tvPresence != null) tvPresence.setText("🟢 " + count + " online");
        }));
        presence.start();

        loadCity(false);
    }

    /* ----------------------------------------------------------- header ringkas */

    /** Breadcrumb "CCTV Soloraya › Kota" + hitungan kecil yang bisa diklik. */
    private void updateHeaderCounts() {
        if (tvJudul != null) {
            tvJudul.setText("CCTV Soloraya");
        }
        if (tvCityName != null) {
            tvCityName.setText("› " + Src.label(city));
        }
        int on = 0, off = 0;
        for (Camera c : all) {
            if (c.online == Boolean.TRUE) on++;
            else if (c.online == Boolean.FALSE) off++;
        }
        if (tvCountOn != null) {
            tvCountOn.setText(on + " aktif");
            tvCountOn.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                    "online".equals(filter) ? android.graphics.Typeface.BOLD
                            : android.graphics.Typeface.NORMAL));
        }
        if (tvCountOff != null) {
            tvCountOff.setText(off + " off");
            tvCountOff.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                    "offline".equals(filter) ? android.graphics.Typeface.BOLD
                            : android.graphics.Typeface.NORMAL));
        }
    }

    private void showCityPicker() {
        final List<String> enabled = new ArrayList<>();
        for (String src : Src.ALL) {
            if (db == null || db.isCityEnabled(src)) enabled.add(src);
        }
        if (enabled.isEmpty()) enabled.addAll(Arrays.asList(Src.ALL));
        String[] labels = new String[enabled.size()];
        for (int i = 0; i < enabled.size(); i++) {
            Integer n = cityCounts.get(enabled.get(i));
            labels[i] = Src.label(enabled.get(i)) + (n != null ? " \u2014 " + n + " kamera" : "");
        }
        int checked = Math.max(0, enabled.indexOf(city));
        new AlertDialog.Builder(this)
                .setTitle("Pilih Wilayah")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    String picked = enabled.get(which);
                    d.dismiss();
                    selectCity(picked);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showFilterPicker() {
        int on = 0, off = 0, fav = 0;
        for (Camera c : all) {
            if (c.online == Boolean.TRUE) on++;
            else if (c.online == Boolean.FALSE) off++;
            if (favs.contains(c.key())) fav++;
        }
        final String[] keys = {"all", "online", "offline", "fav"};
        String[] labels = {
                "Semua \u2014 " + all.size(),
                "Aktif \u2014 " + on,
                "Nonaktif \u2014 " + off,
                "Favorit \u2014 " + fav
        };
        int checked = 0;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(filter)) checked = i;
        new AlertDialog.Builder(this)
                .setTitle("Tampilkan")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    filter = keys[which];
                    d.dismiss();
                    updateHeaderCounts();
                    applyFilter();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    /* ----------------------------------------------------------- muat data */

    private void selectCity(String s) {
        if (s.equals(city)) return;
        city = s;
        filter = "online";
        etSearch.setText("");
        updateHeaderCounts();
        updateHeaderCounts();
        loadCity(false);
    }

    private void loadCity(boolean manual) {
        generation++;
        final int gen = generation;
        run = null;
        pingRunning = false;
        btnPing.setText(R.string.ping);
        barTest.setVisibility(View.GONE);

        all.clear();
        adapter.setItems(new ArrayList<>());
        adapter.notifyDataSetChanged();
        mem.evictAll();
        inFlight.clear();

        // Cache-first: daftar tersimpan di SQLite ditampilkan secepatnya,
        // jaringan hanya menyegarkan di latar (tidak menunggu setiap buka).
        List<Camera> cached = new ArrayList<>();
        try {
            if (db != null) {
                Set<String> disabled = db.disabledCameraKeys();
                for (Camera c : db.allCamerasFor(city)) {
                    if (!disabled.contains(c.key())) cached.add(c);
                }
            }
        } catch (Exception ignored) {
        }
        for (Camera c : cached) c.favorite = favs.contains(c.key());
        final boolean hadCache = !cached.isEmpty();

        if (hadCache) {
            all.addAll(cached);
            cityCounts.put(city, cached.size());
            loadingNow = false;
            loading.setVisibility(View.GONE);
            list.setVisibility(View.VISIBLE);
            empty.setVisibility(View.GONE);
        } else {
            loadingNow = true;
            loading.setVisibility(View.VISIBLE);
            list.setVisibility(View.GONE);
            empty.setVisibility(View.GONE);
            loadingText.setText(getString(R.string.memuat, Src.label(city)));
            if (tvCountOn != null) tvCountOn.setText("… aktif");
            if (tvCountOff != null) tvCountOff.setText("… off");
        }
        updateStats();

        pool.execute(() -> {
            try {
                final List<Camera> loaded = Repo.load(city);
                try {
                    db.saveAll(loaded);
                } catch (Exception ignored) {
                }
                final Set<String> disabled = db == null
                        ? Collections.<String>emptySet() : db.disabledCameraKeys();
                final List<Camera> result = new ArrayList<>();
                for (Camera c : loaded) {
                    if (!disabled.contains(c.key())) result.add(c);
                }
                ui.post(() -> {
                    if (gen != generation) return;
                    all.clear();
                    all.addAll(result);
                    cityCounts.put(city, result.size());

                    loadingNow = false;
                    loading.setVisibility(View.GONE);
                    list.setVisibility(View.VISIBLE);

                    // Wilayah tanpa kamera aktif terverifikasi (mis. Sragen):
                    // tampilkan semua daripada layar kosong yang membingungkan.
                    if ("online".equals(filter)) {
                        boolean anyOn = false;
                        for (Camera c : all) {
                            if (c.online == Boolean.TRUE) { anyOn = true; break; }
                        }
                        if (!anyOn) filter = "all";
                    }
                    updateStats();
                    applyFilter();
                    maybeShowPromoPopup();
                    // Sengaja tanpa auto-test massal (penyebab lemot di kota besar):
                    // kartu yang terlihat diuji lazy oleh adapter, Ping penuh
                    // tetap lewat tombol Ping.
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    if (gen != generation) return;
                    loadingNow = false;
                    loading.setVisibility(View.GONE);
                    if (hadCache && !all.isEmpty()) {
                        list.setVisibility(View.VISIBLE);
                        empty.setVisibility(View.GONE);
                        Toast.makeText(MainActivity.this,
                                "Tidak dapat memuat ulang — menampilkan data tersimpan.",
                                Toast.LENGTH_LONG).show();
                        updateStats();
                        applyFilter();
                    } else {
                        list.setVisibility(View.GONE);
                        empty.setVisibility(View.VISIBLE);
                        emptyTitle.setText(R.string.gagal_muat);
                        emptyText.setText(String.valueOf(e.getMessage()));
                    }
                });
            }
        });
    }

    /* ----------------------------------------------------------- filter */

    private void applyFilter() {
        String q = etSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<Camera> out = new ArrayList<>();

        for (Camera c : all) {
            if ("online".equals(filter) && c.online != Boolean.TRUE) continue;
            if ("offline".equals(filter) && c.online != Boolean.FALSE) continue;
            if ("fav".equals(filter) && !favs.contains(c.key())) continue;
            if (!q.isEmpty()) {
                String name = c.name.toLowerCase(Locale.ROOT);
                if (!name.contains(q) && !c.id.toLowerCase(Locale.ROOT).contains(q)) continue;
            }
            out.add(c);
        }

        Collections.sort(out, (a, b) -> {
            int r = Integer.compare(rank(a), rank(b));
            if (r != 0) return r;
            long pa = a.pingMs == null ? Long.MAX_VALUE : a.pingMs;
            long pb = b.pingMs == null ? Long.MAX_VALUE : b.pingMs;
            int p = Long.compare(pa, pb);
            if (p != 0) return p;
            return a.name.compareToIgnoreCase(b.name);
        });

        adapter.setItems(out);
        adapter.notifyDataSetChanged();
        updateEmpty();
    }

    private static int rank(Camera c) {
        if (c.online == Boolean.TRUE) return 0;
        if (c.online == null) return 1;
        return 2;
    }

    private void updateEmpty() {
        if (loadingNow) return;
        boolean kosong = adapter.getCount() == 0;
        empty.setVisibility(kosong ? View.VISIBLE : View.GONE);
        list.setVisibility(kosong ? View.GONE : View.VISIBLE);
        if (!kosong) return;

        if (!etSearch.getText().toString().trim().isEmpty()) {
            emptyTitle.setText(R.string.tidak_ditemukan);
            emptyText.setText(R.string.tidak_ditemukan_ket);
        } else if ("offline".equals(filter)) {
            emptyTitle.setText(R.string.offline_kosong);
            emptyText.setText(R.string.offline_kosong_ket);
        } else if ("fav".equals(filter)) {
            emptyTitle.setText(R.string.fav_kosong);
            emptyText.setText(R.string.fav_kosong_ket);
        } else if ("online".equals(filter)) {
            emptyTitle.setText(R.string.online_kosong);
            emptyText.setText(R.string.online_kosong_ket);
        } else {
            emptyTitle.setText(R.string.tidak_ditemukan);
            emptyText.setText(R.string.tidak_ditemukan_ket);
        }
    }

    /* ----------------------------------------------------------- statistik */

    private void updateStats() {
        updateHeaderCounts();
    }

    /* ----------------------------------------------------------- uji */

    private void runTests(List<Camera> targets, boolean explicit, int gen) {
        final TestRun r = new TestRun();
        r.gen = gen;
        r.explicit = explicit;
        r.total = targets.size();
        run = r;

        if (explicit) {
            pingRunning = true;
            btnPing.setText(getString(R.string.hentikan, 0, r.total));
            barTest.setMax(Math.max(1, r.total));
            barTest.setProgress(0);
            barTest.setVisibility(View.VISIBLE);
        }

        for (Camera c : targets) submitTest(c, r);

        if (targets.isEmpty()) {
            run = null;
            if (explicit) finishExplicit(r);
        }
    }

    private void submitTest(final Camera c, final TestRun r) {
        if (!inFlight.add(c.key())) return;
        final int gen = r != null ? r.gen : generation;

        pool.execute(() -> {
            Repo.Result tr = null;
            boolean valid = gen == generation && (r == null || run == r);
            if (valid) tr = Repo.test(c);

            final Repo.Result f = tr;
            final boolean fvalid = valid;

            ui.post(() -> {
                inFlight.remove(c.key());
                if (!fvalid || f == null) return;

                applyResult(c, f);

                if (r != null && run == r) {
                    r.done++;
                    if (f.ok) r.ok++;

                    if (r.explicit) {
                        btnPing.setText(getString(R.string.hentikan, r.done, r.total));
                        barTest.setProgress(r.done);
                    }
                    if (r.done >= r.total) {
                        if (r.explicit) {
                            finishExplicit(r);
                        } else {
                            run = null;
                            applyFilter();
                        }
                    }
                }
            });
        });
    }

    private void applyResult(Camera c, Repo.Result tr) {
        c.imgState = tr.ok ? 2 : 3;
        if (tr.ok) {
            c.online = true;
            c.pingMs = tr.ms;
            c.pingError = null;
            if (tr.bmp != null) {
                mem.put(c.key(), tr.bmp);
            }
        } else if (tr.keepOnline) {
            // Status resmi portal LIVE dipertahankan walau thumbnail lambat/gagal.
            c.online = true;
            c.pingMs = null;
            c.pingError = tr.error;
        } else {
            c.online = false;
            c.pingMs = null;
            c.pingError = tr.error == null ? "Tidak merespons" : tr.error;
        }
        final Camera fc = c;
        if (pool != null) {
            pool.execute(() -> {
                try {
                    db.upsertCamera(fc);
                } catch (Exception ignored) {
                }
            });
        }
        adapter.updateItem(c, list);
        updateStats();
        updateHeaderCounts();
    }

    private void finishExplicit(TestRun r) {
        pingRunning = false;
        if (run == r) run = null;
        btnPing.setText(R.string.ping);
        barTest.setVisibility(View.GONE);
        applyFilter();
        Toast.makeText(this,
                getString(R.string.ping_selesai, r.ok, r.total),
                Toast.LENGTH_SHORT).show();
    }

    private void cancelTests() {
        run = null;
        pingRunning = false;
        btnPing.setText(R.string.ping);
        barTest.setVisibility(View.GONE);
        applyFilter();
        Toast.makeText(this, R.string.ping_stop, Toast.LENGTH_SHORT).show();
    }

    /* ----------------------------------------------------------- adapter host */

    @Override
    public void onOpen(Camera c) {
        final Camera opened = c;
        if (pool != null && db != null) {
            pool.execute(() -> {
                try {
                    db.recordView(opened, CognitiveEngine.topicHash(opened.name));
                    CognitiveEngine.plan(opened, db);
                } catch (Exception ignored) {
                }
            });
        }
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra("source", c.source);
        i.putExtra("id", c.id);
        i.putExtra("name", c.name);
        i.putExtra("liveType", c.liveType);
        i.putExtra("liveUrl", c.liveUrl);
        i.putExtra("pageUrl", c.pageUrl);
        i.putExtra("youtubeUrl", c.youtubeUrl);
        i.putExtra("twitchUrl", c.twitchUrl);
        i.putExtra("youtubeUrl", c.youtubeUrl);
        i.putExtra("twitchUrl", c.twitchUrl);
        i.putExtra("ping", c.pingMs == null ? -1L : c.pingMs);
        startActivity(i);
    }

    @Override
    public void onFav(Camera c) {
        String key = c.key();
        boolean nowFav;
        if (favs.contains(key)) {
            favs.remove(key);
            nowFav = false;
        } else {
            favs.add(key);
            nowFav = true;
        }
        c.favorite = nowFav;
        prefs.edit().putStringSet(PREF_FAV, new HashSet<>(favs)).apply();
        final Camera fc = c;
        final boolean fFav = nowFav;
        if (pool != null && db != null) {
            pool.execute(() -> {
                try {
                    db.setFavorite(fc.key(), fFav, fc);
                } catch (Exception ignored) {
                }
            });
        }

        adapter.updateItem(c, list);
        updateHeaderCounts();
        if ("fav".equals(filter)) applyFilter();
    }

    @Override
    public void onTest(Camera c) {
        if (loadingNow) return;
        Toast.makeText(this, getString(R.string.menguji_satu, c.name),
                Toast.LENGTH_SHORT).show();
        runTests(Collections.singletonList(c), true, generation);
    }

    @Override
    public void request(Camera c) {
        if (c.imgState != 0) return;
        if (flinging) {
            // Tunda sampai scroll berhenti: mencegah badai uji + kedip saat fling.
            pendingThumbs.add(c.key());
            return;
        }
        c.imgState = 1;
        submitTest(c, null);
    }

    private void flushPendingThumbs() {
        if (pendingThumbs.isEmpty() || adapter == null || list == null) return;
        List<Camera> toRequest = new ArrayList<>();
        int first = list.getFirstVisiblePosition();
        int visible = list.getChildCount();
        for (int i = 0; i < visible; i++) {
            int pos = first + i;
            if (pos < 0 || pos >= adapter.getCount()) continue;
            Camera c = adapter.getItem(pos);
            if (c != null && c.imgState == 0 && pendingThumbs.remove(c.key())) {
                toRequest.add(c);
            }
        }
        pendingThumbs.clear();
        for (Camera c : toRequest) request(c);
    }

    @Override
    public Bitmap bitmap(Camera c) {
        if (!"mjpeg".equals(c.liveType) && !"flv".equals(c.liveType)) return null;
        Bitmap b = mem.get(c.key());
        if (b == null && c.imgState == 2) c.imgState = 0;
        return b;
    }

    @Override
    public String sourceLabel(String source) {
        return Src.label(source);
    }

    /* ----------------------------------------------------------- util */

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** Sorot item menu bawah yang aktif (Beranda/Terdekat); item lain netral. */
    private void styleBottomNav(int activeId) {
        int[] ids = {R.id.navHome, R.id.navNearby,
                R.id.navSettings, R.id.navAbout};
        int activeColor = Color.parseColor("#1F6FEB");
        int idleColor = Color.parseColor("#58708F");
        for (int id : ids) {
            View item = findViewById(id);
            if (item == null) continue;
            boolean active = id == activeId;
            if (item instanceof android.view.ViewGroup) {
                android.view.ViewGroup g = (android.view.ViewGroup) item;
                if (g.getChildCount() >= 2) {
                    View icon = g.getChildAt(0);
                    View label = g.getChildAt(1);
                    if (icon instanceof ImageView) {
                        ((ImageView) icon).setColorFilter(active ? activeColor : idleColor);
                    }
                    if (label instanceof TextView) {
                        ((TextView) label).setTextColor(active ? activeColor : idleColor);
                    }
                }
            }
        }
    }

    /** Popup promo 1x sehari (tanggal perangkat) — promo selalu tersedia di Pengaturan/Tentang. */
    private void maybeShowPromoPopup() {
        if (promoChecked || db == null || isFinishing() || isDestroyed()) return;
        promoChecked = true;
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        String last = "";
        try {
            last = db.getSetting("promo_last_day", "");
        } catch (Exception ignored) {
        }
        if (today.equals(last)) return;
        try {
            db.putSetting("promo_last_day", today);
        } catch (Exception ignored) {
        }
        final Dialog dialog = new Dialog(this);
        dialog.setContentView(R.layout.dialog_promo);
        dialog.setCanceledOnTouchOutside(true);
        android.view.Window dw = dialog.getWindow();
        if (dw != null) {
            dw.setBackgroundDrawableResource(android.R.color.transparent);
            android.view.WindowManager.LayoutParams lp = dw.getAttributes();
            lp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.92f);
            lp.height = android.view.WindowManager.LayoutParams.WRAP_CONTENT;
            dw.setAttributes(lp);
        }
        View.OnClickListener close = v -> dialog.dismiss();
        View btnX = dialog.findViewById(R.id.btnPromoX);
        if (btnX != null) btnX.setOnClickListener(close);
        View btnClose = dialog.findViewById(R.id.btnPromoClose);
        if (btnClose != null) btnClose.setOnClickListener(close);
        View btnWa = dialog.findViewById(R.id.btnPromoWa);
        if (btnWa != null) {
            btnWa.setOnClickListener(v -> {
                dialog.dismiss();
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://wa.me/6282213028718?text="
                                    + Repo.enc(getString(R.string.wa_chat)))));
                } catch (Exception ignored) {
                }
            });
        }
        dialog.show();
    }

    private String firstEnabledCity() {
        if (db == null) return null;
        for (String s : Src.ALL) {
            if (db.isCityEnabled(s)) return s;
        }
        return null;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (adapter == null || db == null) return;
        if (!resumedOnce) {
            resumedOnce = true;
            return;
        }
        styleBottomNav(R.id.navHome);
        // Pengguna mungkin baru mengubah Pengaturan: muat ulang kota/kamera/favorit.
        Set<String> dbFavs = db.favoriteKeys();
        if (!dbFavs.equals(favs)) {
            favs.clear();
            favs.addAll(dbFavs);
        }
        if (!db.isCityEnabled(city)) {
            String next = firstEnabledCity();
            if (next != null && !next.equals(city)) {
                city = next;
                updateHeaderCounts();
                loadCity(false);
                return;
            }
        }
        updateHeaderCounts();
        if (!loadingNow) {
            // Kamera yang baru dinonaktifkan di Pengaturan harus hilang dari daftar.
            Set<String> disabled = db.disabledCameraKeys();
            if (!disabled.isEmpty()) {
                List<Camera> kept = new ArrayList<>();
                for (Camera c : all) {
                    if (!disabled.contains(c.key())) kept.add(c);
                }
                if (kept.size() != all.size()) {
                    all.clear();
                    all.addAll(kept);
                    cityCounts.put(city, kept.size());
                }
            }
            updateHeaderCounts();
            updateStats();
            applyFilter();
            updateHeaderCounts();
        }
    }

    @Override
    protected void onDestroy() {
        generation++;
        run = null;
        if (presence != null) presence.stop();
        if (pool != null) pool.shutdownNow();
        super.onDestroy();
    }
}
