package io.github.lqb9.worktune.resolver;

import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class FeatureSpec {
    private final String id;
    private final List<String> semanticStrings;
    private final String returnType;
    private final List<String> parameterTypes;

    public FeatureSpec(
            String id,
            List<String> semanticStrings,
            String returnType,
            List<String> parameterTypes) {
        this.id = id;
        this.semanticStrings = Collections.unmodifiableList(new ArrayList<>(semanticStrings));
        this.returnType = returnType;
        this.parameterTypes = Collections.unmodifiableList(new ArrayList<>(parameterTypes));
    }

    public FindMethod query() {
        MethodMatcher matcher = MethodMatcher.create()
                .usingStrings(semanticStrings, StringMatchType.Equals, false)
                .returnType(returnType)
                .paramTypes(parameterTypes);
        return FindMethod.create().matcher(matcher);
    }

    public boolean accepts(Method method) {
        if (!returnType.equals(method.getReturnType().getTypeName())) {
            return false;
        }
        Class<?>[] actualParameters = method.getParameterTypes();
        if (actualParameters.length != parameterTypes.size()) {
            return false;
        }
        for (int i = 0; i < parameterTypes.size(); i++) {
            String expected = parameterTypes.get(i);
            if (expected != null && !expected.equals(actualParameters[i].getTypeName())) {
                return false;
            }
        }
        return true;
    }

    public String id() {
        return id;
    }

    public List<String> semanticStrings() {
        return semanticStrings;
    }

    public String returnType() {
        return returnType;
    }

    public List<String> parameterTypes() {
        return parameterTypes;
    }
}
