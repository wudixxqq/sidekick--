package io.github.lqb9.sidekicktool;

public final class FeaturePreferences {
    public static final String GROUP = "features";
    public static final String KEY_RESOLVER_ENABLED = "resolver.enabled";
    public static final String KEY_QUICK_MENU = "feature.quick_menu";
    public static final String KEY_LOCATION_SPOOF = "feature.location_spoof";
    public static final String KEY_WIFI_SPOOF = "feature.wifi_spoof";
    public static final String KEY_CHAT_WATERMARK = "feature.chat_watermark";
    public static final String KEY_REPLACE_PHOTO = "feature.replace_photo";
    public static final String KEY_HIDE_READ_RECEIPT = "feature.hide_read_receipt";
    public static final String KEY_ANTI_REVOKE = "feature.anti_revoke";
    public static final String KEY_TABLET_MODE = "feature.tablet_mode";
    public static final String KEY_VOICE_FORWARD = "feature.voice_forward";

    public static final String KEY_LATITUDE = "location.latitude";
    public static final String KEY_LONGITUDE = "location.longitude";
    public static final String KEY_PLACE_NAME = "location.place_name";
    public static final String KEY_PLACE_ADDRESS = "location.place_address";
    public static final String KEY_LOCATION_HISTORY = "location.history";

    public static final String KEY_WIFI_SSID = "wifi.ssid";
    public static final String KEY_WIFI_BSSID = "wifi.bssid";
    public static final String KEY_WIFI_MAC = "wifi.mac";
    public static final String KEY_WIFI_HISTORY = "wifi.history";

    // "ui.background_blur" is gone. It put a RenderEffect on the host activity's own
    // decor view, which is a modification of the target's view tree that outlives the
    // dialog and has no counterpart in an unmodified client.

    private FeaturePreferences() {
    }

    public static boolean isBooleanKey(String key) {
        return KEY_RESOLVER_ENABLED.equals(key)
                || KEY_QUICK_MENU.equals(key)
                || KEY_LOCATION_SPOOF.equals(key)
                || KEY_WIFI_SPOOF.equals(key)
                || KEY_CHAT_WATERMARK.equals(key)
                || KEY_REPLACE_PHOTO.equals(key)
                || KEY_HIDE_READ_RECEIPT.equals(key)
                || KEY_ANTI_REVOKE.equals(key)
                || KEY_TABLET_MODE.equals(key)
                || KEY_VOICE_FORWARD.equals(key);
    }

    public static boolean isStringKey(String key) {
        return KEY_LATITUDE.equals(key)
                || KEY_LONGITUDE.equals(key)
                || KEY_PLACE_NAME.equals(key)
                || KEY_PLACE_ADDRESS.equals(key)
                || KEY_WIFI_SSID.equals(key)
                || KEY_WIFI_BSSID.equals(key)
                || KEY_WIFI_MAC.equals(key);
    }
}
