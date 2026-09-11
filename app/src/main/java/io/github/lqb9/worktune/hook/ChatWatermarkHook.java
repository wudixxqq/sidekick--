package io.github.lqb9.worktune.hook;

import android.content.SharedPreferences;

import java.util.LinkedHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.worktune.FeaturePreferences;
import io.github.lqb9.worktune.resolver.ResolvedFeature;

final class ChatWatermarkHook {
    private ChatWatermarkHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            SharedPreferences preferences) {
        XposedInterface.Hooker hooker = chain ->
                PreferenceChecks.enabled(
                        preferences, FeaturePreferences.KEY_CHAT_WATERMARK)
                        ? Boolean.FALSE : chain.proceed();
        LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
        hookers.put("watermark_enabled", hooker);
        return HookTransaction.install(module, feature, classLoader, hookers);
    }
}
