package io.github.lqb9.worktune.resolver;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class FeatureCatalogTest {
    @Test
    public void productionFeaturesHaveUniqueIds() {
        Set<String> ids = new HashSet<>();
        for (FeatureResolver resolver : FeatureCatalog.resolvers()) {
            assertTrue(ids.add(resolver.id()));
        }
        assertEquals(4, ids.size());
        assertEquals(ids, new HashSet<>(FeatureCatalog.featureIds()));
    }

    @Test
    public void batchGroupsUseMultipleSemanticAnchors() {
        Map<String, java.util.Collection<String>> groups = FeatureCatalog.semanticGroups();
        assertEquals(3, groups.size());
        for (java.util.Collection<String> strings : groups.values()) {
            assertTrue(strings.size() >= 2);
            for (String value : strings) {
                assertFalse(value.isBlank());
            }
        }
    }

    @Test
    public void reflectionShapeSupportsWildcardParameters() throws Exception {
        Method method = Fixture.class.getDeclaredMethod("transform", String.class, Object.class);
        assertTrue(DiscoveryRules.reflectionShape(
                method,
                "java.lang.String",
                false,
                "java.lang.String",
                null));
        assertFalse(DiscoveryRules.reflectionShape(
                method,
                "boolean",
                false,
                "java.lang.String",
                null));
    }

    private static final class Fixture {
        @SuppressWarnings("unused")
        private String transform(String input, Object ignored) {
            return input;
        }
    }
}
