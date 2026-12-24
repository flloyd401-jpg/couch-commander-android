package com.tookus.irremote;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.content.res.AssetFileDescriptor;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Minimal FileProvider equivalent (the app is framework-only, no
 * AndroidX) so a downloaded update APK can be handed to the system
 * package installer as a content:// URI with a read grant, instead
 * of a file:// URI (which throws FileUriExposedException on API 24+
 * and is blocked by installers on newer Android).
 *
 * Serves ONLY plain file names inside <cache>/updates/ or
 * <files>/updates/ (see res/xml/file_paths.xml, kept in the usual
 * FileProvider format). Not exported; access is per-URI grant only.
 */
public class UpdateFileProvider extends ContentProvider {
    static final String AUTHORITY = "com.tookus.irremote.fileprovider";
    static final String APK_MIME = "application/vnd.android.package-archive";

    static Uri uriForFile(File file) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
                .appendPath("updates").appendPath(file.getName()).build();
    }

    @Override public boolean onCreate() { return true; }

    private File resolve(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        // Plain file name only: no separators, no traversal, APK only.
        if (name == null || name.contains("/") || name.contains("\\")
                || name.contains("..") || !UpdateProtocol.isApkAsset(name))
            throw new FileNotFoundException("bad update path: " + uri);
        Context ctx = getContext();
        if (ctx == null) throw new FileNotFoundException("no context");
        File[] dirs = { new File(ctx.getCacheDir(), "updates"),
                        new File(ctx.getFilesDir(), "updates") };
        for (File dir : dirs) {
            try {
                File f = new File(dir, name);
                // Canonical check: the file must sit directly in the
                // updates dir, even if a symlink tried to escape it.
                if (f.isFile() && dir.getCanonicalFile().equals(
                        f.getCanonicalFile().getParentFile()))
                    return f;
            } catch (Exception ignored) {}
        }
        throw new FileNotFoundException("update not found: " + name);
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        if (mode == null || !mode.startsWith("r"))
            throw new FileNotFoundException("read-only");
        return ParcelFileDescriptor.open(resolve(uri),
                ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection,
            String selection, String[] selectionArgs, String sortOrder) {
        try {
            File f = resolve(uri);
            MatrixCursor c = new MatrixCursor(new String[]{
                    OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            c.addRow(new Object[]{f.getName(), f.length()});
            return c;
        } catch (FileNotFoundException e) {
            return new MatrixCursor(new String[]{
                    OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        }
    }

    @Override public String getType(Uri uri) { return APK_MIME; }

    // Some OEM installers ask for stream types / an asset descriptor
    // instead of openFile; the ContentProvider defaults return null
    // there, which those installers report as "App not installed".
    @Override public String[] getStreamTypes(Uri uri, String mimeFilter) {
        return new String[]{APK_MIME};
    }

    @Override public AssetFileDescriptor openAssetFile(Uri uri, String mode)
            throws FileNotFoundException {
        return new AssetFileDescriptor(openFile(uri, mode), 0,
                AssetFileDescriptor.UNKNOWN_LENGTH);
    }

    @Override public AssetFileDescriptor openTypedAssetFile(Uri uri,
            String mimeType, android.os.Bundle opts)
            throws FileNotFoundException {
        return openAssetFile(uri, "r");
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("read-only");
    }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s,
            String[] a) { return 0; }
}
