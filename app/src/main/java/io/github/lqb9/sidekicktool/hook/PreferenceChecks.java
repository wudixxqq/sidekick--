package io.github.lqb9.sidekicktool.hook;

import android.content.SharedPreferences;

final class PreferenceChecks {
    private PreferenceChecks() {
    }

    static boolean enabled(SharedPreferences preferences, String key) {
        if (preferences == null) {
            return false;
        }
        try {
            return preferences.getBoolean(key, false);
        } catch (RuntimeException ignored) {
            return false;
        }
    }
}
