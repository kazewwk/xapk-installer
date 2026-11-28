package io.github.kazewwk.xapkinstaller.test;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.res.AssetManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Objects;

// Android can start this provider in the test APK's own process.
public class FixtureProvider extends ContentProvider {
    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        if ("sample.apk".equals(name)) {
            return "application/vnd.android.package-archive";
        }
        if ("sample.xapk".equals(name)) {
            return "application/xapk-package-archive";
        }
        if ("sample.apks".equals(name)) {
            return "application/x-apks-package-archive";
        }
        return null;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        if (getType(uri) == null) {
            throw new IllegalArgumentException("Unknown fixture: " + uri);
        }
        String[] columns = projection == null
                ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}
                : projection;
        Object[] row = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) {
                row[i] = uri.getLastPathSegment();
            }
        }
        MatrixCursor cursor = new MatrixCursor(columns);
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String mime = getType(uri);
        if (mime == null || !"r".equals(mode)) {
            throw new FileNotFoundException("Expected a read-only fixture: " + uri);
        }
        AssetManager assets = Objects.requireNonNull(getContext()).getAssets();
        return openPipeHelper(uri, mime, null, uri.getLastPathSegment(), (pipe, path, type, options, name) -> {
            try (OutputStream output = new ParcelFileDescriptor.AutoCloseOutputStream(pipe);
                 InputStream input = assets.open(name)) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                }
            } catch (IOException ignored) {
                // The installer can close a probe stream before reading it.
            }
        });
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
