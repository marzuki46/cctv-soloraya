package id.cctv.jateng;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

public final class ImageUtil {

    private ImageUtil() {}

    public static boolean isJpeg(byte[] b) {
        return b != null && b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
    }

    public static Bitmap decode(byte[] jpg, int targetWidth) {
        if (jpg == null || jpg.length == 0) return null;

        BitmapFactory.Options probe = new BitmapFactory.Options();
        probe.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(jpg, 0, jpg.length, probe);
        if (probe.outWidth <= 0 || probe.outHeight <= 0) return null;

        int sample = 1;
        while (probe.outWidth / (sample * 2) >= targetWidth) sample *= 2;

        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inSampleSize = sample;
        // Tanpa RGB_565: thumbnail berwarna penuh seperti sumbernya.
        try {
            return BitmapFactory.decodeByteArray(jpg, 0, jpg.length, opt);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }
}
