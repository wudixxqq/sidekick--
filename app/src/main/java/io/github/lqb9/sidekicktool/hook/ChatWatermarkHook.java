package io.github.lqb9.sidekicktool.hook;

import android.content.SharedPreferences;

import java.util.LinkedHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;

final class ChatWatermarkHook {
    private ChatWatermarkHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            SharedPreferences preferences) {
        XposedInterface.Hooker hooker = chain -> {
            Object original = chain.proceed();
            if (!PreferenceChecks.enabled(
                    preferences, FeaturePreferences.KEY_CHAT_WATERMARK)) {
                return original;
            }
            RuntimeTally.hit(FeatureCatalog.CHAT_WATERMARK);
            return Boolean.FALSE;
        };
        LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
        hookers.put("watermark_enabled", hooker);
        return HookTransaction.install(module, feature, classLoader, hookers);
    }
}
