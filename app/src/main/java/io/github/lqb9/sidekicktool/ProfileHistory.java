package io.github.lqb9.sidekicktool;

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

    /**
     * Returns a history value with {@code profile} appended and older duplicates removed.
     * This pure form lets the module commit the profile and its history atomically.
     */
    public static String withLocation(String encoded, LocationProfile profile) {
        return append(encoded, profile.toJson(), profile.summary());
    }

    /**
     * Returns a history value with {@code profile} appended and older duplicates removed.
     */
    public static String withWifi(String encoded, WifiProfile profile) {
        return append(encoded, profile.toJson(), profile.summary());
    }

    private static List<JSONObject> read(SharedPreferences preferences, String key) {
        if (preferences == null) {
            return new ArrayList<>();
        }
        try {
            return read(preferences.getString(key, "[]"));
        } catch (Exception ignored) {
            // Corrupt history is ignored and replaced on the next save.
            return new ArrayList<>();
        }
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
            String encoded = preferences.getString(key, "[]");
            preferences.edit().putString(key, append(encoded, value, identity)).apply();
        } catch (RuntimeException ignored) {
            // Preference errors must not affect the target process.
        }
    }

    private static List<JSONObject> read(String encoded) {
        List<JSONObject> result = new ArrayList<>();
        if (encoded == null) {
            return result;
        }
        try {
            JSONArray array = new JSONArray(encoded);
            for (int i = 0; i < array.length(); i++) {
                JSONObject value = array.optJSONObject(i);
                if (value != null) {
                    result.add(value);
                }
            }
        } catch (Exception ignored) {
            // Corrupt history is replaced on the next save.
        }
        return result;
    }

    private static synchronized String append(
            String encoded,
            JSONObject value,
            String identity) {
        List<JSONObject> values = read(encoded);
        values.removeIf(item -> identity.equals(summary(item)));
        values.add(value);
        while (values.size() > LIMIT) {
            values.remove(0);
        }
        JSONArray array = new JSONArray();
        for (JSONObject item : values) {
            array.put(item);
        }
        return array.toString();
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
