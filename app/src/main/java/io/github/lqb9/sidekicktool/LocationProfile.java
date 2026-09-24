package io.github.lqb9.sidekicktool;

import android.content.SharedPreferences;

import org.json.JSONObject;

public final class LocationProfile {
    private final double latitude;
    private final double longitude;
    private final String name;
    private final String address;

    public LocationProfile(double latitude, double longitude, String name, String address) {
        if (!Double.isFinite(latitude) || latitude < -90.0d || latitude > 90.0d) {
            throw new IllegalArgumentException("纬度必须在 -90 到 90 之间");
        }
        if (!Double.isFinite(longitude) || longitude < -180.0d || longitude > 180.0d) {
            throw new IllegalArgumentException("经度必须在 -180 到 180 之间");
        }
        this.latitude = latitude;
        this.longitude = longitude;
        this.name = clean(name, "自定义位置");
        this.address = clean(address, this.name);
    }

    public static LocationProfile parse(
            String latitude,
            String longitude,
            String name,
            String address) {
        try {
            return new LocationProfile(
                    Double.parseDouble(latitude.trim()),
                    Double.parseDouble(longitude.trim()),
                    name,
                    address);
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("经纬度必须是有效数字", error);
        }
    }

    public static LocationProfile read(SharedPreferences preferences) {
        if (preferences == null) {
            return null;
        }
        try {
            String latitude = preferences.getString(FeaturePreferences.KEY_LATITUDE, "");
            String longitude = preferences.getString(FeaturePreferences.KEY_LONGITUDE, "");
            if (latitude == null || longitude == null
                    || latitude.isBlank() || longitude.isBlank()) {
                return null;
            }
            return parse(
                    latitude,
                    longitude,
                    preferences.getString(FeaturePreferences.KEY_PLACE_NAME, "自定义位置"),
                    preferences.getString(FeaturePreferences.KEY_PLACE_ADDRESS, "自定义位置"));
        } catch (RuntimeException error) {
            return null;
        }
    }

    public void write(SharedPreferences.Editor editor) {
        editor.putString(FeaturePreferences.KEY_LATITUDE, Double.toString(latitude));
        editor.putString(FeaturePreferences.KEY_LONGITUDE, Double.toString(longitude));
        editor.putString(FeaturePreferences.KEY_PLACE_NAME, name);
        editor.putString(FeaturePreferences.KEY_PLACE_ADDRESS, address);
    }

    public JSONObject toJson() {
        JSONObject value = new JSONObject();
        try {
            value.put("latitude", latitude);
            value.put("longitude", longitude);
            value.put("name", name);
            value.put("address", address);
        } catch (Exception ignored) {
            // The fields above are all finite primitives/strings.
        }
        return value;
    }

    public static LocationProfile fromJson(JSONObject value) {
        if (value == null) {
            return null;
        }
        try {
            return new LocationProfile(
                    value.getDouble("latitude"),
                    value.getDouble("longitude"),
                    value.optString("name", "自定义位置"),
                    value.optString("address", "自定义位置"));
        } catch (Exception error) {
            return null;
        }
    }

    public double latitude() {
        return latitude;
    }

    public double longitude() {
        return longitude;
    }

    public String name() {
        return name;
    }

    public String address() {
        return address;
    }

    public String summary() {
        return name + "  " + latitude + ", " + longitude;
    }

    private static String clean(String value, String fallback) {
        if (value == null || value.trim().isEmpty()) {
            return fallback;
        }
        String cleaned = value.trim();
        return cleaned.length() <= 200 ? cleaned : cleaned.substring(0, 200);
    }
}
