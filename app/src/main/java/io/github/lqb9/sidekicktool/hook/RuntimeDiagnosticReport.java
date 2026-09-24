package io.github.lqb9.sidekicktool.hook;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;

import io.github.lqb9.sidekicktool.BuildConfig;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.LocationProfile;
import io.github.lqb9.sidekicktool.WifiProfile;
import io.github.lqb9.sidekicktool.resolver.ApkIdentity;
import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;
import io.github.lqb9.sidekicktool.resolver.ResolutionOutcome;
import io.github.lqb9.sidekicktool.resolver.ResolvedMethod;

final class RuntimeDiagnosticReport {
    private RuntimeDiagnosticReport() {
    }

    static String create(
            Context context,
            ApkIdentity identity,
            long durationMs,
            Map<String, ResolutionOutcome> outcomes,
            List<HookInstallResult> hooks,
            String fatalError,
            SharedPreferences preferences) throws Exception {
        JSONObject root = new JSONObject();
        // 6: adds the runtime hit counts, the substitution samples, the Wi-Fi field /
        // scan-consistency notes and the in-memory log tail. Everything that the panel
        // shows now comes from one document, so the panel and the copied report can
        // never disagree.
        root.put("schema", 6);
        root.put("generatedAtEpochMs", System.currentTimeMillis());
        root.put("moduleVersion", BuildConfig.VERSION_NAME);
        root.put("moduleVersionCode", BuildConfig.VERSION_CODE);
        root.put("targetPackage", identity.packageName());
        root.put("targetVersionName", identity.versionName());
        root.put("targetVersionCode", identity.versionCode());
        root.put("apkContentFingerprintSha256", identity.fingerprint());
        root.put("apkSourceCount", identity.sourcePaths().size());
        root.put("durationMs", durationMs);
        root.put("networkUpload", false);
        root.put("configurationAtStartup", configuration(context, preferences));
        root.put("photoReplacementRuntime", PhotoReplacementTelemetry.snapshot(
                context, preferences));
        if (fatalError != null) {
            root.put("fatalError", fatalError);
        }

        JSONArray resolutions = new JSONArray();
        for (ResolutionOutcome outcome : outcomes.values()) {
            JSONObject item = new JSONObject();
            item.put("feature", outcome.featureId());
            item.put("status", outcome.status().name());
            item.put("candidateCount", outcome.candidateCount());
            item.put("detail", outcome.detail());
            JSONObject methods = new JSONObject();
            if (outcome.isResolved()) {
                for (Map.Entry<String, ResolvedMethod> entry
                        : outcome.feature().methods().entrySet()) {
                    JSONObject method = new JSONObject();
                    method.put("descriptor", entry.getValue().descriptor());
                    method.put("class", entry.getValue().className());
                    method.put("name", entry.getValue().methodName());
                    method.put("returns", entry.getValue().returnTypeName());
                    method.put("parameters", new JSONArray(
                            entry.getValue().parameterTypeNames()));
                    method.put("static", entry.getValue().isStatic());
                    methods.put(entry.getKey(), method);
                }
            }
            item.put("methods", methods);
            resolutions.put(item);
        }
        root.put("resolutions", resolutions);

        int expectedTotal = 0;
        int actualTotal = 0;
        boolean everyInstallVerified = hooks.size() == FeatureCatalog.featureIds().size();
        JSONArray installations = new JSONArray();
        for (HookInstallResult hook : hooks) {
            JSONObject item = new JSONObject();
            item.put("feature", hook.featureId());
            item.put("success", hook.successful());
            item.put("expectedHookCount", hook.expectedHookCount());
            item.put("actualHookCount", hook.actualHookCount());
            item.put("installedDescriptors", new JSONArray(
                    hook.installedDescriptors()));
            if (hook.error() != null) {
                item.put("error", hook.error());
            }
            expectedTotal += hook.expectedHookCount();
            actualTotal += hook.actualHookCount();
            everyInstallVerified &= hook.successful();
            installations.put(item);
        }
        boolean everyFeatureResolved = outcomes.size() == FeatureCatalog.featureIds().size();
        for (String featureId : FeatureCatalog.featureIds()) {
            ResolutionOutcome outcome = outcomes.get(featureId);
            everyFeatureResolved &= outcome != null && outcome.isResolved();
        }
        root.put("hookInstallations", installations);
        root.put("expectedHookCount", expectedTotal);
        root.put("actualHookCount", actualTotal);
        root.put("allFeaturesResolved", everyFeatureResolved);
        root.put("allHookTransactionsVerified", everyInstallVerified);
        root.put(
                "allRequestedHooksInstalled",
                fatalError == null
                        && everyFeatureResolved
                        && everyInstallVerified
                        && expectedTotal == actualTotal);
        runtimeState(root);
        return root.toString(2);
    }

