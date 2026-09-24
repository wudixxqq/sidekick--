package io.github.lqb9.sidekicktool.hook;

import android.content.SharedPreferences;

import java.util.LinkedHashMap;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;

/**
 * Keeps revoked messages visible by answering "not revoked" on every path that leads
 * to the message being removed.
 *
 * <p>This used to also stamp the message with a badge. The badge was an added
 * {@code TextView} inside the target's own view tree, marked with a module-chosen tag
 * and carrying a colour and a string the target never produces, which made a retained
 * message trivially findable by anything that walks the hierarchy. The feature never
 * needed it: the point is that the message is still there.</p>
 */
final class AntiRevokeHook {
    private AntiRevokeHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            SharedPreferences preferences) {
        try {
            XposedInterface.Hooker predicate = chain -> {
                if (PreferenceChecks.enabled(
                        preferences, FeaturePreferences.KEY_ANTI_REVOKE)) {
                    RuntimeTally.hit(FeatureCatalog.ANTI_REVOKE);
                    return Boolean.FALSE;
                }
                return chain.proceed();
            };
            LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
            hookers.put("message_predicate", predicate);
            hookers.put("protobuf_predicate", predicate);
            hookers.put("instance_predicate", predicate);
            return HookTransaction.install(module, feature, classLoader, hookers);
        } catch (RuntimeException | LinkageError error) {
            return new HookInstallResult(
                    feature.featureId(),
                    3,
                    List.of(),
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }
}
