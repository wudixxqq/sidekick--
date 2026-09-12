package io.github.lqb9.sidekicktool.hook;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;
import io.github.lqb9.sidekicktool.resolver.ResolvedMethod;

final class HookTransaction {
    private HookTransaction() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            LinkedHashMap<String, XposedInterface.Hooker> hookers) {
        List<XposedInterface.HookHandle> handles = new ArrayList<>();
        List<String> descriptors = new ArrayList<>();
        try {
            for (Map.Entry<String, XposedInterface.Hooker> entry : hookers.entrySet()) {
                ResolvedMethod resolved = feature.method(entry.getKey());
                if (resolved == null) {
                    throw new IllegalStateException("missing resolved role " + entry.getKey());
                }
                Method method = resolved.load(classLoader);
                XposedInterface.HookHandle handle = module.hook(method)
                        .setId("sidekick-tool." + feature.featureId() + "." + entry.getKey())
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(entry.getValue());
                if (!method.equals(handle.getExecutable())) {
                    handle.unhook();
                    throw new IllegalStateException("framework returned a mismatched hook handle");
                }
                handles.add(handle);
                descriptors.add(resolved.descriptor());
            }
            return new HookInstallResult(
                    feature.featureId(), hookers.size(), descriptors, null);
        } catch (Throwable error) {
            for (XposedInterface.HookHandle handle : handles) {
                try {
                    handle.unhook();
                } catch (Throwable ignored) {
                    // Best-effort rollback; never crash the host during recovery.
                }
            }
            String message = error.getMessage();
            return new HookInstallResult(
                    feature.featureId(),
                    hookers.size(),
                    List.of(),
                    error.getClass().getSimpleName()
                            + (message == null ? "" : ": " + message));
        }
    }
}
