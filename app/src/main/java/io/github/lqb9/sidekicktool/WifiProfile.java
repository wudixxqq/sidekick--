package io.github.lqb9.sidekicktool;

import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Pattern;

public final class WifiProfile {
    private static final Pattern MAC = Pattern.compile(
            "^(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$");

    private final String ssid;
    private final String bssid;
    private final String mac;

    public WifiProfile(String ssid, String bssid, String mac) {
        this.ssid = cleanSsid(ssid);
        this.bssid = cleanMac(bssid, "BSSID");
        this.mac = cleanMac(mac, "MAC");
    }

    public static WifiProfile read(SharedPreferences preferences) {
        if (preferences == null) {
            return null;
        }
        try {
            String ssid = preferences.getString(FeaturePreferences.KEY_WIFI_SSID, "");
            String bssid = preferences.getString(FeaturePreferences.KEY_WIFI_BSSID, "");
            String mac = preferences.getString(FeaturePreferences.KEY_WIFI_MAC, "");
            if (ssid == null || bssid == null || mac == null
                    || ssid.isBlank() || bssid.isBlank() || mac.isBlank()) {
                return null;
            }
            return new WifiProfile(ssid, bssid, mac);
        } catch (RuntimeException error) {
            return null;
        }
    }

    public void write(SharedPreferences.Editor editor) {
        editor.putString(FeaturePreferences.KEY_WIFI_SSID, ssid);
        editor.putString(FeaturePreferences.KEY_WIFI_BSSID, bssid);
        editor.putString(FeaturePreferences.KEY_WIFI_MAC, mac);
    }

    public JSONObject toJson() {
        JSONObject value = new JSONObject();
        try {
            value.put("ssid", ssid);
            value.put("bssid", bssid);
            value.put("mac", mac);
        } catch (Exception ignored) {
            // All values are validated strings.
        }
        return value;
    }

    public static WifiProfile fromJson(JSONObject value) {
        if (value == null) {
            return null;
        }
        try {
            return new WifiProfile(
                    value.getString("ssid"),
                    value.getString("bssid"),
                    value.getString("mac"));
        } catch (Exception error) {
            return null;
        }
    }

    public String ssid() {
        return ssid;
    }

    public String quotedSsid() {
        return '"' + ssid + '"';
    }

    public String bssid() {
        return bssid;
    }

    public String mac() {
        return mac;
    }

    public String summary() {
        return ssid + "  " + bssid;
    }

    private static String cleanSsid(String value) {
        if (value == null) {
            throw new IllegalArgumentException("SSID 不能为空");
        }
        String cleaned = value.trim();
        if (cleaned.length() >= 2 && cleaned.startsWith("\"") && cleaned.endsWith("\"")) {
            cleaned = cleaned.substring(1, cleaned.length() - 1);
        }
        if (cleaned.isBlank() || cleaned.length() > 32) {
            throw new IllegalArgumentException("SSID 必须为 1 到 32 个字符");
        }
        return cleaned;
    }

    private static String cleanMac(String value, String label) {
        String cleaned = value == null ? "" : value.trim();
        if (!MAC.matcher(cleaned).matches()) {
            throw new IllegalArgumentException(label + " 必须是 6 组十六进制地址");
        }
        return cleaned.toUpperCase(Locale.ROOT);
    }
}
