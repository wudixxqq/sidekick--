package io.github.lqb9.worktune.hook;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import java.lang.reflect.Method;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.worktune.FeaturePreferences;
import io.github.lqb9.worktune.LocationProfile;
import io.github.lqb9.worktune.LocalBridgeContract;
import io.github.lqb9.worktune.resolver.ResolvedFeature;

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
        button.setOnLongClickListener(view -> {
            if (!menuEnabled(preferences)) {
                return false;
            }
            QuickSettingsDialog.show(view.getContext(), preferences);
            return true;
        });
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
            Toast.makeText(
                    activity,
                    result.accepted()
                            ? result.message("地图位置")
                            : "选点有效，但" + result.message("地图位置"),
                    result.persisted() ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
        } catch (RuntimeException error) {
            Toast.makeText(activity, "未获取到有效选点结果", Toast.LENGTH_LONG).show();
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
        try (InputStream input = activity.getContentResolver().openInputStream(source);
             OutputStream output = activity.getContentResolver().openOutputStream(
                     LocalBridgeContract.photoImportUri(), "w")) {
            if (input == null || output == null) {
                throw new IllegalStateException("图片流不可用");
            }
            byte[] buffer = new byte[128 * 1024];
            long total = 0L;
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > 25L * 1024L * 1024L) {
                    throw new IllegalArgumentException("图片不能超过 25 MiB");
                }
                output.write(buffer, 0, read);
            }
        } catch (Exception error) {
            Toast.makeText(activity, "照片导入失败：" + error.getMessage(), Toast.LENGTH_LONG)
                    .show();
            return;
        }
        try {
            Bundle result = activity.getContentResolver().call(
                    LocalBridgeContract.bridgeUri(),
                    LocalBridgeContract.METHOD_COMMIT_PHOTO_IMPORT,
                    null,
                    Bundle.EMPTY);
            boolean saved = result != null && result.getBoolean("saved", false);
            Toast.makeText(
                    activity,
                    saved ? "替换照片已保存" : "替换照片保存失败",
                    saved ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
        } catch (RuntimeException error) {
            Toast.makeText(activity, "照片校验失败", Toast.LENGTH_LONG).show();
        }
    }
}
