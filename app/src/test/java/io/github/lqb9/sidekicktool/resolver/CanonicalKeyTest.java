package io.github.lqb9.sidekicktool.resolver;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@link ResolvedFeature#canonicalKey()} is the de-duplication identity used when
 * candidates from several APK sources (base plus each split) are merged, and the
 * engine refuses to install anything unless exactly one survives. That check is
 * only sound if the key ignores role insertion order and actually changes when a
 * role or a descriptor changes.
 */
public final class CanonicalKeyTest {

    @Test
    public void keyIsIndependentOfRoleInsertionOrder() throws Exception {
        Map<String, ResolvedMethod> first = new LinkedHashMap<>();
        first.put("alpha", method("alpha"));
        first.put("beta", method("beta"));
        first.put("gamma", method("gamma"));

        // Same members, deliberately inserted back to front.
        Map<String, ResolvedMethod> second = new LinkedHashMap<>();
        second.put("gamma", method("gamma"));
        second.put("beta", method("beta"));
        second.put("alpha", method("alpha"));

        assertEquals(feature("demo", first).canonicalKey(),
                feature("demo", second).canonicalKey());
    }

    @Test
    public void keyIsStableAcrossRepeatedCalls() throws Exception {
        Map<String, ResolvedMethod> roles = new LinkedHashMap<>();
        roles.put("beta", method("beta"));
        roles.put("alpha", method("alpha"));
        ResolvedFeature resolved = feature("demo", roles);
        assertEquals(resolved.canonicalKey(), resolved.canonicalKey());
    }

    @Test
    public void keyEncodesFeatureIdAndSortedRoleDescriptorPairs() throws Exception {
        Map<String, ResolvedMethod> roles = new LinkedHashMap<>();
        roles.put("beta", method("beta"));
        roles.put("alpha", method("alpha"));

        String key = feature("demo", roles).canonicalKey();

        String alphaDescriptor = method("alpha").descriptor();
        String betaDescriptor = method("beta").descriptor();
        assertEquals(
                "demo|alpha=" + alphaDescriptor + "|beta=" + betaDescriptor,
                key);
    }

    @Test
    public void keyChangesWithFeatureId() throws Exception {
        Map<String, ResolvedMethod> roles = new LinkedHashMap<>();
        roles.put("alpha", method("alpha"));
        assertNotEquals(
                feature("demo", roles).canonicalKey(),
                feature("other", roles).canonicalKey());
    }

    @Test
    public void keyChangesWhenARoleIsRenamed() throws Exception {
        Map<String, ResolvedMethod> first = new LinkedHashMap<>();
        first.put("alpha", method("alpha"));
        Map<String, ResolvedMethod> second = new LinkedHashMap<>();
        second.put("renamed", method("alpha"));
        assertNotEquals(
                feature("demo", first).canonicalKey(),
                feature("demo", second).canonicalKey());
    }

    /**
     * A role pointing at a different member must not collide. This is the case
     * that keeps two genuinely different candidates from looking identical.
     */
    @Test
    public void keyChangesWhenADescriptorChanges() throws Exception {
        Map<String, ResolvedMethod> first = new LinkedHashMap<>();
        first.put("alpha", method("alpha"));
        Map<String, ResolvedMethod> second = new LinkedHashMap<>();
        second.put("alpha", method("beta"));
        assertNotEquals(
                feature("demo", first).canonicalKey(),
                feature("demo", second).canonicalKey());
    }

    @Test
    public void missingRolesStillProduceAKey() {
        ResolvedFeature resolved = new ResolvedFeature("demo", Map.of(), List.of());
        assertEquals("demo", resolved.canonicalKey());
        assertTrue(resolved.methods().isEmpty());
    }

    private static ResolvedFeature feature(String id, Map<String, ResolvedMethod> roles) {
        return new ResolvedFeature(id, roles, new ArrayList<>());
    }

    private static ResolvedMethod method(String name) throws Exception {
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

        private void beta() {
        }

        private void gamma() {
        }
    }
}
