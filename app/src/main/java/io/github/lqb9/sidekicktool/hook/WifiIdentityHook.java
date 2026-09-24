package io.github.lqb9.sidekicktool.hook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.WifiProfile;
import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;

/**
 * Substitutes the Wi-Fi identity the target sees.
 *
 * <p>The substitution has to survive more than the name lookup. The connection object
 * and the scan list are two views of the same radio state, so replacing only one of
 * them leaves the device describing an access point that it is connected to and that
 * does not exist in any scan — something no unmodified framework can produce. Both
 * views are repaired here, and {@link WifiInfoFidelity} carries the rest of the
 * connection object over so that no field is left at a default value.</p>
 */
final class WifiIdentityHook {
    static final String NOTE_FIELDS = "wifi.fields";
    static final String NOTE_SCAN = "wifi.scan";
    static final String NOTE_DETAIL = "wifi.detail";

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
        hookers.put("getScanResults", scanResults(preferences));
        hookers.put("getSSID", value(preferences, Value.SSID));
        hookers.put("getBSSID", value(preferences, Value.BSSID));
        hookers.put("getMacAddress", value(preferences, Value.MAC));
        return HookTransaction.install(module, feature, classLoader, hookers);
    }

    /**
     * Reads the current Wi-Fi identity without the substitution applied, so the module
     * app can offer "use what this phone is actually connected to" as a starting point.
     */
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
            RuntimeTally.hit(FeatureCatalog.WIFI_IDENTITY);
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
                WifiInfo substituted = Api30WifiInfoFactory.create(
                        (WifiInfo) original, profile);
                RuntimeTally.sample(
                        FeatureCatalog.WIFI_IDENTITY,
                        profile.ssid() + " / " + profile.bssid());
                return substituted;
            } catch (RuntimeException | LinkageError error) {
                RuntimeTally.note(NOTE_DETAIL, "connectionInfo 构造失败：" + describe(error));
                // The getter hooks still provide the configured identity on their own.
                return original;
            }
        };
    }

    /**
     * Repairs the other half of the contradiction: after this, a scan performed while
     * the substitution is active contains the network the connection reports.
     */
    private static XposedInterface.Hooker scanResults(SharedPreferences preferences) {
        return chain -> {
            Object result = chain.proceed();
            if (Boolean.TRUE.equals(BYPASS.get())
                    || Build.VERSION.SDK_INT < 30
                    || !(result instanceof List)
                    || !PreferenceChecks.enabled(
                            preferences, FeaturePreferences.KEY_WIFI_SPOOF)) {
                return result;
            }
            WifiProfile profile = WifiProfile.read(preferences);
            if (profile == null) {
                return result;
            }
            try {
                return merge(cast(result), chain.getThisObject(), profile);
            } catch (RuntimeException | LinkageError error) {
                RuntimeTally.note(NOTE_SCAN, "未注入：" + describe(error));
                return result;
            }
        };
    }

    @SuppressWarnings("unchecked")
    private static List<ScanResult> cast(Object result) {
        return (List<ScanResult>) result;
    }

    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    private static List<ScanResult> merge(
            List<ScanResult> results,
            Object receiver,
            WifiProfile profile) {
        for (ScanResult existing : results) {
            if (existing != null && profile.bssid().equalsIgnoreCase(existing.BSSID)) {
                RuntimeTally.note(NOTE_SCAN, "已存在同 BSSID 条目");
                return results;
            }
        }
        WifiInfo connected = receiver instanceof WifiManager
                ? ((WifiManager) receiver).getConnectionInfo()
                : null;
        ScanResult synthesized = WifiInfoFidelity.synthesizeScanResult(
                results, connected, profile, WifiInfoFidelity.ssidOf(connected));
        if (synthesized == null) {
            // Reported rather than faked: an entry that only half matches the
            // connection would be a stronger tell than the absent one it replaces.
            RuntimeTally.note(NOTE_SCAN, "未注入：无法构造一致条目");
            return results;
        }
        List<ScanResult> merged = new ArrayList<>(results.size() + 1);
        merged.addAll(results);
        merged.add(synthesized);
        RuntimeTally.note(NOTE_SCAN, "已补充 " + profile.ssid() + " / " + profile.bssid());
        return merged;
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
    }

    private static final class Api30WifiInfoFactory {
        private Api30WifiInfoFactory() {
        }

        @SuppressLint("NewApi")
        static WifiInfo create(WifiInfo original, WifiProfile profile) {
            // Only the four setters that have existed since the builder was introduced
            // are used here. The newer ones (security type, subscription id) are left to
            // WifiInfoFidelity, which restores them from the original object without
            // depending on a Builder method that may not exist on this platform.
            WifiInfo substituted = new WifiInfo.Builder()
                    .setSsid(profile.ssid().getBytes(StandardCharsets.UTF_8))
                    .setBssid(profile.bssid())
                    .setNetworkId(original.getNetworkId())
                    .setRssi(original.getRssi())
                    .build();
            WifiInfoFidelity.copyRemainingState(original, substituted, profile.mac());
            return substituted;
        }
    }

    private enum Value {
        SSID,
        BSSID,
        MAC
    }
}
