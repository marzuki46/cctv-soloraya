package id.cctv.jateng;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PlayerActivity extends Activity {

    private static final long DURASI = 180_000L;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private ExecutorService pool;

    private MjpegView mjpeg;
    private WebView web;
    private LinearLayout loadingBox;
    private TextView loadingText;
    private LinearLayout errorBox;
    private TextView errorTitle;
    private TextView errorText;
    private LinearLayout liveBadge;
    private TextView tvCountdown;
    private ProgressBar barCountdown;
    private Button btnExtend;

    private String source = Src.SUKOHARJO;
    private String id = "";
    private String name = "";
    private String liveType = "mjpeg";
    private String liveUrl = "";
    private String pageUrl = "";
    private String youtubeUrl = "";
    private String twitchUrl = "";
    private String playerMode = "mjpeg";
    private long ping = -1;

    private long endAt;
    private long mulaiAt;
    private boolean aktif;
    private boolean paused;
    private boolean frameShown;
    private boolean triedOfficialFallback;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!aktif) return;
            long left = endAt - SystemClock.elapsedRealtime();
            if (left <= 0) {
                selesai();
                return;
            }
            int s = (int) ((left + 999) / 1000);
            tvCountdown.setText(getString(R.string.hitung_mundur,
                    String.format(Locale.US, "%d:%02d", s / 60, s % 60)));
            barCountdown.setProgress((int) (DURASI - left) / 1000);
            ui.postDelayed(this, 500);
        }
    };

    private final Runnable watchdog = () -> {
        if (aktif && loadingBox.getVisibility() == View.VISIBLE
                && SystemClock.elapsedRealtime() - mulaiAt > 45_000L) {
            showError(getString(R.string.stream_lambat),
                    getString(R.string.stream_lambat_ket));
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window w = getWindow();
        w.setStatusBarColor(0xFFFFFFFF);
        w.setNavigationBarColor(0xFFF4F7FC);
        w.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        setContentView(R.layout.activity_player);

        pool = Executors.newSingleThreadExecutor();

        mjpeg = findViewById(R.id.mjpeg);
        web = findViewById(R.id.web);
        loadingBox = findViewById(R.id.loadingBox);
        loadingText = findViewById(R.id.loadingText);
        errorBox = findViewById(R.id.errorBox);
        errorTitle = findViewById(R.id.errorTitle);
        errorText = findViewById(R.id.errorText);
        liveBadge = findViewById(R.id.liveBadge);
        tvCountdown = findViewById(R.id.tvCountdown);
        barCountdown = findViewById(R.id.barCountdown);
        btnExtend = findViewById(R.id.btnExtend);

        source = getIntent().getStringExtra("source");
        if (source == null) source = Src.SUKOHARJO;
        id = safe(getIntent().getStringExtra("id"));
        name = safe(getIntent().getStringExtra("name"));
        liveType = safe(getIntent().getStringExtra("liveType"));
        if (liveType.isEmpty()) liveType = "mjpeg";
        liveUrl = safe(getIntent().getStringExtra("liveUrl"));
        pageUrl = safe(getIntent().getStringExtra("pageUrl"));
        youtubeUrl = safe(getIntent().getStringExtra("youtubeUrl"));
        twitchUrl = safe(getIntent().getStringExtra("twitchUrl"));
        playerMode = liveType;
        ping = getIntent().getLongExtra("ping", -1);

        TextView title = findViewById(R.id.tvTitle);
        TextView sub = findViewById(R.id.tvSub);
        title.setText(name.isEmpty() ? "Kamera" : name);

        String subText = Src.singkat(source);
        if (ping >= 0) subText += " · " + ping + " ms";
        if ("iframe".equals(liveType)) subText += " · pemutar resmi";
        sub.setText(subText);

        final TextView insight = findViewById(R.id.tvInsight);
        final Camera probe = new Camera();
        probe.source = source;
        probe.id = id;
        probe.name = name;
        probe.liveType = liveType;
        probe.liveUrl = liveUrl;
        probe.pageUrl = pageUrl;
        probe.pingMs = ping >= 0 ? ping : null;
        probe.online = ping >= 0 ? Boolean.TRUE : null;
        if (pool != null) {
            pool.execute(() -> {
                try {
                    CctvDatabase pdb = CctvDatabase.get(PlayerActivity.this);
                    // Penalaran tetap jalan & tercatat di latar, tapi pengguna hanya
                    // melihat info berguna: cuaca di titik ini + status ping terakhir.
                    CognitiveEngine.plan(probe, pdb);
                    final String wx = Weather.forCamera(probe, pdb);
                    ui.post(() -> {
                        if (insight == null) return;
                        // Ping hanya di subjudul atas — insight cukup cuaca, tanpa duplikasi.
                        String text = wx == null ? "" : wx.trim();
                        insight.setText(text);
                        insight.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
                    });
                } catch (Exception ignored) {
                }
            });
        }

        ImageButton back = findViewById(R.id.btnBack);
        back.setOnClickListener(v -> finish());

        View navHomeP = findViewById(R.id.navHome);
        if (navHomeP != null) navHomeP.setOnClickListener(v -> finish());
        View navNearbyP = findViewById(R.id.navNearby);
        if (navNearbyP != null) {
            navNearbyP.setOnClickListener(v ->
                    startActivity(new Intent(this, NearbyActivity.class)));
        }
        View navSettingsP = findViewById(R.id.navSettings);
        if (navSettingsP != null) {
            navSettingsP.setOnClickListener(v ->
                    startActivity(new Intent(this, SettingsActivity.class)));
        }
        View navAboutP = findViewById(R.id.navAbout);
        if (navAboutP != null) {
            navAboutP.setOnClickListener(v ->
                    startActivity(new Intent(this, AboutActivity.class)));
        }

        findViewById(R.id.btnRetry).setOnClickListener(v -> mulai());
        btnExtend.setOnClickListener(v -> {
            if (!aktif) {
                mulai();
            } else {
                endAt = SystemClock.elapsedRealtime() + DURASI;
                ui.removeCallbacks(tick);
                ui.post(tick);
                btnExtend.setText(R.string.perpanjang);
            }
        });

        setupWeb();
        setupSourceTabs();
        barCountdown.setMax(180);
        mulai();
    }

    /** Tab sumber ala web Dishub: Server Dishub / YouTube / Twitch (bila tersedia). */
    private Button btnSrcServer;
    private Button btnSrcYoutube;
    private Button btnSrcTwitch;

    private void setupSourceTabs() {
        View srcRow = findViewById(R.id.srcRow);
        btnSrcServer = findViewById(R.id.btnSrcServer);
        btnSrcYoutube = findViewById(R.id.btnSrcYoutube);
        btnSrcTwitch = findViewById(R.id.btnSrcTwitch);
        if (srcRow == null || btnSrcServer == null) return;
        if (!"mjpeg".equals(liveType)) return;
        srcRow.setVisibility(View.VISIBLE);
        if (btnSrcYoutube != null) {
            btnSrcYoutube.setVisibility(youtubeUrl.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (btnSrcTwitch != null) {
            btnSrcTwitch.setVisibility(twitchUrl.isEmpty() ? View.GONE : View.VISIBLE);
        }
        styleSourceTabs();
        btnSrcServer.setOnClickListener(v -> {
            if ("mjpeg".equals(playerMode)) return;
            playerMode = "mjpeg";
            styleSourceTabs();
            mulai();
        });
        if (btnSrcYoutube != null) {
            btnSrcYoutube.setOnClickListener(v -> {
                if ("youtube".equals(playerMode)) return;
                playerMode = "youtube";
                styleSourceTabs();
                mulai();
            });
        }
        if (btnSrcTwitch != null) {
            btnSrcTwitch.setOnClickListener(v -> {
                if ("twitch".equals(playerMode)) return;
                playerMode = "twitch";
                styleSourceTabs();
                mulai();
            });
        }
    }

    private void styleSourceTabs() {
        styleSrcButton(btnSrcServer, "mjpeg");
        styleSrcButton(btnSrcYoutube, "youtube");
        styleSrcButton(btnSrcTwitch, "twitch");
    }

    private void styleSrcButton(Button b, String mode) {
        if (b == null) return;
        boolean active = mode.equals(playerMode);
        b.setBackgroundResource(active ? R.drawable.bg_btn : R.drawable.bg_btn_ghost);
        b.setTextColor(active ? Color.WHITE : getResources().getColor(R.color.text));
        b.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                active ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
    }

    /**
     * Pantau elemen &lt;video&gt; di halaman pemutar resmi (Wonogiri, mis. Krisak):
     * bila video error / tak kunjung playing, laporkan sebagai error Indonesia
     * sehingga teks Inggris bawaan browser ("Media could not be loaded ...")
     * tidak tampil ke pengguna — WebView disembunyikan oleh showError().
     */
    private void installIframeVideoMonitor(WebView view) {
        try {
            // Halaman pemutar resmi DILARANG menggulir: kunci overflow dokumen
            // (beberapa halaman resmi berupa website panjang yang bisa di-scroll),
            // sembunyikan chrome halaman, dan paksa video selalu di tengah.
            String centerFn = "function __cctvCenter(doc){try{"
                    + "var de=doc.documentElement;if(de){"
                    + "de.style.setProperty('height','100%','important');"
                    + "de.style.setProperty('overflow','hidden','important');}"
                    + "var b=doc.body;if(b){b.style.setProperty('height','100%','important');"
                    + "b.style.setProperty('margin','0','important');"
                    + "b.style.setProperty('overflow','hidden','important');"
                    + "b.style.setProperty('background','#000','important');}"
                    + "var vs=doc.querySelectorAll('video');"
                    + "for(var i=0;i<vs.length;i++){var v=vs[i];"
                    + "v.style.setProperty('position','fixed','important');"
                    + "v.style.setProperty('top','50%','important');"
                    + "v.style.setProperty('left','50%','important');"
                    + "v.style.setProperty('transform','translate(-50%,-50%)','important');"
                    + "v.style.setProperty('width','100%','important');"
                    + "v.style.setProperty('height','100%','important');"
                    + "v.style.setProperty('object-fit','contain','important');"
                    + "v.style.setProperty('margin','0','important');}"
                    + "var fr=doc.querySelectorAll('iframe');"
                    + "for(var j=0;j<fr.length;j++){try{var cd=fr[j].contentDocument;"
                    + "if(cd&&cd!==doc)__cctvCenter(cd);}catch(e2){}}"
                    + "}catch(e){}}"
                    + "__cctvCenter(document);";
            // Dipanggil ulang tiap onPageFinished (mis. setelah tantangan
            // Cloudflare → reload): reset timer agar monitoring dimulai segar.
            String js = centerFn
                    + "(function(){"
                    + "if(window.__cctvTimer){clearInterval(window.__cctvTimer);"
                    + "window.__cctvTimer=null;}"
                    + "var t0=Date.now();"
                    + "window.__cctvTimer=setInterval(function(){try{"
                    + "__cctvCenter(document);"
                    + "var vs=document.querySelectorAll('video');var bad=false,playing=false;"
                    + "for(var i=0;i<vs.length;i++){var v=vs[i];"
                    + "if(v.error){bad=true;break;}"
                    + "if(v.readyState>=2&&!v.paused&&!v.ended){playing=true;}}"
                    + "if(playing){clearInterval(window.__cctvTimer);"
                    + "if(window.Android&&Android.onPlaying)Android.onPlaying();return;}"
                    + "if(vs.length===0&&Date.now()-t0>15000){"
                    + "clearInterval(window.__cctvTimer);"
                    + "if(window.Android&&Android.onError)Android.onError("
                    + "'Halaman resmi tidak menampilkan video (kanal mungkin offline).');return;}"
                    + "if(bad||Date.now()-t0>30000){clearInterval(window.__cctvTimer);"
                    + "if(window.Android&&Android.onError)Android.onError("
                    + "'Pemutar resmi: media gagal dimuat (server/format).');}"
                    + "}catch(e){}},2000);})();";
            view.evaluateJavascript(js, null);
        } catch (Exception ignored) {
        }
    }

    private void setupWeb() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(true);
        s.setAllowFileAccessFromFileURLs(true);
        s.setAllowUniversalAccessFromFileURLs(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setUserAgentString(Http.UA);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setBackgroundColor(Color.BLACK);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage message) {
                if (message == null) return false;
                String m = message.message() == null ? "" : message.message();
                String low = m.toLowerCase(java.util.Locale.ROOT);
                // Teks Inggris bawaan Chromium ("Media could not be loaded ...")
                // muncul sebagai pesan konsol/video error di pemutar resmi (mis. Krisak/Wonogiri).
                // Teruskan sebagai error Bahasa Indonesia agar WebView disembunyikan.
                if (low.contains("could not be loaded")
                        || low.contains("mediaerror")
                        || low.contains("format is not supported")) {
                    ui.post(() -> showError(getString(R.string.media_gagal),
                            getString(R.string.media_gagal_ket)));
                    return true;
                }
                return false;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view,
                                                              WebResourceRequest request) {
                // Siaran Karanganyar (.m3u8 + segmen) hanya mengizinkan Referer/Origin
                // domain resmi. Teruskan header itu untuk host stream-nya saja,
                // sama seperti yang dilakukan dashboard resmi di browser.
                try {
                    String u = request.getUrl() == null ? "" : request.getUrl().toString();
                    if (!u.contains("cctv.karanganyarkab.go.id/stream/")) return null;
                    java.net.HttpURLConnection c =
                            (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
                    c.setConnectTimeout(10000);
                    c.setReadTimeout(20000);
                    c.setRequestProperty("User-Agent", Http.UA);
                    c.setRequestProperty("Referer", Repo.KRA_SITE + "/");
                    c.setRequestProperty("Origin", Repo.KRA_SITE);
                    java.util.Map<String, String> reqHeaders = request.getRequestHeaders();
                    if (reqHeaders != null) {
                        for (java.util.Map.Entry<String, String> e : reqHeaders.entrySet()) {
                            if (!"Referer".equalsIgnoreCase(e.getKey())
                                    && !"Origin".equalsIgnoreCase(e.getKey())) {
                                c.setRequestProperty(e.getKey(), e.getValue());
                            }
                        }
                    }
                    int code = c.getResponseCode();
                    String mime = c.getContentType();
                    if (mime == null) {
                        mime = u.contains(".m3u8")
                                ? "application/vnd.apple.mpegurl" : "video/mp2t";
                    }
                    String reason = code == 200 ? "OK" : ("HTTP " + code);
                    java.util.Map<String, String> respHeaders = new java.util.HashMap<>();
                    for (java.util.Map.Entry<String, java.util.List<String>> e
                            : c.getHeaderFields().entrySet()) {
                        if (e.getKey() == null || e.getValue() == null
                                || e.getValue().isEmpty()) continue;
                        respHeaders.put(e.getKey(), e.getValue().get(0));
                    }
                    return new WebResourceResponse(mime, "UTF-8", code, reason,
                            respHeaders, c.getInputStream());
                } catch (Exception ignored) {
                    return null;
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (url != null && url.startsWith("about:")) return;
                if ("youtube".equals(playerMode) || "twitch".equals(playerMode)) {
                    ui.removeCallbacks(watchdog);
                    hideLoading();
                } else if ("iframe".equals(liveType)) {
                    ui.removeCallbacks(watchdog);
                    hideLoading();
                    installIframeVideoMonitor(view);
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    showError(getString(R.string.gagal_muat),
                            String.valueOf(error != null ? error.getDescription() : ""));
                }
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler,
                                           android.net.http.SslError error) {
                // Beberapa situs pemerintah memakai sertifikat yang tidak lengkap.
                handler.proceed();
            }
        });
    }

    private void mulai() {
        stopPlayback();

        frameShown = false;
        triedOfficialFallback = false;
        mulaiAt = SystemClock.elapsedRealtime();
        errorBox.setVisibility(View.GONE);
        loadingBox.setVisibility(View.VISIBLE);
        liveBadge.setVisibility(View.VISIBLE);
        loadingText.setText(R.string.menghubungkan);
        btnExtend.setText(R.string.perpanjang);

        endAt = SystemClock.elapsedRealtime() + DURASI;
        aktif = true;
        paused = false;
        barCountdown.setProgress(0);
        tvCountdown.setText(R.string.hitung_mundur_awal);

        ui.removeCallbacks(tick);
        ui.post(tick);
        ui.removeCallbacks(watchdog);
        ui.postDelayed(watchdog, 15000);

        attempt();
    }

    private void attempt() {
        if ("mjpeg".equals(playerMode)) {
            mjpeg.setVisibility(View.VISIBLE);
            web.setVisibility(View.GONE);
            pool.execute(() -> {
                final String token = Repo.token();
                ui.post(() -> {
                    if (!aktif) return;
                    if (token == null) {
                        showError(getString(R.string.token_gagal),
                                getString(R.string.token_gagal_ket));
                        return;
                    }
                    mjpeg.start(Repo.mjpegUrl(id, token), Repo.sukoHeaders(),
                            new MjpegView.Listener() {
                                @Override
                                public void onFrame() {
                                    if (frameShown) return;
                                    frameShown = true;
                                    ui.removeCallbacks(watchdog);
                                    hideLoading();
                                }

                                @Override
                                public void onError(String message) {
                                    showError(getString(R.string.stream_gagal), message);
                                }
                            });
                });
            });
        } else if ("youtube".equals(playerMode)) {
            mjpeg.setVisibility(View.GONE);
            web.setVisibility(View.VISIBLE);
            String sep = youtubeUrl.contains("?") ? "&" : "?";
            String url = youtubeUrl + sep
                    + "autoplay=1&mute=1&playsinline=1&rel=0&modestbranding=1&controls=0&disablekb=1";
            web.loadUrl(url);
        } else if ("twitch".equals(playerMode)) {
            mjpeg.setVisibility(View.GONE);
            web.setVisibility(View.VISIBLE);
            String parent = "localhost";
            try {
                android.net.Uri u = android.net.Uri.parse(pageUrl);
                if (u.getHost() != null) parent = u.getHost();
            } catch (Exception ignored) {
            }
            String sep = twitchUrl.contains("?") ? "&" : "?";
            web.loadUrl(twitchUrl + sep + "parent=" + parent + "&muted=true&autoplay=true");
        } else if ("hls".equals(playerMode)) {
            mjpeg.setVisibility(View.GONE);
            web.setVisibility(View.VISIBLE);
            String url = "file:///android_asset/player_hls.html?u=" + Repo.enc(liveUrl);
            if (Src.KARANGANYAR.equals(source)) {
                java.util.Map<String, String> hdrs = Http.h(
                        "Referer", Repo.KRA_SITE + "/", "Origin", Repo.KRA_SITE);
                web.loadUrl(url, hdrs);
            } else {
                web.loadUrl(url);
            }
        } else if ("flv".equals(playerMode)) {
            mjpeg.setVisibility(View.GONE);
            web.setVisibility(View.VISIBLE);
            String url = "file:///android_asset/player.html?u=" + Repo.enc(liveUrl);
            web.loadUrl(url);
        } else {
            mjpeg.setVisibility(View.GONE);
            web.setVisibility(View.VISIBLE);
            loadingText.setText(R.string.menghubungkan_resmi);
            web.loadUrl(pageUrl);
        }
    }

    private void stopPlayback() {
        mjpeg.stop();
        mjpeg.setVisibility(View.GONE);
        if (web.getVisibility() == View.VISIBLE) {
            web.stopLoading();
            web.loadUrl("about:blank");
        }
        web.setVisibility(View.GONE);
        liveBadge.setVisibility(View.GONE);
    }

    private void hideLoading() {
        loadingBox.setVisibility(View.GONE);
    }

    private void showError(String title, String text) {
        aktif = false;
        ui.removeCallbacks(tick);
        ui.removeCallbacks(watchdog);
        mjpeg.stop();
        if (web.getVisibility() == View.VISIBLE) {
            web.stopLoading();
            web.loadUrl("about:blank");
            web.setVisibility(View.GONE);
        }
        loadingBox.setVisibility(View.GONE);
        liveBadge.setVisibility(View.GONE);
        errorTitle.setText(title);
        errorText.setText(text);
        errorBox.setVisibility(View.VISIBLE);
        btnExtend.setText(R.string.cobaLagi);
        tvCountdown.setText(R.string.dihentikan);
        barCountdown.setProgress(0);
    }

    private void selesai() {
        aktif = false;
        ui.removeCallbacks(tick);
        stopPlayback();
        loadingBox.setVisibility(View.GONE);
        errorTitle.setText(R.string.dijeda);
        errorText.setText(R.string.dijeda_ket);
        errorBox.setVisibility(View.VISIBLE);
        btnExtend.setText(R.string.putar_lagi);
        tvCountdown.setText(R.string.hitung_mundur_habis);
        barCountdown.setProgress(180);
    }

    private class Bridge {
        @JavascriptInterface
        public void onPlaying() {
            ui.post(() -> {
                ui.removeCallbacks(watchdog);
                hideLoading();
            });
        }

        @JavascriptInterface
        public void onError(String message) {
            ui.post(() -> {
                // Karanganyar H.265: bila HLS langsung gagal di perangkat ini,
                // coba sekali lewat dashboard resmi (#slug) yang punya jalur WASM.
                if (Src.KARANGANYAR.equals(source) && "hls".equals(playerMode)
                        && !triedOfficialFallback && aktif) {
                    triedOfficialFallback = true;
                    playerMode = "iframe";
                    loadingBox.setVisibility(View.VISIBLE);
                    loadingText.setText(R.string.menghubungkan_resmi);
                    web.setVisibility(View.VISIBLE);
                    web.loadUrl(pageUrl);
                    return;
                }
                showError(getString(R.string.stream_gagal),
                        message == null ? "" : message);
            });
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (paused && aktif) {
            paused = false;
            attempt();
            ui.removeCallbacks(watchdog);
            ui.postDelayed(watchdog, 15000);
            ui.post(tick);
        }
    }

    @Override
    protected void onStop() {
        if (aktif) paused = true;
        ui.removeCallbacks(tick);
        ui.removeCallbacks(watchdog);
        mjpeg.stop();
        if (web.getVisibility() == View.VISIBLE) web.onPause();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        mjpeg.stop();
        if (web != null) {
            web.loadUrl("about:blank");
            web.onPause();
            web.destroy();
        }
        if (pool != null) pool.shutdownNow();
        super.onDestroy();
    }
}
