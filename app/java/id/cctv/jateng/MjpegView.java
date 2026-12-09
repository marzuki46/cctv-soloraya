package id.cctv.jateng;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;

/** Pemutar MJPEG sederhana (multipart/x-mixed-replace) tanpa library. */
public class MjpegView extends View {

    public interface Listener {
        void onFrame();

        void onError(String message);
    }

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF dst = new RectF();
    private volatile Bitmap bmp;
    private Thread thread;
    private volatile boolean running;
    private HttpURLConnection conn;
    private Listener listener;

    public MjpegView(Context context) {
        super(context);
        init();
    }

    public MjpegView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public MjpegView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        init();
    }

    private void init() {
        setBackgroundColor(Color.BLACK);
    }

    public void start(String url, Map<String, String> headers, Listener l) {
        stop();
        listener = l;
        running = true;
        thread = new Thread(() -> loop(url, headers), "mjpeg-view");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        running = false;
        thread = null;
        HttpURLConnection c = conn;
        conn = null;
        if (c != null) {
            try {
                c.disconnect();
            } catch (Exception ignored) {
            }
        }
    }

    private void loop(String url, Map<String, String> headers) {
        byte[] data = new byte[256 * 1024];
        int len = 0;
        String error = null;

        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            conn = c;
            c.setConnectTimeout(12000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", Http.UA);
            c.setRequestProperty("Accept", "*/*");
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    if (e.getValue() != null) c.setRequestProperty(e.getKey(), e.getValue());
                }
            }

            InputStream in = c.getInputStream();
            byte[] buf = new byte[16 * 1024];
            int n;

            while (running && (n = in.read(buf)) > 0) {
                if (len + n > data.length) {
                    int soi = findSoi(data, len, 0);
                    if (soi > 0) {
                        System.arraycopy(data, soi, data, 0, len - soi);
                        len -= soi;
                    }
                    if (len + n > data.length) {
                        byte[] bigger = new byte[Math.max(len + n + 128 * 1024, data.length * 2)];
                        System.arraycopy(data, 0, bigger, 0, len);
                        data = bigger;
                    }
                }
                System.arraycopy(buf, 0, data, len, n);
                len += n;

                while (running) {
                    int soi = findSoi(data, len, 0);
                    if (soi < 0) {
                        len = 0;
                        break;
                    }
                    int eoi = findEoi(data, len, soi + 2);
                    if (eoi < 0) {
                        if (soi > 0) {
                            System.arraycopy(data, soi, data, 0, len - soi);
                            len -= soi;
                        }
                        break;
                    }

                    byte[] jpg = new byte[eoi + 2 - soi];
                    System.arraycopy(data, soi, jpg, 0, jpg.length);

                    int rest = len - (eoi + 2);
                    System.arraycopy(data, eoi + 2, data, 0, rest);
                    len = rest;

                    BitmapFactory.Options opt = new BitmapFactory.Options();
                    // Warna penuh (ARGB_8888 bawaan) — RGB_565 membuat gambar berbintik/berkurang.
                    Bitmap frame = null;
                    try {
                        frame = BitmapFactory.decodeByteArray(jpg, 0, jpg.length, opt);
                    } catch (OutOfMemoryError ignored) {
                    }

                    if (frame != null && running) {
                        final Bitmap f = frame;
                        post(() -> {
                            if (!running) {
                                if (!f.isRecycled()) f.recycle();
                                return;
                            }
                            Bitmap prev = bmp;
                            bmp = f;
                            // Aman: post() & onDraw sama-sama di UI thread.
                            if (prev != null && prev != f && !prev.isRecycled()) prev.recycle();
                            invalidate();
                            if (listener != null) listener.onFrame();
                        });
                    }
                }
            }
        } catch (Exception e) {
            if (running) {
                error = e.getClass().getSimpleName()
                        + (e.getMessage() != null ? ": " + e.getMessage() : "");
            }
        } finally {
            running = false;
            if (error != null) {
                final String msg = error;
                post(() -> {
                    if (listener != null) listener.onError(msg);
                });
            }
        }
    }

    private static int findSoi(byte[] d, int len, int from) {
        for (int i = Math.max(0, from); i + 1 < len; i++) {
            if ((d[i] & 0xFF) == 0xFF && (d[i + 1] & 0xFF) == 0xD8) return i;
        }
        return -1;
    }

    private static int findEoi(byte[] d, int len, int from) {
        for (int i = Math.max(0, from); i + 1 < len; i++) {
            if ((d[i] & 0xFF) == 0xFF && (d[i + 1] & 0xFF) == 0xD9) return i;
        }
        return -1;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(Color.BLACK);
        Bitmap b = bmp;
        if (b == null || b.isRecycled()) return;

        float vw = getWidth();
        float vh = getHeight();
        if (vw <= 0 || vh <= 0) return;

        // Contain (letterbox hitam seperti web) — bukan center-crop yang memotong
        // pinggir gambar (timestamp kamera) dan memperbesar piksel hingga pecah.
        float scale = Math.min(vw / b.getWidth(), vh / b.getHeight());
        float w = b.getWidth() * scale;
        float h = b.getHeight() * scale;
        dst.set((vw - w) / 2f, (vh - h) / 2f, (vw + w) / 2f, (vh + h) / 2f);

        canvas.drawBitmap(b, null, dst, paint);
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}
