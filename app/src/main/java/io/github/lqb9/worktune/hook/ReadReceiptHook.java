package io.github.lqb9.worktune.hook;

import android.content.SharedPreferences;

import java.util.LinkedHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.worktune.FeaturePreferences;
import io.github.lqb9.worktune.resolver.ResolvedFeature;

final class ReadReceiptHook {
    private ReadReceiptHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            SharedPreferences preferences) {
        XposedInterface.Hooker booleanGuard = chain -> {
            if (PreferenceChecks.enabled(
                    preferences, FeaturePreferences.KEY_HIDE_READ_RECEIPT)) {
                return Boolean.FALSE;
            }
            return chain.proceed();
        };
        XposedInterface.Hooker voidGuard = chain -> {
            if (PreferenceChecks.enabled(
                    preferences, FeaturePreferences.KEY_HIDE_READ_RECEIPT)) {
                return null;
            }
            return chain.proceed();
        };
        LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
        hookers.put("primary", booleanGuard);
        hookers.put("orchestrator", booleanGuard);
        hookers.put("ack_dispatch", voidGuard);
        return HookTransaction.install(module, feature, classLoader, hookers);
    }
}
