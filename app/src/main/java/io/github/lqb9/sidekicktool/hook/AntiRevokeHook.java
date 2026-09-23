package io.github.lqb9.sidekicktool.hook;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RelativeLayout;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;

final class AntiRevokeHook {
    // The badge lives in the target's own view tree, where a tag is readable through
    // View#getTag. Keep it free of any module identity for the same reason the on-disk
    // names are generic.
    private static final String BADGE_TAG = "app.revoke.badge";
    private static final String PB_MESSAGE =
            "com.tencent.wework.foundation.model.pb.WwMessage$Message";

    private AntiRevokeHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            SharedPreferences preferences) {
        try {
            Method modelFlagGetter = feature.method("model_flag_getter").load(classLoader);
            modelFlagGetter.setAccessible(true);
            XposedInterface.Hooker predicate = chain -> {
                if (PreferenceChecks.enabled(
                        preferences, FeaturePreferences.KEY_ANTI_REVOKE)) {
                    return Boolean.FALSE;
                }
                return chain.proceed();
            };
            LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
            hookers.put("message_predicate", predicate);
            hookers.put("protobuf_predicate", predicate);
            hookers.put("instance_predicate", predicate);
            hookers.put("badge_binder", chain -> {
                Object result = chain.proceed();
                Object receiver = chain.getThisObject();
                Object message = chain.getArgs().size() > 1 ? chain.getArg(1) : null;
                if (receiver instanceof ViewGroup) {
                    ViewGroup item = (ViewGroup) receiver;
                    item.post(() -> updateBadge(
                            item, message, modelFlagGetter, preferences));
                }
                return result;
            });
            return HookTransaction.install(module, feature, classLoader, hookers);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            return new HookInstallResult(
                    feature.featureId(),
                    4,
                    List.of(),
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    private static void updateBadge(
            ViewGroup item,
            Object message,
            Method modelFlagGetter,
            SharedPreferences preferences) {
        View existing = item.findViewWithTag(BADGE_TAG);
        if (existing != null) {
            item.removeView(existing);
        }
        if (!PreferenceChecks.enabled(preferences, FeaturePreferences.KEY_ANTI_REVOKE)
                || !isRevoked(message, modelFlagGetter)) {
            return;
        }

        float density = item.getResources().getDisplayMetrics().density;
        TextView badge = new TextView(item.getContext());
        badge.setTag(BADGE_TAG);
        badge.setText("已撤回");
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(11);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(density, 6), dp(density, 2), dp(density, 6), dp(density, 2));
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.rgb(255, 140, 0));
        background.setCornerRadius(8.0f * density);
        badge.setBackground(background);

        if (item instanceof RelativeLayout) {
            RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            params.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            params.addRule(RelativeLayout.ALIGN_PARENT_END);
            params.setMargins(0, dp(density, 6), dp(density, 6), 0);
            item.addView(badge, params);
        } else {
            item.addView(badge, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private static boolean isRevoked(Object message, Method modelFlagGetter) {
        if (message == null) {
            return false;
        }
        Object protobuf = invokeGetInfo(message);
        if (protobuf == null) {
            protobuf = findProtobufField(message);
        }
        if (protobuf != null) {
            try {
                Field flag = protobuf.getClass().getField("flag");
                Object value = flag.get(protobuf);
                if (value instanceof Number
                        && ((((Number) value).intValue() & 32) != 0)) {
                    return true;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Fall back to the semantically discovered model getter.
            }
        }
        try {
            Object value = modelFlagGetter.invoke(message);
            return value instanceof Number
                    && ((((Number) value).intValue() & 32) != 0);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    private static Object invokeGetInfo(Object message) {
        for (Class<?> cursor = message.getClass(); cursor != null; cursor = cursor.getSuperclass()) {
            try {
                Method method = cursor.getDeclaredMethod("getInfo");
                if (method.getParameterCount() == 0
                        && PB_MESSAGE.equals(method.getReturnType().getName())) {
                    method.setAccessible(true);
                    return method.invoke(message);
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Continue through the message hierarchy.
            }
        }
        return null;
    }

    private static Object findProtobufField(Object message) {
        for (Class<?> cursor = message.getClass(); cursor != null; cursor = cursor.getSuperclass()) {
            for (Field field : cursor.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())
                        || !PB_MESSAGE.equals(field.getType().getName())) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    return field.get(message);
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private static int dp(float density, int value) {
        return Math.round(density * value);
    }
}
