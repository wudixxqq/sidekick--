package io.github.lqb9.sidekicktool.hook;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.FileInputStream;
import java.io.InputStream;
import java.util.LinkedHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;

final class PhotoReplacementHook {
    private PhotoReplacementHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            Context context,
            SharedPreferences preferences) {
        XposedInterface.Hooker hooker = chain -> {
            if (!PreferenceChecks.enabled(
                    preferences, FeaturePreferences.KEY_REPLACE_PHOTO)) {
                return chain.proceed();
            }
            Bitmap replacement;
            try (InputStream stream = new FileInputStream(
                    HookProcessStorage.photoFile(context))) {
                if (stream == null) {
                    return chain.proceed();
                }
                replacement = BitmapFactory.decodeStream(stream);
                if (replacement == null) {
                    return chain.proceed();
                }
            } catch (Exception error) {
                return chain.proceed();
            }
            Object[] arguments = chain.getArgs().toArray();
            if (arguments.length != 2 || !(arguments[0] instanceof Bitmap)) {
                replacement.recycle();
                return chain.proceed();
            }
            arguments[0] = replacement;
            return chain.proceed(arguments);
        };
        LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
        hookers.put("pipeline", hooker);
        return HookTransaction.install(module, feature, classLoader, hookers);
    }
}
