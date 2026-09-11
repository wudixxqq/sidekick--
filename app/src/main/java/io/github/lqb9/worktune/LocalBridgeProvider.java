package io.github.lqb9.worktune;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.Process;

import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;

public final class LocalBridgeProvider extends ContentProvider {
    private static final String TARGET_PACKAGE = "com.tencent.wework";
    private static final int MAX_REPORT_CHARS = 256 * 1024;

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        enforceCaller();
        if (!LocalBridgeContract.METHOD_RECORD_DIAGNOSTIC.equals(method)
                || extras == null) {
            throw new IllegalArgumentException("Unsupported bridge call");
        }
        String report = extras.getString(LocalBridgeContract.EXTRA_REPORT);
        if (report == null || report.length() > MAX_REPORT_CHARS) {
            throw new IllegalArgumentException("Invalid diagnostic report size");
        }
        try {
            JSONObject json = new JSONObject(report);
            if (json.optInt("schema") != 1
                    || !TARGET_PACKAGE.equals(json.optString("targetPackage"))) {
                throw new IllegalArgumentException("Invalid diagnostic report envelope");
            }
        } catch (IllegalArgumentException error) {
            throw error;
        } catch (Exception error) {
            throw new IllegalArgumentException("Invalid diagnostic JSON", error);
        }
        LocalDataStore.saveDiagnostic(context(), report);
        Bundle result = new Bundle();
        result.putBoolean("saved", true);
        return result;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        enforceCaller();
        if (!"r".equals(mode) || uri.getPathSegments().size() != 1
                || !"photo".equals(uri.getPathSegments().get(0))) {
            throw new FileNotFoundException("Unsupported bridge path");
        }
        File file = LocalDataStore.photoFile(context());
        if (!file.isFile()) {
            throw new FileNotFoundException("No replacement image configured");
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return "image/*";
    }

    @Override
    public Cursor query(
            Uri uri,
            String[] projection,
            String selection,
            String[] selectionArgs,
            String sortOrder) {
        throw new UnsupportedOperationException("query is not supported");
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("insert is not supported");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("delete is not supported");
    }

    @Override
    public int update(
            Uri uri,
            ContentValues values,
            String selection,
            String[] selectionArgs) {
        throw new UnsupportedOperationException("update is not supported");
    }

    private void enforceCaller() {
        int uid = Binder.getCallingUid();
        if (uid == Process.myUid()) {
            return;
        }
        String[] packages = context().getPackageManager().getPackagesForUid(uid);
        if (packages != null) {
            for (String packageName : packages) {
                if (TARGET_PACKAGE.equals(packageName)) {
                    return;
                }
            }
        }
        throw new SecurityException("Caller is outside the configured module scope");
    }

    private Context context() {
        Context context = getContext();
        if (context == null) {
            throw new IllegalStateException("Provider context is unavailable");
        }
        return context;
    }
}
