package io.github.lqb9.sidekicktool.hook;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.LocationProfile;
import io.github.lqb9.sidekicktool.ProfileHistory;
import io.github.lqb9.sidekicktool.WifiProfile;

final class RemoteSettingsBridge {
    private RemoteSettingsBridge() {
    }

    static UpdateResult update(
            Context context,
            SharedPreferences preferences,
            Bundle values,
            boolean recordLocation,
            boolean recordWifi) {
        Bundle acceptedValues = withSessionHistory(
                preferences, values, recordLocation, recordWifi);
        try {
            if (!HookProcessStorage.persistPreferences(context, acceptedValues)) {
                return sessionFallback(preferences, acceptedValues, "本机配置写入失败");
            }
            if (preferences instanceof LivePreferences) {
                ((LivePreferences) preferences).applyAcceptedUpdate(acceptedValues);
            }
            return UpdateResult.applied();
        } catch (RuntimeException error) {
            return sessionFallback(preferences, acceptedValues, describe(error));
        }
    }

    private static Bundle withSessionHistory(
            SharedPreferences preferences,
            Bundle values,
            boolean recordLocation,
            boolean recordWifi) {
        Bundle result = new Bundle(values);
        if (recordLocation) {
            LocationProfile profile = locationProfile(preferences, values);
            if (profile != null) {
                result.putString(
                        FeaturePreferences.KEY_LOCATION_HISTORY,
                        ProfileHistory.withLocation(
                                stringValue(
                                        preferences,
                                        values,
                                        FeaturePreferences.KEY_LOCATION_HISTORY,
                                        "[]"),
                                profile));
            }
        }
        if (recordWifi) {
            WifiProfile profile = wifiProfile(preferences, values);
            if (profile != null) {
                result.putString(
                        FeaturePreferences.KEY_WIFI_HISTORY,
                        ProfileHistory.withWifi(
                                stringValue(
                                        preferences,
                                        values,
                                        FeaturePreferences.KEY_WIFI_HISTORY,
                                        "[]"),
                                profile));
            }
        }
        return result;
    }

    private static LocationProfile locationProfile(
            SharedPreferences preferences,
            Bundle values) {
        try {
            String latitude = stringValue(
                    preferences, values, FeaturePreferences.KEY_LATITUDE, "");
            String longitude = stringValue(
                    preferences, values, FeaturePreferences.KEY_LONGITUDE, "");
            if (latitude.isBlank() || longitude.isBlank()) {
                return null;
            }
            return LocationProfile.parse(
                    latitude,
                    longitude,
                    stringValue(
                            preferences,
                            values,
                            FeaturePreferences.KEY_PLACE_NAME,
                            "自定义位置"),
                    stringValue(
                            preferences,
                            values,
                            FeaturePreferences.KEY_PLACE_ADDRESS,
                            "自定义位置"));
        } catch (RuntimeException error) {
            return null;
        }
    }

    private static WifiProfile wifiProfile(
            SharedPreferences preferences,
            Bundle values) {
        try {
            String ssid = stringValue(
                    preferences, values, FeaturePreferences.KEY_WIFI_SSID, "");
            String bssid = stringValue(
                    preferences, values, FeaturePreferences.KEY_WIFI_BSSID, "");
            String mac = stringValue(
                    preferences, values, FeaturePreferences.KEY_WIFI_MAC, "");
            if (ssid.isBlank() || bssid.isBlank() || mac.isBlank()) {
                return null;
            }
            return new WifiProfile(ssid, bssid, mac);
        } catch (RuntimeException error) {
            return null;
        }
    }

    private static String stringValue(
            SharedPreferences preferences,
            Bundle values,
            String key,
            String fallback) {
        Object supplied = values.get(key);
        if (supplied instanceof String) {
            return (String) supplied;
        }
        if (preferences == null) {
            return fallback;
        }
        try {
            String stored = preferences.getString(key, fallback);
            return stored == null ? fallback : stored;
        } catch (RuntimeException error) {
            return fallback;
        }
    }

    private static UpdateResult sessionFallback(
            SharedPreferences preferences,
            Bundle values,
            String detail) {
        if (preferences instanceof LivePreferences) {
            ((LivePreferences) preferences).applyAcceptedUpdate(values);
            return UpdateResult.sessionOnly(detail);
        }
        return UpdateResult.failed(detail);
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
    }

    static final class UpdateResult {
        private final State state;
        private final String detail;

        private UpdateResult(State state, String detail) {
            this.state = state;
            this.detail = detail;
        }

        static UpdateResult applied() {
            return new UpdateResult(State.APPLIED, null);
        }

        static UpdateResult failed(String detail) {
            return new UpdateResult(State.FAILED, detail);
        }

        static UpdateResult sessionOnly(String detail) {
            return new UpdateResult(State.SESSION_ONLY, detail);
        }

        boolean accepted() {
            return state != State.FAILED;
        }

        boolean persisted() {
            return state == State.APPLIED;
        }

        String message(String label) {
            if (state == State.APPLIED) {
                return label + "已保存并在当前进程生效";
            }
            if (state == State.SESSION_ONLY) {
                return label + "已在当前进程生效，但持久化失败：" + detail;
            }
            return label + "保存失败：" + detail;
        }

        private enum State {
            APPLIED,
            SESSION_ONLY,
            FAILED
        }
    }
}
