package io.github.lqb9.sidekicktool.resolver;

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
        assertEquals(8, ids.size());
        assertEquals(ids, new HashSet<>(FeatureCatalog.resolverFeatureIds()));
        assertEquals(10, new HashSet<>(FeatureCatalog.featureIds()).size());
        assertTrue(FeatureCatalog.featureIds().contains(FeatureCatalog.SYSTEM_LOCATION));
        assertTrue(FeatureCatalog.featureIds().contains(FeatureCatalog.WIFI_IDENTITY));
    }

    @Test
    public void batchGroupsUseMultipleSemanticAnchors() {
        Map<String, java.util.Collection<String>> groups = FeatureCatalog.semanticGroups();
        assertEquals(5, groups.size());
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

    @Test
    public void reflectionMethodDescriptorIsDexCompatible() throws Exception {
        Method method = Fixture.class.getDeclaredMethod("transform", String.class, Object.class);
        ResolvedMethod resolved = ResolvedMethod.from(method);
        assertTrue(resolved.descriptor().endsWith(
                "->transform(Ljava/lang/String;Ljava/lang/Object;)Ljava/lang/String;"));
    }

    @Test
    public void protobufNestedMessageUsesBinaryClassName() {
        assertEquals(
                "com.tencent.wework.foundation.model.pb.WwMessage$Message",
                DiscoveryRules.PB_MESSAGE);
    }

    private static final class Fixture {
        @SuppressWarnings("unused")
        private String transform(String input, Object ignored) {
            return input;
        }
    }
}
