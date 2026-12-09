package id.cctv.jateng;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class CameraAdapter extends BaseAdapter {

    public interface Host {
        void onOpen(Camera c);

        void onFav(Camera c);

        void onTest(Camera c);

        void request(Camera c);

        Bitmap bitmap(Camera c);

        String sourceLabel(String source);
    }

    private final LayoutInflater inflater;
    private final Host host;
    private final Set<String> favs;
    private List<Camera> items = new ArrayList<>();

    public CameraAdapter(Context ctx, Host host, Set<String> favs) {
        this.inflater = LayoutInflater.from(ctx);
        this.host = host;
        this.favs = favs;
    }

    public void setItems(List<Camera> items) {
        this.items = items;
    }

    /** Rebind hanya satu kartu (tanpa kedip satu grid) setelah hasil tesnya datang. */
    public void updateItem(Camera c, android.widget.GridView grid) {
        for (int i = 0; i < items.size(); i++) {
            Camera it = items.get(i);
            if (it == c || it.key().equals(c.key())) {
                int childIdx = i - grid.getFirstVisiblePosition();
                if (childIdx < 0 || childIdx >= grid.getChildCount()) return;
                View child = grid.getChildAt(childIdx);
                if (child != null) getView(i, child, grid);
                return;
            }
        }
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Camera getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View v = convertView;
        Holder h;
        if (v == null) {
            v = inflater.inflate(R.layout.item_camera, parent, false);
            h = new Holder(v);
            v.setTag(h);
        } else {
            h = (Holder) v.getTag();
        }

        final Camera c = items.get(position);

        h.name.setText(c.name);
        h.meta.setText(host.sourceLabel(c.source) + " · "
                + (c.id.length() > 8 ? "kanal resmi" : "#" + c.id));

        if (c.online == null) {
            pill(h.status, "MEMUAT", R.drawable.bg_pill_unknown, 0xFFFFD47A);
        } else if (c.online) {
            pill(h.status, "ONLINE", R.drawable.bg_pill_live, 0xFF7BF0B2);
        } else {
            pill(h.status, "NONAKTIF", R.drawable.bg_pill_off, 0xFFFFA3A3);
        }

        if (c.pingMs != null) {
            long ms = c.pingMs;
            int bg = ms <= 500 ? R.drawable.bg_ping_good
                    : ms <= 1500 ? R.drawable.bg_ping_mid : R.drawable.bg_ping_bad;
            int fg = ms <= 500 ? 0xFF7BF0B2 : ms <= 1500 ? 0xFFFFD47A : 0xFFFFA3A3;
            pill(h.ping, ms + " ms", bg, fg);
            h.ping.setVisibility(View.VISIBLE);
        } else if (c.pingError != null) {
            pill(h.ping, "gagal", R.drawable.bg_ping_bad, 0xFFFFA3A3);
            h.ping.setVisibility(View.VISIBLE);
        } else if (c.online == Boolean.FALSE) {
            pill(h.ping, "—", R.drawable.bg_pill, 0xFF8FA1BD);
            h.ping.setVisibility(View.VISIBLE);
        } else {
            h.ping.setVisibility(View.GONE);
        }

        boolean punyaGambar = "mjpeg".equals(c.liveType) || "flv".equals(c.liveType);
        Bitmap b = punyaGambar ? host.bitmap(c) : null;
        if (b != null && !b.isRecycled()) {
            h.thumb.setImageBitmap(b);
            h.thumb.setVisibility(View.VISIBLE);
            h.ph.setVisibility(View.GONE);
        } else {
            h.thumb.setImageDrawable(null);
            h.thumb.setVisibility(View.INVISIBLE);
            h.ph.setVisibility(View.VISIBLE);
            h.phText.setText(placeholderText(c));
        }
        h.thumb.setAlpha(c.online == Boolean.FALSE ? 0.32f : 1f);

        if (c.imgState == 0 && c.online != Boolean.FALSE) host.request(c);

        boolean fav = favs.contains(c.key());
        h.fav.setImageResource(fav ? R.drawable.ic_star_on : R.drawable.ic_star);
        h.fav.setColorFilter(fav ? 0xFFFFC247 : 0xFF93A3BF);
        h.fav.setOnClickListener(view -> host.onFav(c));

        v.setOnClickListener(view -> host.onOpen(c));
        v.setOnLongClickListener(view -> {
            host.onTest(c);
            return true;
        });
        return v;
    }

    private String placeholderText(Camera c) {
        if ("hls".equals(c.liveType)) {
            if (c.online == Boolean.FALSE) return "Kamera tidak merespons";
            return "Live streaming · ketuk untuk membuka";
        }
        if ("youtube".equals(c.liveType) || "iframe".equals(c.liveType)) {
            if (c.online == Boolean.FALSE) return "Pemutar resmi tidak merespons";
            return "Pemutar resmi · ketuk untuk membuka";
        }
        if (c.online == Boolean.FALSE) return "Kamera nonaktif";
        if (c.imgState == 3) return "Gambar gagal dimuat";
        if (c.online == null || c.imgState == 1) return "Menyiapkan…";
        return "Ketuk untuk membuka";
    }

    private void pill(TextView tv, String text, int bg, int color) {
        tv.setText(text);
        tv.setBackgroundResource(bg);
        tv.setTextColor(color);
    }

    private static class Holder {
        final AspectImageView thumb;
        final LinearLayout ph;
        final TextView phText;
        final TextView status;
        final TextView ping;
        final TextView name;
        final TextView meta;
        final ImageView fav;

        Holder(View v) {
            thumb = v.findViewById(R.id.thumb);
            ph = v.findViewById(R.id.placeholder);
            phText = v.findViewById(R.id.placeholderText);
            status = v.findViewById(R.id.statusPill);
            ping = v.findViewById(R.id.pingPill);
            name = v.findViewById(R.id.name);
            meta = v.findViewById(R.id.meta);
            fav = v.findViewById(R.id.fav);
        }
    }
}
