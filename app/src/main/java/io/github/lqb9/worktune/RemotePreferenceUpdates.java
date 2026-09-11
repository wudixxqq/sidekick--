package io.github.lqb9.worktune;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import java.util.Map;

import io.github.libxposed.service.XposedService;

final class RemotePreferenceUpdates {
    private static final String PENDING = "worktune.pending.preference.updates";
    private static final String RECORD_LOCATION = "_record_location";
    private static final String RECORD_WIFI = "_record_wifi";

    private RemotePreferenceUpdates() {
    }

    static synchronized boolean submit(
            Context context,
            Bundle values,
            boolean recordLocation,
            boolean recordWifi) {
        SharedPreferences pending = context.getSharedPreferences(PENDING, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = pending.edit();
        for (String key : values.keySet()) {
            Object value = values.get(key);
            if (value instanceof Boolean && FeaturePreferences.isBooleanKey(key)) {
                editor.putBoolean(key, (Boolean) value);
            } else if (value instanceof String && FeaturePreferences.isStringKey(key)) {
                editor.putString(key, (String) value);
            } else {
                throw new IllegalArgumentException("Unsupported preference value: " + key);
            }
        }
        if (recordLocation) {
            editor.putBoolean(RECORD_LOCATION, true);
        }
        if (recordWifi) {
            editor.putBoolean(RECORD_WIFI, true);
        }
        if (!editor.commit()) {
            return false;
        }
        return flush(context, WorkTuneApp.currentService());
    }

    static synchronized boolean flush(Context context, XposedService service) {
        if (service == null) {
            return false;
        }
        SharedPreferences pending = context.getSharedPreferences(PENDING, Context.MODE_PRIVATE);
        Map<String, ?> values = pending.getAll();
        if (values.isEmpty()) {
            return true;
        }
        try {
            SharedPreferences remote = service.getRemotePreferences(FeaturePreferences.GROUP);
            SharedPreferences.Editor editor = remote.edit();
            for (Map.Entry<String, ?> entry : values.entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();
                if (FeaturePreferences.isBooleanKey(key) && value instanceof Boolean) {
                    editor.putBoolean(key, (Boolean) value);
                } else if (FeaturePreferences.isStringKey(key) && value instanceof String) {
                    editor.putString(key, (String) value);
                }
            }
            if (!editor.commit()) {
                return false;
            }
            if (Boolean.TRUE.equals(values.get(RECORD_LOCATION))) {
                LocationProfile profile = LocationProfile.read(remote);
                if (profile != null) {
                    ProfileHistory.addLocation(remote, profile);
                }
            }
            if (Boolean.TRUE.equals(values.get(RECORD_WIFI))) {
                WifiProfile profile = WifiProfile.read(remote);
                if (profile != null) {
                    ProfileHistory.addWifi(remote, profile);
                }
            }
            pending.edit().clear().commit();
            return true;
        } catch (RuntimeException error) {
            return false;
        }
    }
}
