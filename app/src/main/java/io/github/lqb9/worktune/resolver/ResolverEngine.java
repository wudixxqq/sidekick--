package io.github.lqb9.worktune.resolver;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.MethodDataList;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ResolverEngine {
    private static final Object LIBRARY_LOCK = new Object();
    private static volatile boolean libraryLoaded;

    private final ApkIdentity identity;
    private final ResolutionCache cache;
    private final ClassLoader classLoader;

    public ResolverEngine(
            ApkIdentity identity,
            ResolutionCache cache,
            ClassLoader classLoader) {
        this.identity = identity;
        this.cache = cache;
        this.classLoader = classLoader;
    }

    public Map<String, ResolutionOutcome> resolveAll(List<FeatureSpec> specs) {
        Map<String, ResolutionOutcome> outcomes = new LinkedHashMap<>();
        List<FeatureSpec> cacheMisses = new ArrayList<>();

        for (FeatureSpec spec : specs) {
            ResolutionOutcome cached = resolveCached(spec);
            if (cached == null) {
                cacheMisses.add(spec);
            } else {
                outcomes.put(spec.id(), cached);
            }
        }

        if (cacheMisses.isEmpty()) {
            return outcomes;
        }

        try {
            loadLibrary();
            try (DexKitBridge bridge = DexKitBridge.create(identity.sourcePath())) {
                for (FeatureSpec spec : cacheMisses) {
                    outcomes.put(spec.id(), resolveWithBridge(bridge, spec));
                }
            }
        } catch (Exception | LinkageError error) {
            String detail = error.getClass().getSimpleName() + ": " + error.getMessage();
            for (FeatureSpec spec : cacheMisses) {
                outcomes.put(spec.id(), ResolutionOutcome.failed(
                        spec.id(), ResolutionStatus.ERROR, detail));
            }
        }

        return outcomes;
    }

    private ResolutionOutcome resolveCached(FeatureSpec spec) {
        ResolvedMethod cached = cache.load(spec.id());
        if (cached == null) {
            return null;
        }
        try {
            Method method = cached.load(classLoader);
            if (!spec.accepts(method)) {
                cache.remove(spec.id());
                return null;
            }
            return ResolutionOutcome.resolved(
                    spec.id(), ResolutionStatus.RESOLVED_FROM_CACHE, cached);
        } catch (ReflectiveOperationException | RuntimeException error) {
            cache.remove(spec.id());
            return null;
        }
    }

    private ResolutionOutcome resolveWithBridge(DexKitBridge bridge, FeatureSpec spec) {
        try {
            MethodDataList candidates = bridge.findMethod(spec.query());
            if (candidates.isEmpty()) {
                return ResolutionOutcome.failed(
                        spec.id(), ResolutionStatus.NOT_FOUND, "no candidate");
            }
            if (candidates.size() != 1) {
                return ResolutionOutcome.failed(
                        spec.id(), ResolutionStatus.AMBIGUOUS,
                        candidates.size() + " candidates; feature disabled");
            }

            MethodData candidate = candidates.get(0);
            ResolvedMethod resolved = ResolvedMethod.from(candidate);
            Method reflected = resolved.load(classLoader);
            if (!spec.accepts(reflected)) {
                return ResolutionOutcome.failed(
                        spec.id(), ResolutionStatus.ERROR,
                        "reflection validation rejected the candidate");
            }
            cache.save(spec.id(), resolved);
            return ResolutionOutcome.resolved(
                    spec.id(), ResolutionStatus.RESOLVED_FROM_SCAN, resolved);
        } catch (Exception | LinkageError error) {
            return ResolutionOutcome.failed(
                    spec.id(),
                    ResolutionStatus.ERROR,
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    private static void loadLibrary() {
        if (libraryLoaded) {
            return;
        }
        synchronized (LIBRARY_LOCK) {
            if (!libraryLoaded) {
                System.loadLibrary("dexkit");
                libraryLoaded = true;
            }
        }
    }
}
