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
            if (Boolean.TRUE.equals(values.get(RECORD_LOCATION))) {
                LocationProfile profile = locationProfile(remote, values);
                if (profile != null) {
                    editor.putString(
                            FeaturePreferences.KEY_LOCATION_HISTORY,
                            ProfileHistory.withLocation(
                                    remote.getString(
                                            FeaturePreferences.KEY_LOCATION_HISTORY,
                                            "[]"),
                                    profile));
                }
            }
            if (Boolean.TRUE.equals(values.get(RECORD_WIFI))) {
                WifiProfile profile = wifiProfile(remote, values);
                if (profile != null) {
                    editor.putString(
                            FeaturePreferences.KEY_WIFI_HISTORY,
                            ProfileHistory.withWifi(
                                    remote.getString(FeaturePreferences.KEY_WIFI_HISTORY, "[]"),
                                    profile));
                }
            }
            if (!editor.commit()) {
                return false;
            }
            if (!pending.edit().clear().commit()) {
                return false;
            }
            return true;
        } catch (RuntimeException error) {
            return false;
        }
    }

    private static LocationProfile locationProfile(
            SharedPreferences remote,
            Map<String, ?> pending) {
        try {
            String latitude = stringValue(
                    remote, pending, FeaturePreferences.KEY_LATITUDE);
            String longitude = stringValue(
                    remote, pending, FeaturePreferences.KEY_LONGITUDE);
            if (latitude.isBlank() || longitude.isBlank()) {
                return null;
            }
            return LocationProfile.parse(
                    latitude,
                    longitude,
                    stringValue(remote, pending, FeaturePreferences.KEY_PLACE_NAME),
                    stringValue(remote, pending, FeaturePreferences.KEY_PLACE_ADDRESS));
        } catch (RuntimeException error) {
            return null;
        }
    }

    private static WifiProfile wifiProfile(
            SharedPreferences remote,
            Map<String, ?> pending) {
        try {
            String ssid = stringValue(remote, pending, FeaturePreferences.KEY_WIFI_SSID);
            String bssid = stringValue(remote, pending, FeaturePreferences.KEY_WIFI_BSSID);
            String mac = stringValue(remote, pending, FeaturePreferences.KEY_WIFI_MAC);
            if (ssid.isBlank() || bssid.isBlank() || mac.isBlank()) {
                return null;
            }
            return new WifiProfile(ssid, bssid, mac);
        } catch (RuntimeException error) {
            return null;
        }
    }

    private static String stringValue(
            SharedPreferences remote,
            Map<String, ?> pending,
            String key) {
        Object value = pending.get(key);
        if (value instanceof String) {
            return (String) value;
        }
        String stored = remote.getString(key, "");
        return stored == null ? "" : stored;
    }
}
