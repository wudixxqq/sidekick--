package io.github.lqb9.sidekicktool;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The picker's own state, and the one flag derived from it that the hooked process can see.
 *
 * <p>Two inputs decide whether the quick menu opens this picker or the target's own map: the
 * switch the user set, and whether a key pair is actually filled in. The switch alone is not
 * enough — someone can turn it on before creating a key — so the flag that leaves this process
 * is the effective answer, and it is republished whenever either input can have changed: on
 * every start of this app, on a toggle, and when the package is replaced by an upgrade, since
 * an upgrade is exactly the moment the flag can be stale in the other direction.</p>
 */
final class MapPickState {
    static final String PREFS = "map_picker";
    static final String KEY_STORE = "picker.key";
    static final String REFERER_STORE = "picker.referer";
    static final String ENABLED_STORE = "picker.enabled";

    private MapPickState() {
    }

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** What the user asked for; a filled-in key counts as "on" until the switch says otherwise. */
    static boolean requested(SharedPreferences preferences) {
        return preferences.getBoolean(ENABLED_STORE, configured(preferences));
    }

    static boolean configured(SharedPreferences preferences) {
        return !text(preferences, KEY_STORE).isBlank()
                && !text(preferences, REFERER_STORE).isBlank();
    }

    static boolean effective(SharedPreferences preferences) {
        return MapPickValue.pickerReady(
                requested(preferences),
                text(preferences, KEY_STORE),
                text(preferences, REFERER_STORE));
    }

    /** Republishes the effective flag. Failures are silent: the switch stays readable locally. */
    static void publish(Context context) {
        boolean enabled;
        try {
            enabled = effective(preferences(context));
        } catch (RuntimeException error) {
            return;
        }
        MapPickClient.publishEnabled(enabled, (accepted, detail) -> {
            // Nothing to report: the flag is republished on every start anyway, and the
            // switch itself never depends on this write.
        });
    }

    private static String text(SharedPreferences preferences, String key) {
        String value = preferences.getString(key, "");
        return value == null ? "" : value;
    }
}
