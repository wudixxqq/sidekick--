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
        if (extras == null) {
            throw new IllegalArgumentException("Missing bridge extras");
        }
        if (LocalBridgeContract.METHOD_RECORD_DIAGNOSTIC.equals(method)) {
            return recordDiagnostic(extras);
        }
        if (LocalBridgeContract.METHOD_UPDATE_PREFERENCES.equals(method)) {
            return updatePreferences(extras);
        }
        if (LocalBridgeContract.METHOD_COMMIT_PHOTO_IMPORT.equals(method)) {
            Bundle result = new Bundle();
            try {
                LocalDataStore.commitPhotoImport(context());
                result.putBoolean("saved", true);
            } catch (Exception error) {
                result.putBoolean("saved", false);
                result.putString("error", describe(error));
            }
            return result;
        }
        throw new IllegalArgumentException("Unsupported bridge call");
    }

    private Bundle recordDiagnostic(Bundle extras) {
        String report = extras.getString(LocalBridgeContract.EXTRA_REPORT);
        if (report == null || report.length() > MAX_REPORT_CHARS) {
            throw new IllegalArgumentException("Invalid diagnostic report size");
        }
        try {
            JSONObject json = new JSONObject(report);
            int schema = json.optInt("schema");
            if ((schema != 2 && schema != 3)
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

    private Bundle updatePreferences(Bundle extras) {
        Bundle result = new Bundle();
        try {
            Bundle values = extras.getBundle(LocalBridgeContract.EXTRA_VALUES);
            if (values == null || values.size() > 16) {
                throw new IllegalArgumentException("Invalid preference update");
            }
            for (String key : values.keySet()) {
                Object value = values.get(key);
                if (FeaturePreferences.isBooleanKey(key) && value instanceof Boolean) {
                    continue;
                }
                if (FeaturePreferences.isStringKey(key)
                        && value instanceof String
                        && ((String) value).length() <= 200) {
                    continue;
                }
                throw new IllegalArgumentException("Invalid preference key or value: " + key);
            }
            boolean applied = RemotePreferenceUpdates.submit(
                    context(),
                    values,
                    extras.getBoolean(LocalBridgeContract.EXTRA_RECORD_LOCATION, false),
                    extras.getBoolean(LocalBridgeContract.EXTRA_RECORD_WIFI, false));
            result.putBoolean("applied", applied);
            result.putBoolean("queued", !applied);
        } catch (RuntimeException error) {
            result.putBoolean("applied", false);
            result.putBoolean("queued", false);
            result.putString("error", describe(error));
        }
        return result;
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        enforceCaller();
        if (uri.getPathSegments().size() != 1) {
            throw new FileNotFoundException("Unsupported bridge path");
        }
        String path = uri.getPathSegments().get(0);
        if ("photo".equals(path) && "r".equals(mode)) {
            File file = LocalDataStore.photoFile(context());
            if (!file.isFile()) {
                throw new FileNotFoundException("No replacement image configured");
            }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        }
        if ("photo-import".equals(path) && mode.startsWith("w")) {
            return ParcelFileDescriptor.open(
                    LocalDataStore.photoImportFile(context()),
                    ParcelFileDescriptor.MODE_CREATE
                            | ParcelFileDescriptor.MODE_TRUNCATE
                            | ParcelFileDescriptor.MODE_WRITE_ONLY);
        }
        throw new FileNotFoundException("Unsupported bridge path or mode");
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
