package io.github.lqb9.sidekicktool;

import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    /**
     * Reads coordinates out of whatever the user pasted.
     *
     * <p>The module cannot render a map of its own without giving up its zero-permission
     * footing, so this is the offline half of the fallback: a point picked anywhere
     * else — a share link from a map app, a {@code geo:} URI, or two numbers copied by
     * hand — can be handed to it as text.</p>
     *
     * <p>Pairs are read as latitude then longitude, which is how every map app in this
     * ecosystem shows them, with one exception: when the first number cannot be a
     * latitude and the second can, the order is swapped rather than rejected, because
     * that is the only reading that could be valid (several providers put longitude
     * first). Numbers without a decimal point are only accepted when one of them is
     * outside the latitude range, so a stray {@code zoom=17} cannot be mistaken for a
     * coordinate.</p>
     */
    public static LocationProfile parseCoordinates(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("请先粘贴坐标");
        }
        String trimmed = text.trim();
        double[] pair = decimalPair(trimmed);
        if (pair == null) {
            pair = integerPair(trimmed);
        }
        if (pair == null) {
            throw new IllegalArgumentException("没找到成对的坐标，需要「纬度, 经度」");
        }
        double[] ordered = order(pair[0], pair[1]);
        return new LocationProfile(ordered[0], ordered[1], null, null);
    }

    private static final Pattern DECIMAL_PAIR = Pattern.compile(
            "(-?\\d{1,3}\\.\\d+)\\s*[,;，、\\s]\\s*(-?\\d{1,3}\\.\\d+)");
    private static final Pattern INTEGER_PAIR = Pattern.compile(
            "(-?\\d{1,3})\\s*[,;，、\\s]\\s*(-?\\d{1,3})\\b");

    private static double[] decimalPair(String text) {
        Matcher matcher = DECIMAL_PAIR.matcher(text);
        while (matcher.find()) {
            double first = Double.parseDouble(matcher.group(1));
            double second = Double.parseDouble(matcher.group(2));
            if (fits(first, second) || fits(second, first)) {
                return new double[] {first, second};
            }
        }
        return null;
    }

    /** Integers are only trusted when the order is unambiguous. */
    private static double[] integerPair(String text) {
        Matcher matcher = INTEGER_PAIR.matcher(text);
        while (matcher.find()) {
            double first = Double.parseDouble(matcher.group(1));
            double second = Double.parseDouble(matcher.group(2));
            boolean firstMustBeLongitude = !fits(first, second) && fits(second, first);
            boolean secondMustBeLongitude = !fits(second, first) && fits(first, second);
            if (firstMustBeLongitude || secondMustBeLongitude) {
                return new double[] {first, second};
            }
        }
        return null;
    }

    private static boolean fits(double latitude, double longitude) {
        return Math.abs(latitude) <= 90.0d && Math.abs(longitude) <= 180.0d;
    }

    private static double[] order(double first, double second) {
        if (fits(first, second)) {
            return new double[] {first, second};
        }
        if (fits(second, first)) {
            return new double[] {second, first};
        }
        throw new IllegalArgumentException(
                "坐标超出经纬度范围：" + first + ", " + second);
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
