package io.github.lqb9.worktune;

import android.net.Uri;

public final class LocalBridgeContract {
    public static final String METHOD_RECORD_DIAGNOSTIC = "recordDiagnostic";
    public static final String EXTRA_REPORT = "report";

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
}
