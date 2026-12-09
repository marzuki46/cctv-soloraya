package id.cctv.jateng;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Peta titik lokal offline: menggambar titik kamera (koordinat publik) & posisi
 * pengguna dari bounding-box data itu sendiri — tanpa tile online / API key.
 */
public class MapPointsView extends View {

    private final List<Camera> points = new ArrayList<>();
    private double userLat = Double.NaN;
    private double userLng = Double.NaN;
    private int nearestIndex = -1;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint camPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint userPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public MapPointsView(Context context) {
        super(context);
        init();
    }

    public MapPointsView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public MapPointsView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        gridPaint.setColor(Color.parseColor("#D9E4F2"));
        gridPaint.setStrokeWidth(dp(1f));
        camPaint.setColor(Color.parseColor("#1F6FEB"));
        userPaint.setColor(Color.parseColor("#1F6FEB"));
        haloPaint.setColor(Color.parseColor("#331F6FEB"));
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(Color.WHITE);
        strokePaint.setStrokeWidth(dp(2f));
        textPaint.setColor(Color.parseColor("#12263F"));
        textPaint.setTextSize(sp(11f));
        textPaint.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        setBackgroundColor(Color.TRANSPARENT);
    }

    public void setData(List<Camera> cameras, double[] userLatLng, int nearest) {
        points.clear();
        if (cameras != null) {
            for (Camera c : cameras) if (c.hasCoords()) points.add(c);
        }
        if (userLatLng != null && userLatLng.length >= 2) {
            userLat = userLatLng[0];
            userLng = userLatLng[1];
        } else {
            userLat = Double.NaN;
            userLng = Double.NaN;
        }
        nearestIndex = nearest;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        for (int i = 1; i < 4; i++) {
            canvas.drawLine(w * i / 4f, 0, w * i / 4f, h, gridPaint);
            canvas.drawLine(0, h * i / 4f, w, h * i / 4f, gridPaint);
        }

        if (points.isEmpty()) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.parseColor("#58708F"));
            p.setTextSize(sp(12.5f));
            p.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("Belum ada koordinat kamera", w / 2f, h / 2f + sp(5f), p);
            return;
        }

        double minLat = Double.MAX_VALUE, maxLat = -Double.MAX_VALUE;
        double minLng = Double.MAX_VALUE, maxLng = -Double.MAX_VALUE;
        for (Camera c : points) {
            minLat = Math.min(minLat, c.lat);
            maxLat = Math.max(maxLat, c.lat);
            minLng = Math.min(minLng, c.lng);
            maxLng = Math.max(maxLng, c.lng);
        }
        if (!Double.isNaN(userLat)) {
            minLat = Math.min(minLat, userLat);
            maxLat = Math.max(maxLat, userLat);
            minLng = Math.min(minLng, userLng);
            maxLng = Math.max(maxLng, userLng);
        }
        double padLat = (maxLat - minLat) * 0.15 + 0.002;
        double padLng = (maxLng - minLng) * 0.15 + 0.002;
        minLat -= padLat; maxLat += padLat;
        minLng -= padLng; maxLng += padLng;
        if (maxLat - minLat < 1e-9) { minLat -= 0.01; maxLat += 0.01; }
        if (maxLng - minLng < 1e-9) { minLng -= 0.01; maxLng += 0.01; }

        float padPx = dp(14f);
        for (int i = 0; i < points.size(); i++) {
            Camera c = points.get(i);
            float x = px(c.lng, minLng, maxLng, w, padPx);
            float y = py(c.lat, minLat, maxLat, h, padPx);
            boolean nearest = i == nearestIndex;
            camPaint.setColor(Color.parseColor(nearest ? "#14914F" : "#1F6FEB"));
            float r = dp(nearest ? 8f : 6f);
            canvas.drawCircle(x, y, r, camPaint);
            canvas.drawCircle(x, y, r, strokePaint);
            if (nearest) {
                String label = c.name == null ? "" : c.name;
                if (label.length() > 22) label = label.substring(0, 22) + "…";
                float tx = Math.min(Math.max(x + dp(10f), padPx), w - dp(90f));
                canvas.drawText(label, tx, y - dp(10f), textPaint);
            }
        }

        if (!Double.isNaN(userLat)) {
            float x = px(userLng, minLng, maxLng, w, padPx);
            float y = py(userLat, minLat, maxLat, h, padPx);
            canvas.drawCircle(x, y, dp(16f), haloPaint);
            canvas.drawCircle(x, y, dp(8f), userPaint);
            canvas.drawCircle(x, y, dp(8f), strokePaint);
            canvas.drawText("Kamu", Math.min(x + dp(12f), w - dp(50f)), y + dp(4f), textPaint);
        }
    }

    private float px(double lng, double min, double max, int w, float pad) {
        float t = (float) ((lng - min) / (max - min));
        return pad + t * Math.max(0, w - pad * 2);
    }

    private float py(double lat, double min, double max, int h, float pad) {
        float t = (float) ((lat - min) / (max - min));
        return h - pad - t * Math.max(0, h - pad * 2);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private float sp(float v) {
        return v * getResources().getDisplayMetrics().scaledDensity;
    }
}
