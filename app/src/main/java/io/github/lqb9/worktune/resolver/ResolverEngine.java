package io.github.lqb9.worktune.resolver;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.MethodDataList;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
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
            Map<String, Map<String, ResolvedMethod>> candidates = new LinkedHashMap<>();
            for (FeatureSpec spec : cacheMisses) {
                candidates.put(spec.id(), new LinkedHashMap<>());
            }

            List<String> sourcePaths = identity.sourcePaths();
            for (int sourceIndex = 0; sourceIndex < sourcePaths.size(); sourceIndex++) {
                try (DexKitBridge bridge = DexKitBridge.create(sourcePaths.get(sourceIndex))) {
                    collectCandidates(bridge, cacheMisses, candidates);
                } catch (Exception | LinkageError error) {
                    String detail = "source " + (sourceIndex + 1) + "/" + sourcePaths.size()
                            + " scan failed: " + error.getClass().getSimpleName()
                            + ": " + error.getMessage();
                    for (FeatureSpec spec : cacheMisses) {
                        outcomes.put(spec.id(), ResolutionOutcome.failed(
                                spec.id(), ResolutionStatus.ERROR, detail));
                    }
                    return outcomes;
                }
            }

            for (FeatureSpec spec : cacheMisses) {
                outcomes.put(spec.id(), resolveCandidates(
                        spec,
                        candidates.get(spec.id()).values()));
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
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            cache.remove(spec.id());
            return null;
        }
    }

    private void collectCandidates(
            DexKitBridge bridge,
            List<FeatureSpec> specs,
            Map<String, Map<String, ResolvedMethod>> candidates) {
        for (FeatureSpec spec : specs) {
            MethodDataList found = bridge.findMethod(spec.query());
            Map<String, ResolvedMethod> featureCandidates = candidates.get(spec.id());
            for (MethodData item : found) {
                ResolvedMethod resolved = ResolvedMethod.from(item);
                featureCandidates.put(resolved.descriptor(), resolved);
            }
        }
    }

    private ResolutionOutcome resolveCandidates(
            FeatureSpec spec,
            Collection<ResolvedMethod> candidates) {
        try {
            if (candidates.isEmpty()) {
                return ResolutionOutcome.failed(
                        spec.id(), ResolutionStatus.NOT_FOUND, "no candidate");
            }
            if (candidates.size() != 1) {
                return ResolutionOutcome.failed(
                        spec.id(), ResolutionStatus.AMBIGUOUS,
                        candidates.size() + " candidates; feature disabled");
            }

            ResolvedMethod resolved = candidates.iterator().next();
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
