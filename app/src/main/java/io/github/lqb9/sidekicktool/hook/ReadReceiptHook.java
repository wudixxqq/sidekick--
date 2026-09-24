package io.github.lqb9.sidekicktool.hook;

import android.content.SharedPreferences;

import java.util.LinkedHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;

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
                RuntimeTally.hit(FeatureCatalog.READ_RECEIPT_GUARD);
                return Boolean.FALSE;
            }
            return chain.proceed();
        };
        XposedInterface.Hooker voidGuard = chain -> {
            if (PreferenceChecks.enabled(
                    preferences, FeaturePreferences.KEY_HIDE_READ_RECEIPT)) {
                RuntimeTally.hit(FeatureCatalog.READ_RECEIPT_GUARD);
                return null;
            }
            return chain.proceed();
        };
        LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
        hookers.put("primary", booleanGuard);
        hookers.put("orchestrator", booleanGuard);
        hookers.put("api_capability", booleanGuard);
        hookers.put("model_capability", booleanGuard);
        hookers.put("ack_dispatch", voidGuard);
        hookers.put("ack_auto_position", voidGuard);
        hookers.put("ack_front_position", voidGuard);
        return HookTransaction.install(module, feature, classLoader, hookers);
    }
}
