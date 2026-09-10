package io.github.lqb9.worktune.hook;

import android.content.SharedPreferences;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.worktune.FeaturePreferences;

final class ReadReceiptHook {
    private ReadReceiptHook() {
    }

    static void install(
            XposedModule module,
            Method method,
            SharedPreferences preferences) {
        module.hook(method)
                .setId("worktune.read-receipt.guard")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    if (isEnabled(preferences)) {
                        return Boolean.FALSE;
                    }
                    return chain.proceed();
                });
    }

    private static boolean isEnabled(SharedPreferences preferences) {
        if (preferences == null) {
            return false;
        }
        try {
            return preferences.getBoolean(
                    FeaturePreferences.KEY_HIDE_READ_RECEIPT,
                    false);
        } catch (RuntimeException ignored) {
            return false;
        }
    }
}
