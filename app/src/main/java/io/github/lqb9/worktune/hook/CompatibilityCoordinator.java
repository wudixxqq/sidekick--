package io.github.lqb9.worktune.hook;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedModule;
import io.github.lqb9.worktune.FeaturePreferences;
import io.github.lqb9.worktune.resolver.ApkIdentity;
import io.github.lqb9.worktune.resolver.FeatureCatalog;
import io.github.lqb9.worktune.resolver.ResolutionCache;
import io.github.lqb9.worktune.resolver.ResolutionOutcome;
import io.github.lqb9.worktune.resolver.ResolverEngine;

final class CompatibilityCoordinator {
    private static final String TAG = "WorkTune";
    private static final AtomicBoolean STARTED = new AtomicBoolean();

    private CompatibilityCoordinator() {
    }

    static void start(
            XposedModule module,
            Context context,
            ClassLoader targetClassLoader,
            SharedPreferences featurePreferences) {
        if (!STARTED.compareAndSet(false, true)) {
            return;
        }
        if (!resolverEnabled(featurePreferences)) {
            module.log(Log.INFO, TAG, "Automatic compatibility scan is disabled");
            return;
        }

        Thread worker = new Thread(
                () -> resolveAndInstall(module, context, targetClassLoader, featurePreferences),
                "WorkTune-Resolver");
        worker.setDaemon(true);
        worker.start();
    }

    private static void resolveAndInstall(
            XposedModule module,
            Context context,
            ClassLoader targetClassLoader,
            SharedPreferences featurePreferences) {
        try {
            ApkIdentity identity = ApkIdentity.from(context);
            ResolutionCache cache = new ResolutionCache(context, identity);
            ResolverEngine engine = new ResolverEngine(identity, cache, targetClassLoader);
            Map<String, ResolutionOutcome> outcomes = engine.resolveAll(FeatureCatalog.all());

            for (ResolutionOutcome outcome : outcomes.values()) {
                module.log(
                        outcome.isResolved() ? Log.INFO : Log.WARN,
                        TAG,
                        "Resolver " + outcome.featureId() + " => "
                                + outcome.status() + " (" + outcome.detail() + ")");
            }

            ResolutionOutcome readReceipt = outcomes.get(FeatureCatalog.READ_RECEIPT_GUARD);
            if (readReceipt != null && readReceipt.isResolved()) {
                Method method = readReceipt.method().load(targetClassLoader);
                ReadReceiptHook.install(module, method, featurePreferences);
                module.log(Log.INFO, TAG, "Read-receipt guard installed; preference default is off");
            }
        } catch (Exception | LinkageError error) {
            module.log(Log.ERROR, TAG, "Compatibility startup failed safely", error);
        }
    }

    private static boolean resolverEnabled(SharedPreferences preferences) {
        if (preferences == null) {
            return true;
        }
        try {
            return preferences.getBoolean(FeaturePreferences.KEY_RESOLVER_ENABLED, true);
        } catch (RuntimeException ignored) {
            return true;
        }
    }
}
