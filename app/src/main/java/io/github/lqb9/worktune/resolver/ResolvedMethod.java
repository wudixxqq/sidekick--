package io.github.lqb9.worktune.resolver;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ResolvedMethod {
    private final String descriptor;
    private final String className;
    private final String methodName;
    private final String returnTypeName;
    private final List<String> parameterTypeNames;
    private final boolean isStatic;

    private ResolvedMethod(
            String descriptor,
            String className,
            String methodName,
            String returnTypeName,
            List<String> parameterTypeNames,
            boolean isStatic) {
        this.descriptor = descriptor;
        this.className = className;
        this.methodName = methodName;
        this.returnTypeName = returnTypeName;
        this.parameterTypeNames = Collections.unmodifiableList(new ArrayList<>(parameterTypeNames));
        this.isStatic = isStatic;
    }

    public static ResolvedMethod from(MethodData method) {
        return new ResolvedMethod(
                method.getDescriptor(),
                method.getClassName(),
                method.getMethodName(),
                method.getReturnTypeName(),
                method.getParamTypeNames(),
                Modifier.isStatic(method.getModifiers()));
    }

    public static ResolvedMethod fromJson(String value) throws JSONException {
        JSONObject json = new JSONObject(value);
        JSONArray params = json.getJSONArray("parameters");
        List<String> parameterTypes = new ArrayList<>(params.length());
        for (int i = 0; i < params.length(); i++) {
            parameterTypes.add(params.getString(i));
        }
        return new ResolvedMethod(
                json.getString("descriptor"),
                json.getString("class"),
                json.getString("method"),
                json.getString("returns"),
                parameterTypes,
                json.getBoolean("static"));
    }

    public String toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("descriptor", descriptor);
        json.put("class", className);
        json.put("method", methodName);
        json.put("returns", returnTypeName);
        json.put("static", isStatic);
        json.put("parameters", new JSONArray(parameterTypeNames));
        return json.toString();
    }

    public Method load(ClassLoader classLoader) throws ReflectiveOperationException {
        Class<?> owner = Class.forName(className, false, classLoader);
        Class<?>[] parameters = new Class<?>[parameterTypeNames.size()];
        for (int i = 0; i < parameterTypeNames.size(); i++) {
            parameters[i] = TypeNames.load(parameterTypeNames.get(i), classLoader);
        }
        Method method = owner.getDeclaredMethod(methodName, parameters);
        method.setAccessible(true);
        if (!returnTypeName.equals(method.getReturnType().getTypeName())) {
            throw new NoSuchMethodException("Cached return type changed for " + descriptor);
        }
        if (Modifier.isStatic(method.getModifiers()) != isStatic) {
            throw new NoSuchMethodException("Cached static flag changed for " + descriptor);
        }
        return method;
    }

    public String descriptor() {
        return descriptor;
    }

    public String className() {
        return className;
    }

    public String methodName() {
        return methodName;
    }

    public String returnTypeName() {
        return returnTypeName;
    }

    public List<String> parameterTypeNames() {
        return parameterTypeNames;
    }

    public boolean isStatic() {
        return isStatic;
    }
}
