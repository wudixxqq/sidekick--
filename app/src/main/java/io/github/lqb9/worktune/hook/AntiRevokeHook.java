package io.github.lqb9.worktune.hook;

import android.content.SharedPreferences;

import java.util.LinkedHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.worktune.FeaturePreferences;
import io.github.lqb9.worktune.resolver.ResolvedFeature;

final class AntiRevokeHook {
    private AntiRevokeHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            SharedPreferences preferences) {
        XposedInterface.Hooker predicate = chain -> {
            if (PreferenceChecks.enabled(preferences, FeaturePreferences.KEY_ANTI_REVOKE)) {
                return Boolean.FALSE;
            }
            return chain.proceed();
        };
        LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
        hookers.put("message_predicate", predicate);
        hookers.put("protobuf_predicate", predicate);
        hookers.put("instance_predicate", predicate);
        return HookTransaction.install(module, feature, classLoader, hookers);
    }
}
