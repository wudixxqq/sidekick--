package io.github.lqb9.sidekicktool.resolver;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.lqb9.sidekicktool.testing.FakeSharedPreferences;

/**
 * Pins the resolution cache identity.
 *
 * <p>The cache exists so a repeat launch skips the DEX scan, which makes the key
 * layout load-bearing in both directions. Too coarse and a target upgrade reuses
 * descriptors that no longer match; too fine and the cache never hits. The released
 * format is {@code "10." + package + ":" + versionCode + ":" + fingerprint + "."
 * + feature}, and this test fixes each component.</p>
 *
 * <p>It also covers the two load-time guards that keep a stale entry from being
 * trusted: an entry whose stored feature id disagrees with the requested one is
 * rejected, and an unparsable entry is evicted rather than re-read forever.</p>
 */
public final class ApkIdentityCacheKeyTest {

    private static final String PACKAGE = "com.tencent.wework";
    private static final long VERSION_CODE = 81206L;
    private static final String VERSION_NAME = "5.0.11";
    private static final String FINGERPRINT =
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final String BASE_PATH = "/data/app/base.apk";

    @Test
    public void cacheNamespaceIsPackageVersionCodeAndFingerprint() {
        assertEquals(
                PACKAGE + ":" + VERSION_CODE + ":" + FINGERPRINT,
                identity().cacheNamespace());
    }

    @Test
    public void identityExposesItsInputs() {
        ApkIdentity identity = identity();
        assertEquals(PACKAGE, identity.packageName());
        assertEquals(VERSION_CODE, identity.versionCode());
        assertEquals(VERSION_NAME, identity.versionName());
        assertEquals(FINGERPRINT, identity.fingerprint());
        assertEquals(BASE_PATH, identity.sourcePath());
        assertEquals(List.of(BASE_PATH), identity.sourcePaths());
    }

    /** Split paths come from the platform; later mutation must not rewrite history. */
    @Test
    public void sourcePathsAreCopiedAtConstruction() {
        List<String> paths = new ArrayList<>();
        paths.add(BASE_PATH);
        ApkIdentity identity = new ApkIdentity(
                PACKAGE, VERSION_CODE, VERSION_NAME, FINGERPRINT, BASE_PATH, paths);
        paths.add("/data/app/split_config.apk");
        assertEquals(1, identity.sourcePaths().size());
        assertEquals(List.of(BASE_PATH), identity.sourcePaths());
    }

    @Test
    public void entryIsStoredUnderTheSchemaPrefixedKey() {
        FakeSharedPreferences store = new FakeSharedPreferences();
        ResolutionCache cache = new ResolutionCache(store, identity());

        cache.save("anti_revoke", feature("anti_revoke", "alpha"));

        assertEquals(
                List.of("10." + identity().cacheNamespace() + ".anti_revoke"),
                new ArrayList<>(store.keys()));
    }

    @Test
    public void savedFeatureRoundTripsThroughTheStore() throws Exception {
        FakeSharedPreferences store = new FakeSharedPreferences();
        ResolutionCache cache = new ResolutionCache(store, identity());
        ResolvedFeature saved = feature("read_receipt_guard", "primary", "orchestrator");

        cache.save("read_receipt_guard", saved);
        ResolvedFeature loaded = cache.load("read_receipt_guard");

        assertNotNull(loaded);
        assertEquals(saved.featureId(), loaded.featureId());
        assertEquals(saved.canonicalKey(), loaded.canonicalKey());
        assertEquals(saved.methods().keySet(), loaded.methods().keySet());
    }

    @Test
    public void missingEntryLoadsAsNull() {
        ResolutionCache cache = new ResolutionCache(new FakeSharedPreferences(), identity());
        assertNull(cache.load("anti_revoke"));
    }

    /**
     * The stored payload carries its own feature id. If the two disagree the entry is
     * from a different feature or a damaged write, and the engine must rescan rather
     * than install descriptors resolved for something else.
     */
    @Test
    public void entryWhoseFeatureIdDisagreesIsRejected() throws Exception {
        FakeSharedPreferences store = new FakeSharedPreferences();
        ResolutionCache cache = new ResolutionCache(store, identity());

        cache.save("anti_revoke", feature("voice_forward", "forward_check"));

        assertNull(cache.load("anti_revoke"));
        assertFalse("a mismatched entry must not be silently kept", store.keys().isEmpty());
    }

    @Test
    public void unparsableEntryIsEvicted() {
        FakeSharedPreferences store = new FakeSharedPreferences();
        ResolutionCache cache = new ResolutionCache(store, identity());
        String key = "10." + identity().cacheNamespace() + ".anti_revoke";
        store.put(key, "this is not json");
        assertEquals(1, store.keys().size());

        assertNull(cache.load("anti_revoke"));
        assertTrue("the damaged entry must be evicted", store.keys().isEmpty());
    }

    @Test
    public void removeEvictsTheEntry() {
        FakeSharedPreferences store = new FakeSharedPreferences();
        ResolutionCache cache = new ResolutionCache(store, identity());
        cache.save("anti_revoke", feature("anti_revoke", "alpha"));

        cache.remove("anti_revoke");

        assertTrue(store.keys().isEmpty());
        assertNull(cache.load("anti_revoke"));
    }

    /** Two identities that differ only in fingerprint must not share entries. */
    @Test
    public void aDifferentFingerprintIsADifferentNamespace() {
        ApkIdentity other = new ApkIdentity(
                PACKAGE, VERSION_CODE, VERSION_NAME, "f".repeat(64), BASE_PATH,
                List.of(BASE_PATH));
        assertFalse(identity().cacheNamespace().equals(other.cacheNamespace()));
    }

    private static ApkIdentity identity() {
        return new ApkIdentity(
                PACKAGE, VERSION_CODE, VERSION_NAME, FINGERPRINT, BASE_PATH,
                List.of(BASE_PATH));
    }

    private static ResolvedFeature feature(String featureId, String... roles) {
        Map<String, ResolvedMethod> methods = new LinkedHashMap<>();
        for (String role : roles) {
            methods.put(role, method(role));
        }
        return new ResolvedFeature(featureId, methods, List.of("fixture"));
    }

    private static ResolvedMethod method(String name) {
        for (Method candidate : Fixture.class.getDeclaredMethods()) {
            if (candidate.getName().equals(name)) {
                candidate.setAccessible(true);
                return ResolvedMethod.from(candidate);
            }
        }
        throw new IllegalStateException("fixture method not found: " + name);
    }

    @SuppressWarnings("unused")
    private static final class Fixture {
        private void alpha() {
        }

        private void orchestrator() {
        }

        private void primary() {
        }

        private boolean forward_check() {
            return false;
        }
    }
}
