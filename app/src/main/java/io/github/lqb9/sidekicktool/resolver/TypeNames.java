package io.github.lqb9.sidekicktool.resolver;

import java.lang.reflect.Array;
import java.util.HashMap;
import java.util.Map;

final class TypeNames {
    private static final Map<String, Class<?>> PRIMITIVES = new HashMap<>();

    static {
        PRIMITIVES.put("void", void.class);
        PRIMITIVES.put("boolean", boolean.class);
        PRIMITIVES.put("byte", byte.class);
        PRIMITIVES.put("char", char.class);
        PRIMITIVES.put("short", short.class);
        PRIMITIVES.put("int", int.class);
        PRIMITIVES.put("long", long.class);
        PRIMITIVES.put("float", float.class);
        PRIMITIVES.put("double", double.class);
    }

    private TypeNames() {
    }

    static Class<?> load(String typeName, ClassLoader classLoader) throws ClassNotFoundException {
        Class<?> primitive = PRIMITIVES.get(typeName);
        if (primitive != null) {
            return primitive;
        }
        if (typeName.endsWith("[]")) {
            String componentName = typeName.substring(0, typeName.length() - 2);
            return Array.newInstance(load(componentName, classLoader), 0).getClass();
        }
        return Class.forName(typeName, false, classLoader);
    }
}
