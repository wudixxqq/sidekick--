package io.github.lqb9.sidekicktool.hook;

import android.content.SharedPreferences;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.LocationProfile;
import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;
import io.github.lqb9.sidekicktool.resolver.ResolvedMethod;

final class TencentLocationHook {
    private static final String LISTENER =
            "com.tencent.map.geolocation.sapp.TencentLocationListener";
    private static final Map<Object, Object> LISTENER_PROXIES =
            Collections.synchronizedMap(new IdentityHashMap<>());

    private TencentLocationHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            SharedPreferences preferences) {
        try {
            Class<?> listenerType = Class.forName(LISTENER, false, classLoader);
            LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
            for (Map.Entry<String, ResolvedMethod> entry : feature.methods().entrySet()) {
                String role = entry.getKey();
                if (role.startsWith("request_")) {
                    int listenerIndex = entry.getValue().parameterTypeNames().indexOf(LISTENER);
                    if (listenerIndex < 0) {
                        throw new IllegalStateException("request listener parameter missing");
                    }
                    hookers.put(role, requestHook(
                            preferences, listenerType, listenerIndex));
                }
            }
            hookers.put("remove_updates", removeHook(listenerType));
            hookers.put("last_known", chain -> {
                Object result = chain.proceed();
                LocationProfile profile = activeProfile(preferences);
                return profile == null || result == null
                        ? result : wrapLocation(result, preferences);
            });
            return HookTransaction.install(module, feature, classLoader, hookers);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            return new HookInstallResult(
                    feature.featureId(),
                    6,
                    List.of(),
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    private static XposedInterface.Hooker requestHook(
            SharedPreferences preferences,
            Class<?> listenerType,
            int listenerIndex) {
        return chain -> {
            if (activeProfile(preferences) == null) {
                return chain.proceed();
            }
            Object[] arguments = chain.getArgs().toArray();
            if (listenerIndex >= arguments.length || arguments[listenerIndex] == null) {
                return chain.proceed();
            }
            arguments[listenerIndex] = wrapListener(
                    arguments[listenerIndex], listenerType, preferences);
            return chain.proceed(arguments);
        };
    }

    private static XposedInterface.Hooker removeHook(Class<?> listenerType) {
        return chain -> {
            Object[] arguments = chain.getArgs().toArray();
            if (arguments.length != 1 || arguments[0] == null) {
                return chain.proceed();
            }
            Object original = arguments[0];
            Object proxy = LISTENER_PROXIES.remove(original);
            if (proxy != null && listenerType.isInstance(proxy)) {
                arguments[0] = proxy;
                return chain.proceed(arguments);
            }
            return chain.proceed();
        };
    }

    private static Object wrapListener(
            Object listener,
            Class<?> listenerType,
            SharedPreferences preferences) {
        if (Proxy.isProxyClass(listener.getClass())) {
            try {
                if (Proxy.getInvocationHandler(listener) instanceof ListenerHandler) {
                    return listener;
                }
            } catch (RuntimeException ignored) {
                // Fall through and create a verified wrapper.
            }
        }
        Object existing = LISTENER_PROXIES.get(listener);
        if (existing != null) {
            return existing;
        }
        Object proxy = Proxy.newProxyInstance(
                listenerType.getClassLoader(),
                new Class<?>[]{listenerType},
                new ListenerHandler(listener, preferences));
        LISTENER_PROXIES.put(listener, proxy);
        return proxy;
    }

    private static Object wrapLocation(Object location, SharedPreferences preferences) {
        Class<?>[] interfaces = allInterfaces(location.getClass());
        if (interfaces.length == 0) {
            return location;
        }
        return Proxy.newProxyInstance(
                location.getClass().getClassLoader(),
                interfaces,
                new LocationHandler(location, preferences));
    }

    private static Object wrapPoi(Object poi, SharedPreferences preferences) {
        Class<?>[] interfaces = allInterfaces(poi.getClass());
        if (interfaces.length == 0) {
            return poi;
        }
        return Proxy.newProxyInstance(
                poi.getClass().getClassLoader(),
                interfaces,
                (proxy, method, args) -> {
                    LocationProfile profile = activeProfile(preferences);
                    if (profile != null && method.getParameterCount() == 0) {
                        if ("getName".equals(method.getName())) {
                            return profile.name();
                        }
                        if ("getAddress".equals(method.getName())) {
                            return profile.address();
                        }
                    }
                    return invoke(method, poi, args);
                });
    }

    private static Class<?>[] allInterfaces(Class<?> type) {
        List<Class<?>> interfaces = new ArrayList<>();
        for (Class<?> cursor = type; cursor != null; cursor = cursor.getSuperclass()) {
            for (Class<?> item : cursor.getInterfaces()) {
                if (Modifier.isPublic(item.getModifiers()) && !interfaces.contains(item)) {
                    interfaces.add(item);
                }
            }
        }
        return interfaces.toArray(new Class<?>[0]);
    }

    private static LocationProfile activeProfile(SharedPreferences preferences) {
        if (!PreferenceChecks.enabled(
                preferences, FeaturePreferences.KEY_LOCATION_SPOOF)) {
            return null;
        }
        return LocationProfile.read(preferences);
    }

    private static Object invoke(Method method, Object receiver, Object[] arguments)
            throws Throwable {
        try {
            return method.invoke(receiver, arguments);
        } catch (InvocationTargetException error) {
            throw error.getCause();
        }
    }

    private static final class ListenerHandler implements InvocationHandler {
        private final Object listener;
        private final SharedPreferences preferences;

        ListenerHandler(Object listener, SharedPreferences preferences) {
            this.listener = listener;
            this.preferences = preferences;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) throws Throwable {
            if (method.getDeclaringClass() == Object.class) {
                if ("equals".equals(method.getName())) {
                    return proxy == arguments[0];
                }
                if ("hashCode".equals(method.getName())) {
                    return System.identityHashCode(proxy);
                }
                if ("toString".equals(method.getName())) {
                    return "SidekickToolLocationListener(" + listener + ')';
                }
            }
            Object[] forwarded = arguments;
            if ("onLocationChanged".equals(method.getName())
                    && arguments != null && arguments.length >= 1
                    && arguments[0] != null && activeProfile(preferences) != null) {
                forwarded = arguments.clone();
                forwarded[0] = wrapLocation(arguments[0], preferences);
            }
            return TencentLocationHook.invoke(method, listener, forwarded);
        }
    }

    private static final class LocationHandler implements InvocationHandler {
        private final Object location;
        private final SharedPreferences preferences;

        LocationHandler(Object location, SharedPreferences preferences) {
            this.location = location;
            this.preferences = preferences;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) throws Throwable {
            if (method.getDeclaringClass() == Object.class) {
                return TencentLocationHook.invoke(method, location, arguments);
            }
            LocationProfile profile = activeProfile(preferences);
            if (profile == null || method.getParameterCount() != 0) {
                return TencentLocationHook.invoke(method, location, arguments);
            }
            switch (method.getName()) {
                case "getLatitude":
                    RuntimeTally.sample(
                            FeatureCatalog.TENCENT_LOCATION,
                            DiagnosticPanel.coordinates(profile.latitude(), profile.longitude()));
                    return profile.latitude();
                case "getLongitude":
                    RuntimeTally.hit(FeatureCatalog.TENCENT_LOCATION);
                    return profile.longitude();
                case "getName":
                    return profile.name();
                case "getAddress":
                    return profile.address();
                case "getCity":
                case "getDistrict":
                case "getProvince":
                case "getStreet":
                    return "";
                case "getPoiList":
                    Object value = TencentLocationHook.invoke(method, location, arguments);
                    if (!(value instanceof List<?>)) {
                        return value;
                    }
                    List<?> source = (List<?>) value;
                    List<Object> wrapped = new ArrayList<>(source.size());
                    for (Object item : source) {
                        wrapped.add(item == null ? null : wrapPoi(item, preferences));
                    }
                    return wrapped;
                default:
                    return TencentLocationHook.invoke(method, location, arguments);
            }
        }
    }
}
