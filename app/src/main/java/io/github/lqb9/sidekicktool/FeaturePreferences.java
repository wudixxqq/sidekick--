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

    // The map picker runs in the module app, which can only reach the hooked process through
    // the framework's remote preferences. It leaves one request string there; the hooked
    // process applies it and remembers the request stamp under the second key so a restart
    // does not apply the same pick twice.
    //
    // Both keys stay out of isStringKey/isBooleanKey on purpose. The request must never be
    // persisted beside the location profile: per-key reads prefer the hooked process's own
    // store over the remote one, so a persisted copy would shadow the next pick. A
    // remote-only key cannot be shadowed.
    public static final String KEY_MAP_PICK = "map.pick.request";
    public static final String KEY_MAP_PICK_APPLIED = "map.pick.applied";

    // Whether the hooked process should open the module app's picker at all, instead of the
    // target's own location picker. The module app publishes the *effective* answer — the
    // switch is on and a key pair is actually filled in — because the quick menu cannot read
    // the module app's private storage and should not have to guess. Remote-only for the same
    // reason as the request key above.
    public static final String KEY_MAP_PICK_ENABLED = "map.pick.enabled";

    // The key survives from 1.0.1, but not the implementation: the blur is now asked
    // for on the module's own dialog window (FLAG_BLUR_BEHIND plus a blur-behind
    // radius) and left to the system compositor. The previous version put a
    // RenderEffect on the host activity's decor view, which modified the target's own
    // view tree and could outlive the dialog.
    public static final String KEY_BACKGROUND_BLUR = "ui.background_blur";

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
                || KEY_VOICE_FORWARD.equals(key)
                || KEY_BACKGROUND_BLUR.equals(key);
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
