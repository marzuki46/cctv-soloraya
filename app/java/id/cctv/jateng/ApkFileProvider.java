package id.cctv.jateng;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.UriMatcher;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Provider minimal (tanpa androidx) untuk menyerahkan file APK hasil unduhan
 * updater kepada installer sistem lewat content:// — file:// dilarang di
 * Android modern (FileUriExposedException).
 * Hanya melayani file di cacheDir/updates/.
 */
public class ApkFileProvider extends ContentProvider {

    public static final String AUTHORITY = "id.cctv.jateng.apkprovider";
    private static final int URI_APK = 1;
    private static final UriMatcher MATCHER = new UriMatcher(UriMatcher.NO_MATCH);

    static {
        MATCHER.addURI(AUTHORITY, "*", URI_APK);
    }

    public static Uri uriFor(Context ctx, File apk) {
        return Uri.parse("content://" + AUTHORITY + "/" + apk.getName());
    }

    public static File updatesDir(Context ctx) {
        File dir = new File(ctx.getCacheDir(), "updates");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        String last = uri.getLastPathSegment();
        if (last == null) throw new FileNotFoundException("URI APK tidak valid");
        // Anti path-traversal: hanya nama berkas polos di folder updates.
        String safe = last.replace("/", "_").replace("..", "_");
        File f = new File(updatesDir(getContext()), safe);
        if (!f.exists()) throw new FileNotFoundException("File APK tidak ditemukan: " + safe);
        return f;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        try {
            File f = resolve(uri);
            MatrixCursor cur = new MatrixCursor(new String[]{"_display_name", "_size"});
            cur.addRow(new Object[]{f.getName(), f.length()});
            return cur;
        } catch (Exception e) {
            return new MatrixCursor(new String[]{"_display_name", "_size"});
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Provider ini hanya-baca");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Provider ini hanya-baca");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Provider ini hanya-baca");
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        File f = resolve(uri);
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }
}
