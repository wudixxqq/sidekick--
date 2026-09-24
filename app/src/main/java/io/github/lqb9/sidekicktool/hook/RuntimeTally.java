package io.github.lqb9.sidekicktool.hook;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;

/**
 * Per-feature runtime counters.
 *
 * <p>A verified hook install only proves that the framework handed back the expected
 * number of handles. It says nothing about whether the substituted branch is ever
 * taken, which is the difference a user actually cares about ("已安装" versus "真的
 * 生效了"). Every hook that replaces a value records a hit here so the diagnostic
 * panel can show both. Counters live in memory only and are never persisted.</p>
 */
final class RuntimeTally {

    private static final ConcurrentHashMap<String, LongAdder> HITS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, String> SAMPLES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, String> NOTES = new ConcurrentHashMap<>();

    private RuntimeTally() {
    }

    static void hit(String featureId) {
        HITS.computeIfAbsent(featureId, key -> new LongAdder()).increment();
    }

    /** Records a hit together with the value that replaced the original one. */
    static void sample(String featureId, String text) {
        hit(featureId);
        if (text != null && !text.isEmpty()) {
            SAMPLES.put(featureId, text);
        }
    }

    /**
     * Records an observation that is not tied to a feature's hit count, such as how
     * many fields of a rebuilt platform object could be preserved.
     */
    static void note(String key, String value) {
        if (value != null && !value.isEmpty()) {
            NOTES.put(key, value);
        }
    }

    static String note(String key) {
        return NOTES.get(key);
    }

    static long hits(String featureId) {
        LongAdder adder = HITS.get(featureId);
        return adder == null ? 0L : adder.sum();
    }

    /** Hit counts in catalogue order, so the report reads the same on every device. */
    static Map<String, Long> allHits() {
        Map<String, Long> snapshot = new LinkedHashMap<>();
        for (String featureId : FeatureCatalog.featureIds()) {
            snapshot.put(featureId, hits(featureId));
        }
        return snapshot;
    }

    static Map<String, String> allSamples() {
        return new LinkedHashMap<>(SAMPLES);
    }

    static Map<String, String> allNotes() {
        return new LinkedHashMap<>(NOTES);
    }

    /** Test-only: counters are process-wide state and tests must not leak into each other. */
    static void reset() {
        HITS.clear();
        SAMPLES.clear();
        NOTES.clear();
    }
}
