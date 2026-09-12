package io.github.lqb9.sidekicktool;

import android.content.Context;

public final class LocalDataStore {
    private static final String PREFERENCES = "sidekick-tool.local-state.v1";
    private static final String DIAGNOSTIC_JSON = "diagnostic.json";
    private static final String DIAGNOSTIC_TIME = "diagnostic.time";

    private LocalDataStore() {
    }

    public static void saveDiagnostic(Context context, String report) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putString(DIAGNOSTIC_JSON, report)
                .putLong(DIAGNOSTIC_TIME, System.currentTimeMillis())
                .apply();
    }

    public static String latestDiagnostic(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .getString(DIAGNOSTIC_JSON, null);
    }

    public static long latestDiagnosticTime(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .getLong(DIAGNOSTIC_TIME, 0L);
    }

}
