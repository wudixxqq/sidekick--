package io.github.lqb9.sidekicktool.hook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.LocationProfile;
import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;

final class QuickMenuHook {
    private static final int RIGHT_BUTTON_ID = 8;

    private QuickMenuHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            SharedPreferences preferences) {
        try {
            Method buttonLookup = feature.method("button_lookup").load(classLoader);
            XposedInterface.Hooker attach = chain -> {
                Object result = chain.proceed();
                Object receiver = chain.getThisObject();
                if (receiver instanceof ViewGroup) {
                    ViewGroup topBar = (ViewGroup) receiver;
                    topBar.post(() -> attachToRightButton(
                            topBar, buttonLookup, preferences));
                }
                return result;
            };
            XposedInterface.Hooker activityResult = chain -> {
                Object request = chain.getArg(0);
                if (!(request instanceof Number)) {
                    return chain.proceed();
                }
                int requestCode = ((Number) request).intValue();
                if (requestCode == QuickSettingsDialog.REQUEST_NATIVE_LOCATION) {
                    handleNativeLocationResult(
                            chain.getThisObject(), chain.getArg(1), chain.getArg(2), preferences);
                    return null;
                }
                if (requestCode == QuickSettingsDialog.REQUEST_PHOTO_IMPORT) {
                    handlePhotoResult(
                            chain.getThisObject(), chain.getArg(1), chain.getArg(2));
                    return null;
                }
                return chain.proceed();
            };

            LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
            hookers.put("finish_inflate", attach);
            for (int index = 0; index < 7; index++) {
                hookers.put("set_button_" + index, attach);
            }
            hookers.put("activity_result", activityResult);
            return HookTransaction.install(module, feature, classLoader, hookers);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            return new HookInstallResult(
                    feature.featureId(),
                    9,
                    List.of(),
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    private static void attachToRightButton(
            ViewGroup topBar,
            Method lookup,
            SharedPreferences preferences) {
        View button = null;
        try {
            Object resolved = lookup.invoke(topBar, RIGHT_BUTTON_ID);
            if (resolved instanceof View) {
                button = (View) resolved;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Use visual hierarchy semantics below.
        }
        if (button == null) {
            button = rightmostInteractiveChild(topBar);
        }
        if (button == null) {
            return;
        }
        // Chain rather than replace: while the module menu is switched off the button
        // must keep whatever long-press behaviour the host installed, otherwise the
        // module silently removes a feature the target shipped with.
        View.OnLongClickListener previous = previousLongClickListener(button);
        button.setOnLongClickListener(view -> {
            if (menuEnabled(preferences)) {
                RuntimeTally.hit(FeatureCatalog.QUICK_MENU);
                QuickSettingsDialog.show(view.getContext(), preferences);
                return true;
            }
            return previous != null && previous.onLongClick(view);
        });
    }

    /**
     * The host's own long-click listener, read out of the private listener holder.
     *
     * <p>{@link View} exposes no getter for it — the listener lives in
     * {@code View.mListenerInfo.mOnLongClickListener} — so this is best effort and
     * answers null when the platform does not hand it over. A null answer costs the
     * host's long-press only while this module's menu is switched off; replacing the
     * listener unconditionally, which is what this code used to do, cost it always.</p>
     */
    private static View.OnLongClickListener previousLongClickListener(View view) {
        try {
            Field infoField = View.class.getDeclaredField("mListenerInfo");
            infoField.setAccessible(true);
            Object info = infoField.get(view);
            if (info == null) {
                return null;
            }
            Field listenerField =
                    info.getClass().getDeclaredField("mOnLongClickListener");
            listenerField.setAccessible(true);
            Object listener = listenerField.get(info);
            return listener instanceof View.OnLongClickListener
                    ? (View.OnLongClickListener) listener
                    : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            return null;
        }
    }

    private static boolean menuEnabled(SharedPreferences preferences) {
        if (preferences == null) {
            return false;
        }
        try {
            return preferences.getBoolean(FeaturePreferences.KEY_QUICK_MENU, true);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static View rightmostInteractiveChild(ViewGroup root) {
        List<View> candidates = new ArrayList<>();
        collectCandidates(root, candidates);
        return candidates.stream()
                .max(Comparator.comparingInt(QuickMenuHook::screenRight))
                .orElse(null);
    }

    private static void collectCandidates(ViewGroup parent, List<View> candidates) {
        for (int index = 0; index < parent.getChildCount(); index++) {
            View child = parent.getChildAt(index);
            if (child.getVisibility() != View.VISIBLE || !child.isEnabled()) {
                continue;
            }
            if (child.isClickable() || child.isLongClickable()) {
                candidates.add(child);
            }
            if (child instanceof ViewGroup) {
                collectCandidates((ViewGroup) child, candidates);
            }
        }
    }

    private static int screenRight(View view) {
        int[] location = new int[2];
        try {
            view.getLocationOnScreen(location);
            return location[0] + view.getWidth();
        } catch (RuntimeException ignored) {
            return view.getRight();
        }
    }

    private static void handleNativeLocationResult(
            Object receiver,
            Object resultCode,
            Object data,
            SharedPreferences preferences) {
        if (!(receiver instanceof Activity)
                || !(resultCode instanceof Number)
                || ((Number) resultCode).intValue() != Activity.RESULT_OK
                || !(data instanceof Intent)
                || preferences == null) {
            return;
        }
        Activity activity = (Activity) receiver;
        Intent intent = (Intent) data;
        try {
            double latitude = intent.getDoubleExtra("attendance_latitude", Double.NaN);
            double longitude = intent.getDoubleExtra("attendance_longitude", Double.NaN);
            LocationProfile profile = new LocationProfile(
                    latitude,
                    longitude,
                    intent.getStringExtra("attendance_name"),
                    intent.getStringExtra("attendance_address"));
            Bundle values = new Bundle();
            values.putString(FeaturePreferences.KEY_LATITUDE,
                    Double.toString(profile.latitude()));
            values.putString(FeaturePreferences.KEY_LONGITUDE,
                    Double.toString(profile.longitude()));
            values.putString(FeaturePreferences.KEY_PLACE_NAME, profile.name());
            values.putString(FeaturePreferences.KEY_PLACE_ADDRESS, profile.address());
            values.putBoolean(
                    FeaturePreferences.KEY_LOCATION_SPOOF,
                    PreferenceChecks.enabled(
                            preferences, FeaturePreferences.KEY_LOCATION_SPOOF));
            RemoteSettingsBridge.UpdateResult result = RemoteSettingsBridge.update(
                    activity, preferences, values, true, false);
            QuickSettingsDialog.refreshLocationFromStorage();
            String message = result.accepted()
                    ? result.message("地图位置")
                    : "选点有效，但" + result.message("地图位置");
            if (result.persisted()) {
                Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
            } else {
                showMessage(activity, "地图位置未持久化", message);
            }
        } catch (RuntimeException error) {
            showMessage(
                    activity,
                    "未获取到有效选点结果",
                    describe(error));
        }
    }

    private static void handlePhotoResult(Object receiver, Object resultCode, Object data) {
        if (!(receiver instanceof Activity)
                || !(resultCode instanceof Number)
                || ((Number) resultCode).intValue() != Activity.RESULT_OK
                || !(data instanceof Intent)) {
            return;
        }
        Activity activity = (Activity) receiver;
        Uri source = ((Intent) data).getData();
        if (source == null) {
            return;
        }
        try {
            HookProcessStorage.importPhoto(activity, source);
        } catch (Exception error) {
            showMessage(activity, "照片导入失败", describe(error));
            return;
        }
        QuickSettingsDialog.refreshPhotoFromStorage();
        Toast.makeText(activity, "替换照片已保存", Toast.LENGTH_SHORT).show();
    }

    private static void showMessage(Activity activity, String title, String message) {
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("知道了", null)
                .show();
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
    }
}
