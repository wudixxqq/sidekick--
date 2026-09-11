package io.github.lqb9.worktune.hook;

import android.content.Context;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;

import io.github.lqb9.worktune.BuildConfig;
import io.github.lqb9.worktune.LocalBridgeContract;
import io.github.lqb9.worktune.resolver.ApkIdentity;
import io.github.lqb9.worktune.resolver.FeatureCatalog;
import io.github.lqb9.worktune.resolver.ResolutionOutcome;
import io.github.lqb9.worktune.resolver.ResolvedMethod;

final class RuntimeDiagnosticReport {
    private RuntimeDiagnosticReport() {
    }

    static String create(
            ApkIdentity identity,
            long durationMs,
            Map<String, ResolutionOutcome> outcomes,
            List<HookInstallResult> hooks,
            String fatalError) throws Exception {
        JSONObject root = new JSONObject();
        root.put("schema", 1);
        root.put("generatedAtEpochMs", System.currentTimeMillis());
        root.put("moduleVersion", BuildConfig.VERSION_NAME);
        root.put("targetPackage", identity.packageName());
        root.put("targetVersionName", identity.versionName());
        root.put("targetVersionCode", identity.versionCode());
        root.put("apkContentFingerprintSha256", identity.fingerprint());
        root.put("apkSourceCount", identity.sourcePaths().size());
        root.put("durationMs", durationMs);
        root.put("networkUpload", false);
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
        return root.toString(2);
    }

    static void publish(Context context, String report) {
        Bundle values = new Bundle();
        values.putString(LocalBridgeContract.EXTRA_REPORT, report);
        context.getContentResolver().call(
                LocalBridgeContract.bridgeUri(),
                LocalBridgeContract.METHOD_RECORD_DIAGNOSTIC,
                null,
                values);
    }
}
