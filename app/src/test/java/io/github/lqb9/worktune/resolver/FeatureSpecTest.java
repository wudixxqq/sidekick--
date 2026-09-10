package io.github.lqb9.worktune.resolver;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class FeatureSpecTest {
    @Test
    public void wildcardParameterAcceptsChangedObfuscatedType() throws Exception {
        FeatureSpec spec = new FeatureSpec(
                "example",
                List.of("semantic-anchor"),
                "boolean",
                Collections.singletonList(null));
        Method candidate = Fixture.class.getDeclaredMethod("guard", Object.class);

        assertTrue(spec.accepts(candidate));
    }

    @Test
    public void stablePlatformParameterIsStillChecked() throws Exception {
        FeatureSpec spec = new FeatureSpec(
                "example",
                List.of("semantic-anchor"),
                "java.lang.String",
                Arrays.asList("java.lang.String", null));

        assertTrue(spec.accepts(Fixture.class.getDeclaredMethod(
                "transform", String.class, Object.class)));
        assertFalse(spec.accepts(Fixture.class.getDeclaredMethod(
                "wrongTransform", Integer.class, Object.class)));
    }

    private static final class Fixture {
        @SuppressWarnings("unused")
        private boolean guard(Object ignored) {
            return false;
        }

        @SuppressWarnings("unused")
        private String transform(String input, Object ignored) {
            return input;
        }

        @SuppressWarnings("unused")
        private String wrongTransform(Integer input, Object ignored) {
            return String.valueOf(input);
        }
    }
}
