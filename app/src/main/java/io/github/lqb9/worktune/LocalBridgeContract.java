package io.github.lqb9.worktune;

import android.net.Uri;

public final class LocalBridgeContract {
    public static final String METHOD_RECORD_DIAGNOSTIC = "recordDiagnostic";
    public static final String METHOD_UPDATE_PREFERENCES = "updatePreferences";
    public static final String METHOD_COMMIT_PHOTO_IMPORT = "commitPhotoImport";
    public static final String EXTRA_REPORT = "report";
    public static final String EXTRA_VALUES = "values";
    public static final String EXTRA_RECORD_LOCATION = "recordLocation";
    public static final String EXTRA_RECORD_WIFI = "recordWifi";

    private LocalBridgeContract() {
    }

    public static String authority() {
        return BuildConfig.APPLICATION_ID + ".bridge";
    }

    public static Uri bridgeUri() {
        return Uri.parse("content://" + authority());
    }

    public static Uri photoUri() {
        return bridgeUri().buildUpon().appendPath("photo").build();
    }

    public static Uri photoImportUri() {
        return bridgeUri().buildUpon().appendPath("photo-import").build();
    }
}