    /**
     * Adds the state that is only meaningful at the moment the report is shown, which
     * is now the only moment it leaves the process: the report stays in memory and is
     * rendered on demand inside the host's quick menu.
     */
    static String withLiveState(
            String report,
            Context context,
            SharedPreferences preferences) {
        if (report == null || report.isBlank()) {
            return report;
        }
        try {
            JSONObject root = new JSONObject(report);
            root.put("renderedAtEpochMs", System.currentTimeMillis());
            root.put("configurationAtRender", configuration(context, preferences));
            root.put("photoReplacementRuntime", PhotoReplacementTelemetry.snapshot(
                    context, preferences));
            runtimeState(root);
            return root.toString(2);
        } catch (Exception | LinkageError ignored) {
            return report;
        }
    }

    /**
     * The part of the report that keeps moving after the resolver pass has ended: how
     * often each hook actually substituted a value, the last value it substituted, the
     * Wi-Fi consistency findings, and the tail of the in-memory log.
     */
    private static void runtimeState(JSONObject root) throws Exception {
        JSONObject hits = new JSONObject();
        for (Map.Entry<String, Long> entry : RuntimeTally.allHits().entrySet()) {
            hits.put(entry.getKey(), entry.getValue());
        }
        root.put("runtimeHits", hits);

        JSONObject samples = new JSONObject();
        for (Map.Entry<String, String> entry : RuntimeTally.allSamples().entrySet()) {
            samples.put(entry.getKey(), entry.getValue());
        }
        root.put("runtimeSamples", samples);

        JSONObject notes = new JSONObject();
        for (Map.Entry<String, String> entry : RuntimeTally.allNotes().entrySet()) {
            notes.put(entry.getKey(), entry.getValue());
        }
        root.put("runtimeNotes", notes);

        JSONArray log = new JSONArray();
        for (String line : DiagnosticLog.lines()) {
            log.put(line);
        }
        root.put("recentLog", log);
    }

    private static JSONObject configuration(
            Context context,
            SharedPreferences preferences) {
        JSONObject value = new JSONObject();
        try {
            value.put("remotePreferencesAvailable", preferences != null);
            value.put(
                    "liveUpdateListenerRegistered",
                    preferences instanceof LivePreferences
                            && ((LivePreferences) preferences).remoteListenerRegistered());
            value.put(
                    "targetLocalPreferencesAttached",
                    preferences instanceof LivePreferences
                            && ((LivePreferences) preferences).persistentAttached());
            value.put("resolverEnabled", enabled(
                    preferences, FeaturePreferences.KEY_RESOLVER_ENABLED, true));
            value.put("quickMenuEnabled", enabled(
                    preferences, FeaturePreferences.KEY_QUICK_MENU, true));
            value.put("locationEnabled", enabled(
                    preferences, FeaturePreferences.KEY_LOCATION_SPOOF, false));
            LocationProfile location = LocationProfile.read(preferences);
            value.put("locationProfileComplete", location != null);
            if (location != null) {
                value.put("configuredLatitude", Double.toString(location.latitude()));
                value.put("configuredLongitude", Double.toString(location.longitude()));
                value.put("configuredPlaceName", location.name());
            }
            value.put("wifiEnabled", enabled(
                    preferences, FeaturePreferences.KEY_WIFI_SPOOF, false));
            WifiProfile wifi = WifiProfile.read(preferences);
            value.put("wifiProfileComplete", wifi != null);
            if (wifi != null) {
                value.put("configuredSsid", wifi.ssid());
                value.put("configuredBssid", wifi.bssid());
                value.put("configuredMac", wifi.mac());
            }
            value.put("watermarkEnabled", enabled(
                    preferences, FeaturePreferences.KEY_CHAT_WATERMARK, false));
            value.put("photoEnabled", enabled(
                    preferences, FeaturePreferences.KEY_REPLACE_PHOTO, false));
            value.put("photoSelected", HookProcessStorage.hasPhoto(context));
            value.put(
                    "photoBytes",
                    HookProcessStorage.hasPhoto(context)
                            ? HookProcessStorage.photoFile(context).length()
                            : 0L);
            value.put("readReceiptEnabled", enabled(
                    preferences, FeaturePreferences.KEY_HIDE_READ_RECEIPT, false));
            value.put("antiRevokeEnabled", enabled(
                    preferences, FeaturePreferences.KEY_ANTI_REVOKE, false));
            value.put("tabletModeEnabled", enabled(
                    preferences, FeaturePreferences.KEY_TABLET_MODE, false));
            value.put("voiceForwardEnabled", enabled(
                    preferences, FeaturePreferences.KEY_VOICE_FORWARD, false));
        } catch (Exception ignored) {
            // Diagnostics must never interfere with the target process.
        }
        return value;
    }

    private static boolean enabled(
            SharedPreferences preferences,
            String key,
            boolean defaultValue) {
        if (preferences == null) {
            return defaultValue;
        }
        try {
            return preferences.getBoolean(key, defaultValue);
        } catch (RuntimeException ignored) {
            return defaultValue;
        }
    }

    // Held in memory only. The report used to be written into the host's own private
    // directory and then handed to the module app through a cross-app activity start;
    // both left a discoverable trace on the device. The quick menu renders it instead.
    private static volatile String latest;

    static void hold(String report) {
        latest = report;
    }

    static String latest() {
        return latest;
    }
}
