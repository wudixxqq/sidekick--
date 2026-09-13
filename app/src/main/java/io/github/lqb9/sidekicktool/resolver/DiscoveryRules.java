package io.github.lqb9.sidekicktool.resolver;

import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.FieldData;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.UsingFieldData;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

final class DiscoveryRules {
    static final String BITMAP = "android.graphics.Bitmap";
    static final String MESSAGE = "com.tencent.wework.foundation.model.Message";
    static final String PB_MESSAGE =
            "com.tencent.wework.foundation.model.pb.WwMessage$Message";
    static final String CONVERSATION_SERVICE =
            "com.tencent.wework.foundation.logic.ConversationService";
    static final String MESSAGE_ITEM_VIEW =
            "com.tencent.wework.msg.views.MessageListBaseItemView";
    static final String MESSAGE_OBSERVER =
            "com.tencent.wework.foundation.observer.IMessageObserver";
    static final String NAME_CARD_API = "com.tencent.wework.namecard.api.INameCard";
    static final String ENTERPRISE_API =
            "com.tencent.wework.enterprisemgr.EnterpriseMgrApiImpl";
    static final String FOUNDATION_APPLICATION =
            "com.tencent.wework.foundation.logic.Application";
    static final String WEWORK_SERVICE =
            "com.tencent.wework.foundation.impl.WeworkServiceImpl";
    static final String TOP_BAR_VIEW =
            "com.tencent.wework.common.views.TopBarView";
    static final String MAIN_ACTIVITY =
            "com.tencent.wework.launch.WwMainActivity";
    static final String ATTENDANCE_SERVICE =
            "com.tencent.wework.foundation.logic.AttendanceService";
    static final String ATTENDANCE_PACKAGE_PREFIX =
            "com.tencent.wework.enterprise.attendance.";
    static final String CUSTOM_CAMERA_X_ACTIVITY =
            "com.tencent.wework.msg.controller.camerax.CustomCameraXActivity";
    static final String MESSAGE_API_IMPL =
            "com.tencent.wework.msg.temp.MsgApiImpl";
    static final String TENCENT_LOCATION_MANAGER =
            "com.tencent.map.geolocation.sapp.TencentLocationManager";
    static final String TENCENT_LOCATION =
            "com.tencent.map.geolocation.sapp.TencentLocation";
    static final String TENCENT_LOCATION_LISTENER =
            "com.tencent.map.geolocation.sapp.TencentLocationListener";

    private DiscoveryRules() {
    }

    static boolean shape(
            MethodData method,
            String returnType,
            Boolean isStatic,
            String... parameterTypes) {
        if (!returnType.equals(method.getReturnTypeName())) {
            return false;
        }
        if (isStatic != null && Modifier.isStatic(method.getModifiers()) != isStatic) {
            return false;
        }
        List<String> actual = method.getParamTypeNames();
        if (actual.size() != parameterTypes.length) {
            return false;
        }
        for (int i = 0; i < parameterTypes.length; i++) {
            if (parameterTypes[i] != null && !parameterTypes[i].equals(actual.get(i))) {
                return false;
            }
        }
        return true;
    }

    static boolean reflectionShape(
            Method method,
            String returnType,
            Boolean isStatic,
            String... parameterTypes) {
        if (!returnType.equals(method.getReturnType().getTypeName())) {
            return false;
        }
        if (isStatic != null && Modifier.isStatic(method.getModifiers()) != isStatic) {
            return false;
        }
        Class<?>[] actual = method.getParameterTypes();
        if (actual.length != parameterTypes.length) {
            return false;
        }
        for (int i = 0; i < parameterTypes.length; i++) {
            if (parameterTypes[i] != null
                    && !parameterTypes[i].equals(actual[i].getTypeName())) {
                return false;
            }
        }
        return true;
    }

    static boolean invokes(MethodData method, Predicate<MethodData> predicate) {
        for (MethodData invoked : method.getInvokes()) {
            if (predicate.test(invoked)) {
                return true;
            }
        }
        return false;
    }

    static MethodData firstInvoke(MethodData method, Predicate<MethodData> predicate) {
        for (MethodData invoked : method.getInvokes()) {
            if (predicate.test(invoked)) {
                return invoked;
            }
        }
        return null;
    }

    static boolean invokesDescriptor(MethodData method, String descriptor) {
        return invokes(method, invoked -> descriptor.equals(invoked.getDescriptor()));
    }

    static boolean hasInterface(ClassData owner, String interfaceName) {
        for (ClassData item : owner.getInterfaces()) {
            if (interfaceName.equals(item.getName())) {
                return true;
            }
        }
        return false;
    }

    static boolean hasInterface(Class<?> owner, String interfaceName) {
        Set<Class<?>> visited = new HashSet<>();
        for (Class<?> cursor = owner; cursor != null; cursor = cursor.getSuperclass()) {
            if (hasInterfaceRecursive(cursor, interfaceName, visited)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasInterfaceRecursive(
            Class<?> owner,
            String interfaceName,
            Set<Class<?>> visited) {
        for (Class<?> item : owner.getInterfaces()) {
            if (!visited.add(item)) {
                continue;
            }
            if (interfaceName.equals(item.getTypeName())
                    || hasInterfaceRecursive(item, interfaceName, visited)) {
                return true;
            }
        }
        return false;
    }

    static int countFieldTypes(ClassData owner, String typeName) {
        int count = 0;
        for (FieldData field : owner.getFields()) {
            if (typeName.equals(field.getTypeName())) {
                count++;
            }
        }
        return count;
    }

    static int countFieldTypes(Class<?> owner, String typeName) {
        int count = 0;
        for (Field field : owner.getDeclaredFields()) {
            if (typeName.equals(field.getType().getTypeName())) {
                count++;
            }
        }
        return count;
    }

    static boolean usesField(MethodData method, String owner, String type) {
        for (UsingFieldData fieldUse : method.getUsingFields()) {
            FieldData field = fieldUse.getField();
            if (owner.equals(field.getClassName()) && type.equals(field.getTypeName())) {
                return true;
            }
        }
        return false;
    }

    static boolean usesIntField(MethodData method) {
        for (UsingFieldData fieldUse : method.getUsingFields()) {
            FieldData field = fieldUse.getField();
            if ("int".equals(field.getTypeName())) {
                return true;
            }
        }
        return false;
    }

    static long countInvokes(MethodData method, Predicate<MethodData> predicate) {
        return method.getInvokes().stream().filter(predicate).count();
    }

    static boolean allSameOwner(Collection<ResolvedMethod> methods) {
        String owner = null;
        for (ResolvedMethod method : methods) {
            if (owner == null) {
                owner = method.className();
            } else if (!owner.equals(method.className())) {
                return false;
            }
        }
        return true;
    }

    static boolean hasMethodNamedInHierarchy(
            Class<?> owner,
            String name,
            Class<?> returnType,
            Class<?>... parameters) {
        for (Class<?> cursor = owner; cursor != null; cursor = cursor.getSuperclass()) {
            try {
                Method method = cursor.getDeclaredMethod(name, parameters);
                return returnType.equals(method.getReturnType());
            } catch (NoSuchMethodException ignored) {
                // Continue up the hierarchy.
            }
        }
        return false;
    }

    static boolean parametersContain(MethodData method, String typeName) {
        return method.getParamTypeNames().contains(typeName);
    }

    static boolean parametersEqual(MethodData method, String... types) {
        return method.getParamTypeNames().equals(Arrays.asList(types));
    }
}
