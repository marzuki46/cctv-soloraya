package id.cctv.jateng;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.BulletSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.UnderlineSpan;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Alur UI tombol Perbarui dengan dialog custom terang (tanpa markdown mentah):
 * catatan rilis GitHub di-render menjadi heading/bullet/teks tebal yang rapi.
 */
public final class UpdateFlow {

    private UpdateFlow() {}

    private static final class Holder {
        Dialog dialog;
        TextView kicker;
        TextView title;
        TextView sub;
        TextView summary;
        TextView notesTitle;
        View scrollNotes;
        TextView notes;
        Button btnDownload;
        Button btnRelease;
        Button btnClose;
        Updater.Info info;
    }

    public static void check(final Activity act) {
        check(act, null);
    }

    public static void check(final Activity act, final TextView status) {
        if (act == null || act.isFinishing()) return;
        if (status != null) status.setText("Memeriksa GitHub Release terbaru…");

        final Holder h = showDialog(act);
        Updater.checkAsync(act, new Updater.Callback() {
            @Override
            public void onChecking() {
            }

            @Override
            public void onResult(final Updater.Info info, final String message) {
                act.runOnUiThread(() -> {
                    if (act.isFinishing() || h.dialog == null || !h.dialog.isShowing()) return;
                    if (status != null) status.setText(message);
                    bindResult(act, h, info, message);
                });
            }

            @Override
            public void onError(final String message) {
                act.runOnUiThread(() -> {
                    if (act.isFinishing() || h.dialog == null || !h.dialog.isShowing()) return;
                    if (status != null) status.setText(message);
                    bindError(h, message);
                });
            }
        });
    }

    private static Holder showDialog(Activity act) {
        final Holder h = new Holder();
        final Dialog dialog = new Dialog(act);
        dialog.setContentView(R.layout.dialog_update);
        dialog.setCanceledOnTouchOutside(true);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = (int) (act.getResources().getDisplayMetrics().widthPixels * 0.92f);
            lp.height = android.view.WindowManager.LayoutParams.WRAP_CONTENT;
            w.setAttributes(lp);
        }
        h.dialog = dialog;
        h.kicker = dialog.findViewById(R.id.tvUpdateKicker);
        h.title = dialog.findViewById(R.id.tvUpdateTitle);
        h.sub = dialog.findViewById(R.id.tvUpdateSub);
        h.summary = dialog.findViewById(R.id.tvUpdateSummary);
        h.notesTitle = dialog.findViewById(R.id.tvUpdateNotesTitle);
        h.scrollNotes = dialog.findViewById(R.id.scrollUpdateNotes);
        h.notes = dialog.findViewById(R.id.tvUpdateNotes);
        h.btnDownload = dialog.findViewById(R.id.btnUpdateDownload);
        h.btnRelease = dialog.findViewById(R.id.btnUpdateRelease);
        h.btnClose = dialog.findViewById(R.id.btnUpdateClose);

