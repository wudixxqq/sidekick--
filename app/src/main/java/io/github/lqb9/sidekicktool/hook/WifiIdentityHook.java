package io.github.lqb9.sidekicktool.hook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.WifiProfile;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;

final class WifiIdentityHook {
    private static final ThreadLocal<Boolean> BYPASS =
            ThreadLocal.withInitial(() -> Boolean.FALSE);

    private WifiIdentityHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            SharedPreferences preferences) {
        LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
        hookers.put("getConnectionInfo", connectionInfo(preferences));
        hookers.put("getSSID", value(preferences, Value.SSID));
        hookers.put("getBSSID", value(preferences, Value.BSSID));
        hookers.put("getMacAddress", value(preferences, Value.MAC));
        return HookTransaction.install(module, feature, classLoader, hookers);
    }

    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    static WifiProfile captureActual(Context context) {
        BYPASS.set(Boolean.TRUE);
        try {
            WifiManager manager = (WifiManager) context.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (manager == null || !manager.isWifiEnabled()) {
                throw new IllegalStateException("请先连接 Wi‑Fi");
            }
            WifiInfo info = manager.getConnectionInfo();
            if (info == null) {
                throw new IllegalStateException("无法读取当前 Wi‑Fi");
            }
            return new WifiProfile(info.getSSID(), info.getBSSID(), info.getMacAddress());
        } finally {
            BYPASS.remove();
        }
    }

    private static XposedInterface.Hooker value(
            SharedPreferences preferences,
            Value value) {
        return chain -> {
            if (Boolean.TRUE.equals(BYPASS.get())
                    || !PreferenceChecks.enabled(
                            preferences, FeaturePreferences.KEY_WIFI_SPOOF)) {
                return chain.proceed();
            }
            WifiProfile profile = WifiProfile.read(preferences);
            if (profile == null) {
                return chain.proceed();
            }
            if (value == Value.SSID) {
                return profile.quotedSsid();
            }
            if (value == Value.BSSID) {
                return profile.bssid();
            }
            return profile.mac();
        };
    }

    private static XposedInterface.Hooker connectionInfo(SharedPreferences preferences) {
        return chain -> {
            Object original = chain.proceed();
            if (Boolean.TRUE.equals(BYPASS.get())
                    || Build.VERSION.SDK_INT < 30
                    || !(original instanceof WifiInfo)
                    || !PreferenceChecks.enabled(
                            preferences, FeaturePreferences.KEY_WIFI_SPOOF)) {
                return original;
            }
            WifiProfile profile = WifiProfile.read(preferences);
            if (profile == null) {
                return original;
            }
            try {
                return Api30WifiInfoFactory.create((WifiInfo) original, profile);
            } catch (RuntimeException | LinkageError ignored) {
                // Getter hooks still provide the configured identity on older/custom frameworks.
                return original;
            }
        };
    }

    private static final class Api30WifiInfoFactory {
        private Api30WifiInfoFactory() {
        }

        @SuppressLint("NewApi")
        static WifiInfo create(WifiInfo original, WifiProfile profile) {
            return new WifiInfo.Builder()
                    .setSsid(profile.ssid().getBytes(StandardCharsets.UTF_8))
                    .setBssid(profile.bssid())
                    .setNetworkId(original.getNetworkId())
                    .setRssi(original.getRssi())
                    .build();
        }
    }

    private enum Value {
        SSID,
        BSSID,
        MAC
    }
}
