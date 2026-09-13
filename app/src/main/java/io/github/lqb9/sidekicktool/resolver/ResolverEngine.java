package io.github.lqb9.sidekicktool.resolver;

import org.luckypray.dexkit.DexKitBridge;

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

    public Map<String, ResolutionOutcome> resolveAll(List<FeatureResolver> resolvers) {
        Map<String, ResolutionOutcome> outcomes = new LinkedHashMap<>();
        List<FeatureResolver> cacheMisses = new ArrayList<>();

        for (FeatureResolver resolver : resolvers) {
            ResolutionOutcome cached = resolveCached(resolver);
            if (cached == null) {
                cacheMisses.add(resolver);
            } else {
                outcomes.put(resolver.id(), cached);
            }
        }
        if (cacheMisses.isEmpty()) {
            return outcomes;
        }

        try {
            loadLibrary();
        } catch (RuntimeException | LinkageError error) {
            String detail = describe(error);
            for (FeatureResolver resolver : cacheMisses) {
                outcomes.put(
                        resolver.id(),
                        ResolutionOutcome.failed(
                                resolver.id(), ResolutionStatus.ERROR, detail));
            }
            return outcomes;
        }

        Map<String, Map<String, ResolvedFeature>> candidates = new LinkedHashMap<>();
        Map<String, List<String>> featureErrors = new LinkedHashMap<>();
        for (FeatureResolver resolver : cacheMisses) {
            candidates.put(resolver.id(), new LinkedHashMap<>());
            featureErrors.put(resolver.id(), new ArrayList<>());
        }

        boolean sourceSetIncomplete = false;
        List<String> sourcePaths = identity.sourcePaths();
        for (int sourceIndex = 0; sourceIndex < sourcePaths.size(); sourceIndex++) {
            try (DexKitBridge bridge = DexKitBridge.create(sourcePaths.get(sourceIndex))) {
                DiscoveryContext context = new DiscoveryContext(bridge);
                for (FeatureResolver resolver : cacheMisses) {
                    try {
                        for (ResolvedFeature candidate : resolver.discover(context)) {
                            candidates.get(resolver.id()).put(
                                    candidate.canonicalKey(), candidate);
                        }
                    } catch (RuntimeException | LinkageError error) {
                        featureErrors.get(resolver.id()).add(
                                "source " + (sourceIndex + 1) + "/" + sourcePaths.size()
                                        + " discovery failed: " + describe(error));
                    }
                }
            } catch (RuntimeException | LinkageError error) {
                sourceSetIncomplete = true;
                String detail = "source " + (sourceIndex + 1) + "/" + sourcePaths.size()
                        + " could not be scanned: " + describe(error);
                for (FeatureResolver resolver : cacheMisses) {
                    featureErrors.get(resolver.id()).add(detail);
                }
            }
        }

        for (FeatureResolver resolver : cacheMisses) {
            List<String> errors = featureErrors.get(resolver.id());
            if (sourceSetIncomplete || !errors.isEmpty()) {
                outcomes.put(
                        resolver.id(),
                        ResolutionOutcome.failed(
                                resolver.id(),
                                ResolutionStatus.ERROR,
                                candidates.get(resolver.id()).size(),
                                String.join("; ", errors)));
                continue;
            }
            outcomes.put(
                    resolver.id(),
                    resolveCandidates(resolver, candidates.get(resolver.id())));
        }
        return outcomes;
    }

    private ResolutionOutcome resolveCached(FeatureResolver resolver) {
        ResolvedFeature cached = cache.load(resolver.id());
        if (cached == null) {
            return null;
        }
        if (validationFailure(resolver, cached) != null) {
            cache.remove(resolver.id());
            return null;
        }
        return ResolutionOutcome.resolved(
                resolver.id(), ResolutionStatus.RESOLVED_FROM_CACHE, cached);
    }

    private ResolutionOutcome resolveCandidates(
            FeatureResolver resolver,
            Map<String, ResolvedFeature> candidates) {
        if (candidates.isEmpty()) {
            return ResolutionOutcome.failed(
                    resolver.id(), ResolutionStatus.NOT_FOUND, 0, "no verified candidate");
        }
        if (candidates.size() != 1) {
            return ResolutionOutcome.failed(
                    resolver.id(),
                    ResolutionStatus.AMBIGUOUS,
                    candidates.size(),
                    candidates.size() + " verified candidates; feature disabled");
        }

        ResolvedFeature resolved = candidates.values().iterator().next();
        String validationFailure = validationFailure(resolver, resolved);
        if (validationFailure != null) {
            return ResolutionOutcome.failed(
                    resolver.id(),
                    ResolutionStatus.ERROR,
                    1,
                    validationFailure);
        }
        cache.save(resolver.id(), resolved);
        return ResolutionOutcome.resolved(
                resolver.id(), ResolutionStatus.RESOLVED_FROM_SCAN, resolved);
    }

    private String validationFailure(
            FeatureResolver resolver,
            ResolvedFeature feature) {
        for (Map.Entry<String, ResolvedMethod> entry : feature.methods().entrySet()) {
            try {
                entry.getValue().load(classLoader);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                return "method load failed for role " + entry.getKey()
                        + ": " + describe(error);
            }
        }
        try {
            return resolver.validate(feature, classLoader)
                    ? null
                    : "loaded-signature relationship validation rejected the candidate";
        } catch (RuntimeException | LinkageError error) {
            return "runtime validation failed: " + describe(error);
        }
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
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
