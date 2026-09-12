package io.github.lqb9.sidekicktool.resolver;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class TypeNamesTest {
    @Test
    public void loadsPrimitiveAndArrayTypesWithoutInitialization() throws Exception {
        ClassLoader loader = getClass().getClassLoader();

        assertEquals(boolean.class, TypeNames.load("boolean", loader));
        assertEquals(String.class, TypeNames.load("java.lang.String", loader));
        assertEquals(int[][].class, TypeNames.load("int[][]", loader));
        assertEquals(String[].class, TypeNames.load("java.lang.String[]", loader));
    }
}
