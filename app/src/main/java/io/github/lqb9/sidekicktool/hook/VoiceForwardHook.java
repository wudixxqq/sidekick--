package io.github.lqb9.sidekicktool.hook;

import android.content.SharedPreferences;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Set;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;

final class VoiceForwardHook {
    private static final Set<Integer> FORWARDABLE_CONTENT_TYPES = Set.of(9, 16, 21, 50);

    private VoiceForwardHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            SharedPreferences preferences) {
        try {
            Method forward = feature.method("forward_check").load(classLoader);
            Method revokeState = feature.method("revoke_state_dependency").load(classLoader);
            Method contentType = findContentType(forward.getDeclaringClass());
            XposedInterface.Hooker hooker = chain -> {
                Object original = chain.proceed();
                if (!PreferenceChecks.enabled(
                        preferences, FeaturePreferences.KEY_VOICE_FORWARD)) {
                    return original;
                }
                Object receiver = chain.getThisObject();
                if (receiver == null) {
                    return original;
                }
                try {
                    if (Boolean.TRUE.equals(revokeState.invoke(receiver))) {
                        return original;
                    }
                    Object value = contentType.invoke(receiver);
                    if (value instanceof Number
                            && FORWARDABLE_CONTENT_TYPES.contains(
                                    ((Number) value).intValue())) {
                        RuntimeTally.hit(FeatureCatalog.VOICE_FORWARD);
                        return Boolean.TRUE;
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Keep the original result when runtime state cannot be verified.
                }
                return original;
            };
            LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
            hookers.put("forward_check", hooker);
            return HookTransaction.install(module, feature, classLoader, hookers);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            return new HookInstallResult(
                    feature.featureId(),
                    1,
                    java.util.List.of(),
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    private static Method findContentType(Class<?> owner) throws NoSuchMethodException {
        for (Class<?> cursor = owner; cursor != null; cursor = cursor.getSuperclass()) {
            try {
                Method method = cursor.getDeclaredMethod("getContentType");
                if (method.getReturnType() == int.class) {
                    method.setAccessible(true);
                    return method;
                }
            } catch (NoSuchMethodException ignored) {
                // Continue up the message-model hierarchy.
            }
        }
        throw new NoSuchMethodException("semantic getContentType() not found");
    }
}
