package io.github.lqb9.worktune;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class ProfileHistory {
    private static final int LIMIT = 7;

    private ProfileHistory() {
    }

    public static List<LocationProfile> locations(SharedPreferences preferences) {
        List<LocationProfile> result = new ArrayList<>();
        for (JSONObject value : read(preferences, FeaturePreferences.KEY_LOCATION_HISTORY)) {
            LocationProfile profile = LocationProfile.fromJson(value);
            if (profile != null) {
                result.add(profile);
            }
        }
        return result;
    }

    public static List<WifiProfile> wifi(SharedPreferences preferences) {
        List<WifiProfile> result = new ArrayList<>();
        for (JSONObject value : read(preferences, FeaturePreferences.KEY_WIFI_HISTORY)) {
            WifiProfile profile = WifiProfile.fromJson(value);
            if (profile != null) {
                result.add(profile);
            }
        }
        return result;
    }

    public static void addLocation(SharedPreferences preferences, LocationProfile profile) {
        add(preferences, FeaturePreferences.KEY_LOCATION_HISTORY, profile.toJson(), profile.summary());
    }

    public static void addWifi(SharedPreferences preferences, WifiProfile profile) {
        add(preferences, FeaturePreferences.KEY_WIFI_HISTORY, profile.toJson(), profile.summary());
    }

    private static List<JSONObject> read(SharedPreferences preferences, String key) {
        List<JSONObject> result = new ArrayList<>();
        if (preferences == null) {
            return result;
        }
        try {
            JSONArray array = new JSONArray(preferences.getString(key, "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject value = array.optJSONObject(i);
                if (value != null) {
                    result.add(value);
                }
            }
        } catch (Exception ignored) {
            // Corrupt history is ignored and replaced on the next save.
        }
        return result;
    }

    private static synchronized void add(
            SharedPreferences preferences,
            String key,
            JSONObject value,
            String identity) {
        if (preferences == null) {
            return;
        }
        try {
            List<JSONObject> values = read(preferences, key);
            values.removeIf(item -> identity.equals(summary(item)));
            values.add(value);
            while (values.size() > LIMIT) {
                values.remove(0);
            }
            JSONArray array = new JSONArray();
            for (JSONObject item : values) {
                array.put(item);
            }
            preferences.edit().putString(key, array.toString()).apply();
        } catch (RuntimeException ignored) {
            // Preference errors must not affect the target process.
        }
    }

    private static String summary(JSONObject item) {
        LocationProfile location = LocationProfile.fromJson(item);
        if (location != null && item.has("latitude")) {
            return location.summary();
        }
        WifiProfile wifi = WifiProfile.fromJson(item);
        return wifi == null ? "" : wifi.summary();
    }
}
