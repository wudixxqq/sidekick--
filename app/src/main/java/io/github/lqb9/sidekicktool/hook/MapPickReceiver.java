package io.github.lqb9.sidekicktool.hook;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.LocationProfile;
import io.github.lqb9.sidekicktool.MapPickValue;

/**
 * Applies a location picked in the module app's map picker.
 *
 * <p>The picker cannot write this process's storage, so it leaves one request string in the
 * framework's remote preferences and this receiver turns it into a location profile through
 * exactly the path the in-host form uses: the profile is persisted beside the other settings,
 * recorded in the location history, and the open quick menu is refreshed so the summary is
 * not stale.</p>
 *
 * <p>Requests carry a stamp and the stamp of the last applied one is kept in this process's
 * own store, because the request itself stays in the remote preferences forever. Without it a
 * restart would re-apply the same pick and add a duplicate history entry every time. A failed
 * apply deliberately leaves the stamp unset so the next process start retries.</p>
 */
final class MapPickReceiver {
    private static final String SCOPE = "MapPick";

    private MapPickReceiver() {
    }

    static void install(Context context, SharedPreferences preferences) {
        if (!(preferences instanceof LivePreferences)) {
            return;
        }
        LivePreferences live = (LivePreferences) preferences;
        live.registerOnSharedPreferenceChangeListener((changed, key) -> {
            if (FeaturePreferences.KEY_MAP_PICK.equals(key)) {
                apply(context, changed);
            }
        });
        // A pick that lands while this process is dead is still waiting in the remote
        // preferences when it starts again, so look once at startup too.
        apply(context, live);
    }

    private static void apply(Context context, SharedPreferences preferences) {
        MapPickValue.Request request = MapPickValue.parseRequest(read(preferences));
        if (request == null) {
            return;
        }
        SharedPreferences storage = HookProcessStorage.featurePreferences(context);
        long appliedStamp = storage.getLong(FeaturePreferences.KEY_MAP_PICK_APPLIED, 0L);
        if (request.stamp() <= appliedStamp) {
            return;
        }
        LocationProfile profile = request.profile();
        Bundle values = new Bundle();
        values.putString(FeaturePreferences.KEY_LATITUDE, Double.toString(profile.latitude()));
        values.putString(FeaturePreferences.KEY_LONGITUDE, Double.toString(profile.longitude()));
        values.putString(FeaturePreferences.KEY_PLACE_NAME, profile.name());
        values.putString(FeaturePreferences.KEY_PLACE_ADDRESS, profile.address());
        RemoteSettingsBridge.UpdateResult result =
                RemoteSettingsBridge.update(context, preferences, values, true, false);
        if (!result.accepted()) {
            DiagnosticLog.record(
                    SCOPE, "地图选点的位置没能保存，下次启动企业微信会再试一次：" + result.message("位置"));
            return;
        }
        storage.edit()
                .putLong(FeaturePreferences.KEY_MAP_PICK_APPLIED, request.stamp())
                .apply();
        DiagnosticLog.record(SCOPE, "已应用地图选点：" + profile.summary());
        QuickSettingsDialog.refreshLocationFromStorage();
    }

    private static String read(SharedPreferences preferences) {
        try {
            return preferences.getString(FeaturePreferences.KEY_MAP_PICK, "");
        } catch (RuntimeException error) {
            return "";
        }
    }
}
