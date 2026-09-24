package io.github.lqb9.sidekicktool.hook;

import android.content.SharedPreferences;

import java.util.LinkedHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;

final class TabletModeHook {
    private TabletModeHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            SharedPreferences preferences) {
        XposedInterface.Hooker hooker = chain -> {
            if (!PreferenceChecks.enabled(
                    preferences, FeaturePreferences.KEY_TABLET_MODE)) {
                return chain.proceed();
            }
            RuntimeTally.hit(FeatureCatalog.TABLET_MODE);
            return Boolean.TRUE;
        };
        LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
        hookers.put("application", hooker);
        hookers.put("service", hooker);
        return HookTransaction.install(module, feature, classLoader, hookers);
    }
}
