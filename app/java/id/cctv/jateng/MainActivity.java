package id.cctv.jateng;

import android.app.Activity;
import android.app.AlertDialog;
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
    private final List<TextView> cityChips = new ArrayList<>();
    private final Map<String, TextView> tabChips = new LinkedHashMap<>();
    private final Map<String, String> tabLabels = new HashMap<>();

    private CameraAdapter adapter;
    private SharedPreferences prefs;
    private CctvDatabase db;
    private boolean resumedOnce;
    private boolean headerCollapsed;
    private boolean promoChecked;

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
    private LinearLayout cityRow;
    private LinearLayout tabRow;
    private TextView tvSubtitle;
    private TextView statTotal;
    private TextView statOnline;
    private TextView statOffline;
    private TextView statPing;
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
        pool = Executors.newFixedThreadPool(4);

        int capKb = (int) (Runtime.getRuntime().maxMemory() / (1024 * 1024) / 6);
        int finalCap = Math.max(8 * 1024, Math.min(capKb, 40 * 1024));
        mem = new LruCache<String, Bitmap>(finalCap) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };

        setContentView(R.layout.activity_main);

        root = findViewById(R.id.root);
        cityRow = findViewById(R.id.cityRow);
        tabRow = findViewById(R.id.tabRow);
        tvSubtitle = findViewById(R.id.tvSubtitle);
        statTotal = findViewById(R.id.statTotal);
        statOnline = findViewById(R.id.statOnline);
        statOffline = findViewById(R.id.statOffline);
        statPing = findViewById(R.id.statPing);
        etSearch = findViewById(R.id.etSearch);
        btnPing = findViewById(R.id.btnPing);
        barTest = findViewById(R.id.barTest);
        list = findViewById(R.id.list);
        empty = findViewById(R.id.empty);
        emptyTitle = findViewById(R.id.emptyTitle);
        emptyText = findViewById(R.id.emptyText);
        loading = findViewById(R.id.loading);
        loadingText = findViewById(R.id.loadingText);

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

        buildCityChips();
        buildFilterChips();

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
            headerCollapsed = false;
            if (tvJudul != null) tvJudul.setTextSize(19);
            if (headerRow != null) headerRow.setVisibility(View.VISIBLE);
            if (list != null) list.smoothScrollToPosition(0);
        });
        findViewById(R.id.navNearby).setOnClickListener(v -> {
            styleBottomNav(R.id.navNearby);
            startActivity(new Intent(this, NearbyActivity.class));
        });
        findViewById(R.id.navUpdate).setOnClickListener(v ->
                UpdateFlow.check(this));
        findViewById(R.id.navSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.navAbout).setOnClickListener(v ->
                startActivity(new Intent(this, AboutActivity.class)));

        headerRow = findViewById(R.id.headerRow);
        tvJudul = findViewById(R.id.tvJudul);
        // AbsListView.OnScrollListener (API ListView): onScroll(view, firstVisible,
        // visibleCount, totalCount) — BUKAN onScrolled(dx,dy) ala RecyclerView.
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScroll(AbsListView view, int firstVisibleItem,
                                 int visibleItemCount, int totalItemCount) {
                View firstChild = view.getChildAt(0);
                int top = firstChild == null ? 0 : firstChild.getTop();
                boolean collapsed = firstVisibleItem > 0 || top < -dp(48);
                if (collapsed != headerCollapsed) {
                    headerCollapsed = collapsed;
                    if (headerCollapsed) {
                        // Scroll ke bawah: header menghilang, judul mengecil dulu.
                        tvJudul.setTextSize(16);
                        headerRow.setVisibility(View.GONE);
                    } else {
                        tvJudul.setTextSize(19);
                        headerRow.setVisibility(View.VISIBLE);
                    }
                }
            }

            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }
        });

        styleBottomNav(R.id.navHome);
        if (tvJudul != null) {
            tvJudul.setText("CCTV Soloraya › " + Src.label(city));
        }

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

        loadCity(false);
    }

    /* ----------------------------------------------------------- chips */

    private void buildCityChips() {
        cityRow.removeAllViews();
        cityChips.clear();
        int enabledCount = 0;
        if (db != null) {
            for (String s : Src.ALL) if (db.isCityEnabled(s)) enabledCount++;
        }
        boolean showAll = enabledCount == 0;
        for (String s : Src.ALL) {
            if (!showAll && db != null && !db.isCityEnabled(s)) continue;
            TextView t = new TextView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(34));
            lp.rightMargin = dp(8);
            t.setLayoutParams(lp);
            t.setGravity(android.view.Gravity.CENTER);
            t.setPadding(dp(12), 0, dp(12), 0);
            t.setTextSize(12.5f);
            t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                    android.graphics.Typeface.NORMAL));
            t.setTag(s);
            t.setOnClickListener(v -> selectCity((String) v.getTag()));
            cityRow.addView(t);
            cityChips.add(t);
        }
        styleCityChips();
    }

    private void styleCityChips() {
        if (tvJudul != null) {
            tvJudul.setText("CCTV Soloraya › " + Src.label(city));
        }
        for (TextView t : cityChips) {
            String s = (String) t.getTag();
            boolean sel = s.equals(city);
            t.setBackgroundResource(sel ? R.drawable.bg_chip_sel : R.drawable.bg_chip);

            SpannableStringBuilder sb = new SpannableStringBuilder(Src.label(s));
            Integer count = cityCounts.get(s);
            if (count != null) {
                int start = sb.length();
                sb.append("  ").append(String.valueOf(count));
                sb.setSpan(new RelativeSizeSpan(0.82f), start, sb.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new ForegroundColorSpan(sel ? 0xCCFFFFFF : 0xFF58708F),
                        start, sb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            t.setText(sb);
            t.setTextColor(sel ? Color.WHITE : 0xFF354D68);
        }
    }

    private void buildFilterChips() {
        tabRow.removeAllViews();
        tabChips.clear();
        String[][] defs = {
                {"all", "Semua"},
                {"online", "Aktif"},
                {"offline", "Nonaktif"},
                {"fav", "Favorit"}
        };
        for (String[] d : defs) {
            TextView t = new TextView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(30));
            lp.rightMargin = dp(8);
            t.setLayoutParams(lp);
            t.setGravity(android.view.Gravity.CENTER);
            t.setPadding(dp(12), 0, dp(12), 0);
            t.setTextSize(12f);
            t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                    android.graphics.Typeface.NORMAL));
            t.setTag(d[0]);
            t.setOnClickListener(v -> {
                filter = (String) v.getTag();
                styleFilterChips();
                applyFilter();
            });
            tabRow.addView(t);
            tabChips.put(d[0], t);
            tabLabels.put(d[0], d[1]);
        }
        styleFilterChips();
    }

    private void styleFilterChips() {
        for (Map.Entry<String, TextView> e : tabChips.entrySet()) {
            boolean sel = e.getKey().equals(filter);
            TextView t = e.getValue();
            t.setBackgroundResource(sel ? R.drawable.bg_chip_sel : R.drawable.bg_chip);
            t.setTextColor(sel ? Color.WHITE : 0xFF354D68);
        }
        updateTabChips();
    }

    private void updateTabChips() {
        int on = 0, off = 0, fav = 0;
        for (Camera c : all) {
            if (c.online == Boolean.TRUE) on++;
            else if (c.online == Boolean.FALSE) off++;
            if (favs.contains(c.key())) fav++;
        }
        setTabText("all", all.size());
        setTabText("online", on);
        setTabText("offline", off);
        setTabText("fav", fav);
    }

    private void setTabText(String key, int count) {
        TextView t = tabChips.get(key);
        if (t == null) return;
        String label = tabLabels.get(key);
        if (label == null) label = key;
        boolean sel = key.equals(filter);

        SpannableStringBuilder sb = new SpannableStringBuilder(label);
        int start = sb.length();
        sb.append("  ").append(String.valueOf(count));
        sb.setSpan(new RelativeSizeSpan(0.84f), start, sb.length(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(sel ? 0xCCFFFFFF : 0xFF58708F),
                start, sb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        t.setText(sb);
    }

    /* ----------------------------------------------------------- muat data */

    private void selectCity(String s) {
        if (s.equals(city)) return;
        city = s;
        filter = "online";
        etSearch.setText("");
        styleCityChips();
        styleFilterChips();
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

        loadingNow = true;
        loading.setVisibility(View.VISIBLE);
        list.setVisibility(View.GONE);
        empty.setVisibility(View.GONE);
        loadingText.setText(getString(R.string.memuat, Src.label(city)));
        tvSubtitle.setText("Memuat " + Src.label(city) + "…");
        updateStats();
        updateTabChips();
        styleCityChips();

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
                    all.addAll(result);
                    cityCounts.put(city, result.size());

                    loadingNow = false;
                    loading.setVisibility(View.GONE);
                    list.setVisibility(View.VISIBLE);

                    styleCityChips();
                    updateStats();
                    updateTabChips();
                    applyFilter();
                    maybeShowPromoPopup();

                    List<Camera> targets = new ArrayList<>();
                    for (Camera c : all) {
                        if (c.online != Boolean.FALSE) targets.add(c);
                    }
                    if (!targets.isEmpty()) runTests(targets, false, gen);
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    if (gen != generation) return;
                    loadingNow = false;
                    loading.setVisibility(View.GONE);
                    list.setVisibility(View.GONE);
                    empty.setVisibility(View.VISIBLE);
                    emptyTitle.setText(R.string.gagal_muat);
                    emptyText.setText(String.valueOf(e.getMessage()));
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
        int on = 0, off = 0, n = 0;
        long sum = 0;
        for (Camera c : all) {
            if (c.online == Boolean.TRUE) on++;
            else if (c.online == Boolean.FALSE) off++;
            if (c.pingMs != null) {
                sum += c.pingMs;
                n++;
            }
        }

        statTotal.setText(String.valueOf(all.size()));
        statOnline.setText(String.valueOf(on));
        statOffline.setText(String.valueOf(off));
        statPing.setText(n == 0 ? "—" : String.valueOf(Math.round((double) sum / n)));

        if (!loadingNow) {
            tvSubtitle.setText(all.size() + " kamera · " + on + " aktif");
        }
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
        adapter.notifyDataSetChanged();
        updateStats();
        updateTabChips();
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

        adapter.notifyDataSetChanged();
        updateTabChips();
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
        c.imgState = 1;
        submitTest(c, null);
    }

    @Override
    public Bitmap bitmap(Camera c) {
        if (Src.WONOGIRI.equals(c.source)) return null;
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
        int[] ids = {R.id.navHome, R.id.navNearby, R.id.navUpdate,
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
        new AlertDialog.Builder(this)
                .setTitle(R.string.promo_judul)
                .setMessage(getString(R.string.promo_isi) + "\n\n"
                        + getString(R.string.promo_kontak))
                .setPositiveButton("Chat WhatsApp", (d, w) -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://wa.me/6282213028718?text="
                                        + Repo.enc(getString(R.string.wa_chat)))));
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton("Tutup ✕", null)
                .show();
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
                buildCityChips();
                loadCity(false);
                return;
            }
        }
        buildCityChips();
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
            styleCityChips();
            updateStats();
            applyFilter();
            updateTabChips();
        }
    }

    @Override
    protected void onDestroy() {
        generation++;
        run = null;
        if (pool != null) pool.shutdownNow();
        super.onDestroy();
    }
}