        View.OnClickListener close = v -> dialog.dismiss();
        View btnX = dialog.findViewById(R.id.btnUpdateX);
        if (btnX != null) btnX.setOnClickListener(close);
        if (h.btnClose != null) h.btnClose.setOnClickListener(close);
        if (h.btnRelease != null) h.btnRelease.setVisibility(View.GONE);
        if (h.btnDownload != null) h.btnDownload.setVisibility(View.GONE);
        dialog.show();
        return h;
    }

    private static void bindResult(final Activity act, final Holder h,
                                   final Updater.Info info, String message) {
        h.info = info;
        if (h.kicker != null) {
            h.kicker.setText(info.newer ? "PEMBARUAN TERSEDIA" : "VERSI TERBARU");
        }
        if (h.title != null) {
            h.title.setText("CCTV Soloraya "
                    + (info.tag == null || info.tag.isEmpty() ? "" : info.tag));
        }
        if (h.sub != null) {
            h.sub.setText(info.newer
                    ? ("Terpasang v" + info.currentVersion + "  →  " + info.tag)
                    : ("Terpasang v" + info.currentVersion + "  ·  sudah terbaru"));
        }
        if (h.summary != null) h.summary.setText(message);

        String notes = info.notes == null ? "" : info.notes.trim();
        if (!notes.isEmpty()) {
            if (h.notesTitle != null) h.notesTitle.setVisibility(View.VISIBLE);
            if (h.scrollNotes != null) h.scrollNotes.setVisibility(View.VISIBLE);
            if (h.notes != null) {
                h.notes.setText(markdownToSpannable(notes));
                h.notes.setMovementMethod(LinkMovementMethod.getInstance());
            }
        } else {
            if (h.notesTitle != null) h.notesTitle.setVisibility(View.GONE);
            if (h.scrollNotes != null) h.scrollNotes.setVisibility(View.GONE);
        }

        if (h.btnDownload != null) {
            h.btnDownload.setVisibility(info.newer ? View.VISIBLE : View.GONE);
            h.btnDownload.setOnClickListener(v -> {
                h.dialog.dismiss();
                Updater.downloadAndInstall(act, info, null);
            });
        }
        if (h.btnRelease != null) {
            boolean showRelease = info.pageUrl != null && !info.pageUrl.isEmpty();
            h.btnRelease.setVisibility(showRelease ? View.VISIBLE : View.GONE);
            if (showRelease) {
                h.btnRelease.setOnClickListener(v -> {
                    try {
                        act.startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse(info.pageUrl)));
                    } catch (Exception ignored) {
                    }
                });
            }
        }
    }

    private static void bindError(Holder h, String message) {
        if (h.kicker != null) h.kicker.setText("PEMBARUAN APLIKASI");
        if (h.title != null) h.title.setText("Tidak dapat memeriksa");
        if (h.sub != null) h.sub.setText("Periksa internet lalu coba lagi");
        if (h.summary != null) h.summary.setText(message);
        if (h.notesTitle != null) h.notesTitle.setVisibility(View.GONE);
        if (h.scrollNotes != null) h.scrollNotes.setVisibility(View.GONE);
        if (h.btnDownload != null) h.btnDownload.setVisibility(View.GONE);
        if (h.btnRelease != null) h.btnRelease.setVisibility(View.GONE);
    }

    /* ------------------------------------------------------------ markdown -> teks rapi */

    private static final Pattern INLINE = Pattern.compile(
            "(\\*\\*([^*]+)\\*\\*|`([^`]+)`|\\[([^\\]]+)\\]\\([^)]+\\))");

    /** Render subset markdown catatan rilis: heading, bullet, **bold**, `code`, [link](url). */
    public static Spannable markdownToSpannable(String md) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (md == null) return sb;
        String[] lines = md.replace("\r\n", "\n").replace("\r", "\n").split("\n", -1);
        int dark = Color.parseColor("#12263F");
        int accent = Color.parseColor("#1F6FEB");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                if (sb.length() > 0) sb.append("\n");
                continue;
            }
            // Heading: ## / ### dst.
            int hashes = 0;
            while (hashes < line.length() && line.charAt(hashes) == '#') hashes++;
            if (hashes >= 1 && hashes <= 6 && line.length() > hashes
                    && line.charAt(hashes) == ' ') {
                if (sb.length() > 0) sb.append("\n");
                String text = line.substring(hashes + 1).trim();
                int start = sb.length();
                appendInline(sb, text, dark, accent);
                int end = sb.length();
                sb.setSpan(new StyleSpan(Typeface.BOLD), start, end,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new ForegroundColorSpan(dark), start, end,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new RelativeSizeSpan(hashes <= 2 ? 1.15f : 1.05f), start, end,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.append("\n");
                continue;
            }
            // Bullet: - item / * item
            if (line.startsWith("- ") || line.startsWith("* ")) {
                String text = line.substring(2).trim();
                int start = sb.length();
                sb.append("•  ");
                appendInline(sb, text, dark, accent);
                int end = sb.length();
                sb.setSpan(new BulletSpan(18), start, end,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.append("\n");
                continue;
            }
            appendInline(sb, line, dark, accent);
            sb.append("\n");
        }
        while (sb.length() > 0 && sb.charAt(sb.length() - 1) == '\n') {
            sb.delete(sb.length() - 1, sb.length());
        }
        return sb;
    }

    private static void appendInline(SpannableStringBuilder sb, String text,
                                     int dark, int accent) {
        Matcher m = INLINE.matcher(text);
        int last = 0;
        while (m.find()) {
            if (m.start() > last) sb.append(text, last, m.start());
            int start = sb.length();
            if (m.group(2) != null) {           // **bold**
                sb.append(m.group(2));
                sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new ForegroundColorSpan(dark), start, sb.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(3) != null) {    // `code`
                sb.append(m.group(3));
                sb.setSpan(new ForegroundColorSpan(accent), start, sb.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new TypefaceSpan(Typeface.MONOSPACE), start, sb.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(4) != null) {    // [teks](url)
                sb.append(m.group(4));
                sb.setSpan(new ForegroundColorSpan(accent), start, sb.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new UnderlineSpan(), start, sb.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            last = m.end();
        }
        if (last < text.length()) sb.append(text, last, text.length());
    }
}
