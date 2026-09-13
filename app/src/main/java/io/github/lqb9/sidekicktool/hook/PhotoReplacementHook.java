package io.github.lqb9.sidekicktool.hook;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Parcelable;
import android.provider.MediaStore;

import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;
import io.github.lqb9.sidekicktool.resolver.ResolvedMethod;

final class PhotoReplacementHook {
    private static final int MAX_CHOOSER_DEPTH = 4;
    private static final Map<Activity, Map<Integer, PendingCameraOutput>> PENDING_CAMERA_OUTPUTS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Class<?>, XposedInterface.HookHandle> DYNAMIC_RESULT_HOOKS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private PhotoReplacementHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            Context context,
            SharedPreferences preferences) {
        cleanupRememberedTemporaryMedia(context, null);
        XposedInterface.Hooker pipelineHooker = chain -> {
            PhotoReplacementTelemetry.watermarkInvocation();
            if (!PreferenceChecks.enabled(
                    preferences, FeaturePreferences.KEY_REPLACE_PHOTO)) {
                PhotoReplacementTelemetry.disabled();
                return chain.proceed();
            }
            Object[] arguments = chain.getArgs().toArray();
            if (arguments.length != 2 || !(arguments[0] instanceof Bitmap)) {
                PhotoReplacementTelemetry.invalidArguments();
                return chain.proceed();
            }
            File photo = HookProcessStorage.photoFile(context);
            if (!photo.isFile() || photo.length() <= 0L) {
                PhotoReplacementTelemetry.missingPhoto();
                return chain.proceed();
            }
            Bitmap original = (Bitmap) arguments[0];
            Bitmap replacement;
            try {
                replacement = decodeReplacement(photo, original);
            } catch (RuntimeException | OutOfMemoryError error) {
                PhotoReplacementTelemetry.decodeFailure(error);
                return chain.proceed();
            }
            if (replacement == null) {
                PhotoReplacementTelemetry.decodeFailure(
                        new IllegalStateException("BitmapFactory returned null"));
                return chain.proceed();
            }
            arguments[0] = replacement;
            PhotoReplacementTelemetry.replacementApplied(original, replacement);
            try {
                return chain.proceed(arguments);
            } catch (Throwable error) {
                PhotoReplacementTelemetry.proceedFailure(error);
                throw error;
            }
        };
        XposedInterface.Hooker uploadPathHooker = chain -> {
            PhotoReplacementTelemetry.uploadInvocation();
            if (!PreferenceChecks.enabled(
                    preferences, FeaturePreferences.KEY_REPLACE_PHOTO)) {
                PhotoReplacementTelemetry.disabled();
                return chain.proceed();
            }
            Object[] arguments = chain.getArgs().toArray();
            if (arguments.length != 2
                    || !(arguments[0] instanceof String)
                    || ((String) arguments[0]).isBlank()) {
                PhotoReplacementTelemetry.invalidArguments();
                return chain.proceed();
            }
            if (!HookProcessStorage.hasPhoto(context)) {
                PhotoReplacementTelemetry.missingPhoto();
                return chain.proceed();
            }
            try {
                long bytes = HookProcessStorage.replaceTargetPhoto(
                        context, (String) arguments[0]);
                PhotoReplacementTelemetry.fileReplacementApplied(bytes);
            } catch (Exception | LinkageError error) {
                PhotoReplacementTelemetry.fileReplacementFailure(error);
                return chain.proceed();
            }
            try {
                return chain.proceed();
            } catch (Throwable error) {
                PhotoReplacementTelemetry.proceedFailure(error);
                throw error;
            }
        };
        XposedInterface.Hooker cameraCaptureHooker = chain -> {
            PhotoReplacementTelemetry.cameraCaptureInvocation();
            if (!PreferenceChecks.enabled(
                    preferences, FeaturePreferences.KEY_REPLACE_PHOTO)) {
                PhotoReplacementTelemetry.disabled();
                return chain.proceed();
            }
            Object[] arguments = chain.getArgs().toArray();
            if (arguments.length != 3
                    || !(arguments[0] instanceof Bitmap)
                    || !(arguments[1] instanceof String)
                    || ((String) arguments[1]).isBlank()
                    || !(arguments[2] instanceof Number)) {
                PhotoReplacementTelemetry.invalidArguments();
                return chain.proceed();
            }
            File photo = HookProcessStorage.photoFile(context);
            if (!photo.isFile() || photo.length() <= 0L) {
                PhotoReplacementTelemetry.missingPhoto();
                return chain.proceed();
            }
            Bitmap original = (Bitmap) arguments[0];
            Bitmap replacement;
            try {
                replacement = decodeReplacement(photo, original);
            } catch (RuntimeException | OutOfMemoryError error) {
                PhotoReplacementTelemetry.decodeFailure(error);
                return chain.proceed();
            }
            if (replacement == null) {
                PhotoReplacementTelemetry.decodeFailure(
                        new IllegalStateException("BitmapFactory returned null"));
                return chain.proceed();
            }
            try {
                long bytes = HookProcessStorage.replaceTargetPhoto(
                        context, (String) arguments[1]);
                arguments[0] = replacement;
                PhotoReplacementTelemetry.cameraCaptureReplacementApplied(
                        original, replacement, bytes);
            } catch (Exception | LinkageError error) {
                PhotoReplacementTelemetry.cameraCaptureReplacementFailure(error);
                return chain.proceed();
            }
            try {
                return chain.proceed(arguments);
            } catch (Throwable error) {
                PhotoReplacementTelemetry.proceedFailure(error);
                throw error;
            }
        };
        XposedInterface.Hooker cameraResultHooker = chain -> {
            PhotoReplacementTelemetry.cameraResultInvocation();
            Object result;
            try {
                result = chain.proceed();
            } catch (Throwable error) {
                PhotoReplacementTelemetry.proceedFailure(error);
                throw error;
            }
            if (!PreferenceChecks.enabled(
                    preferences, FeaturePreferences.KEY_REPLACE_PHOTO)) {
                PhotoReplacementTelemetry.disabled();
                return result;
            }
            if (!(result instanceof String) || ((String) result).isBlank()) {
                PhotoReplacementTelemetry.invalidArguments();
                return result;
            }
            if (!HookProcessStorage.hasPhoto(context)) {
                PhotoReplacementTelemetry.missingPhoto();
                return result;
            }
            try {
                long bytes = HookProcessStorage.replaceTargetPhoto(
                        context, (String) result);
                PhotoReplacementTelemetry.cameraResultReplacementApplied(bytes);
            } catch (Exception | LinkageError error) {
                PhotoReplacementTelemetry.cameraResultReplacementFailure(error);
            }
            return result;
        };
        XposedInterface.Hooker platformCameraStartHooker = chain -> {
            Object receiver = chain.getThisObject();
            Object[] arguments = chain.getArgs().toArray();
            if (receiver instanceof Activity
                    && arguments.length >= 2
                    && arguments[0] instanceof Intent
                    && arguments[1] instanceof Number) {
                Activity activity = (Activity) receiver;
                Intent launchIntent = (Intent) arguments[0];
                int requestCode = ((Number) arguments[1]).intValue();
                Uri observedOutput = cameraOutput(launchIntent);
                if (observedOutput != null) {
                    PhotoReplacementTelemetry.platformCameraIntent(observedOutput);
                    if (!PreferenceChecks.enabled(
                            preferences, FeaturePreferences.KEY_REPLACE_PHOTO)) {
                        PhotoReplacementTelemetry.disabled();
                    } else if (!HookProcessStorage.hasPhoto(context)) {
                        PhotoReplacementTelemetry.missingPhoto();
                    } else {
                        PendingCameraOutput remembered = rememberedCameraOutput(
                                activity, requestCode, observedOutput);
                        if (remembered == null) {
                            cleanupRememberedTemporaryMedia(context, observedOutput);
                            retainTemporaryCameraMedia(context, observedOutput);
                            PendingCameraOutput prepared = prepareCameraOutput(
                                    context,
                                    classLoader,
                                    launchIntent,
                                    observedOutput);
                            rememberCameraOutput(activity, requestCode, prepared);
                            ensureDynamicActivityResultHook(
                                    module,
                                    activity,
                                    context,
                                    preferences);
                        }
                    }
                }
            }
            return chain.proceed();
        };
        XposedInterface.Hooker platformActivityResultHooker = chain -> {
            CompletedCameraOutput completed = handleActivityResult(
                    chain.getThisObject(),
                    chain.getArgs().toArray(),
                    context,
                    preferences);
            try {
                return chain.proceed();
            } finally {
                finishCameraOutput(context, completed);
            }
        };
        XposedInterface.Hooker platformResumeHooker = chain -> {
            List<CompletedCameraOutput> completedOutputs = new ArrayList<>();
            Object receiver = chain.getThisObject();
            if (receiver instanceof Activity) {
                List<PendingCameraOutput> ready = takeReadyCameraOutputs(
                        (Activity) receiver, context);
                for (PendingCameraOutput output : ready) {
                    PhotoReplacementTelemetry.platformResumeCheck();
                    completedOutputs.add(completeCameraOutput(
                            context, preferences, output, "resume"));
                }
            }
            try {
                return chain.proceed();
            } finally {
                for (CompletedCameraOutput completed : completedOutputs) {
                    finishCameraOutput(context, completed);
                }
            }
        };
        LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
        if (feature.methods().containsKey("camera_capture")) {
            hookers.put("camera_capture", cameraCaptureHooker);
        }
        if (feature.methods().containsKey("camera_result")) {
            hookers.put("camera_result", cameraResultHooker);
        }
        if (feature.methods().containsKey("pipeline")) {
            hookers.put("pipeline", pipelineHooker);
        }
        if (feature.methods().containsKey("upload_path")) {
            hookers.put("upload_path", uploadPathHooker);
        }
        if (feature.methods().containsKey("platform_camera_start_2")) {
            hookers.put("platform_camera_start_2", platformCameraStartHooker);
        }
        if (feature.methods().containsKey("platform_camera_start_3")) {
            hookers.put("platform_camera_start_3", platformCameraStartHooker);
        }
        if (feature.methods().containsKey("platform_activity_result")) {
            hookers.put("platform_activity_result", platformActivityResultHooker);
        }
        if (feature.methods().containsKey("platform_activity_resume")) {
            hookers.put("platform_activity_resume", platformResumeHooker);
        }
        return HookTransaction.install(module, feature, classLoader, hookers);
    }

    private static void ensureDynamicActivityResultHook(
            XposedModule module,
            Activity activity,
            Context context,
            SharedPreferences preferences) {
        Method callback = findActivityResultOverride(activity.getClass());
        if (callback == null) {
            return;
        }
        Class<?> owner = callback.getDeclaringClass();
        synchronized (DYNAMIC_RESULT_HOOKS) {
            if (DYNAMIC_RESULT_HOOKS.containsKey(owner)) {
                return;
            }
            try {
                callback.setAccessible(true);
                XposedInterface.HookHandle handle = module.hook(callback)
                        .setId("sidekick-tool.photo_replacement.dynamic_activity_result."
                                + Integer.toHexString(callback.toGenericString().hashCode()))
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            PhotoReplacementTelemetry.dynamicResultInvocation();
                            CompletedCameraOutput completed = handleActivityResult(
                                    chain.getThisObject(),
                                    chain.getArgs().toArray(),
                                    context,
                                    preferences);
                            try {
                                return chain.proceed();
                            } finally {
                                finishCameraOutput(context, completed);
                            }
                        });
                if (!callback.equals(handle.getExecutable())) {
                    handle.unhook();
                    throw new IllegalStateException(
                            "framework returned a mismatched dynamic result hook");
                }
                DYNAMIC_RESULT_HOOKS.put(owner, handle);
                PhotoReplacementTelemetry.dynamicResultHookInstalled(
                        ResolvedMethod.from(callback).descriptor());
            } catch (Throwable error) {
                PhotoReplacementTelemetry.dynamicResultHookFailure(error);
            }
        }
    }

    private static Method findActivityResultOverride(Class<?> activityClass) {
        for (Class<?> cursor = activityClass;
             cursor != null && !Activity.class.equals(cursor);
             cursor = cursor.getSuperclass()) {
            try {
                return cursor.getDeclaredMethod(
                        "onActivityResult", int.class, int.class, Intent.class);
            } catch (NoSuchMethodException ignored) {
                // Continue until the first app-defined callback boundary is found.
            } catch (RuntimeException | LinkageError error) {
                PhotoReplacementTelemetry.dynamicResultHookFailure(error);
                return null;
            }
        }
        return null;
    }

    private static CompletedCameraOutput handleActivityResult(
            Object receiver,
            Object[] arguments,
            Context context,
            SharedPreferences preferences) {
        if (!(receiver instanceof Activity)
                || arguments.length != 3
                || !(arguments[0] instanceof Number)
                || !(arguments[1] instanceof Number)) {
            return null;
        }
        int requestCode = ((Number) arguments[0]).intValue();
        PendingCameraOutput output = takeCameraOutput((Activity) receiver, requestCode);
        if (output == null) {
            return null;
        }
        PhotoReplacementTelemetry.platformActivityResult();
        int resultCode = ((Number) arguments[1]).intValue();
        Intent result = arguments[2] instanceof Intent
                ? (Intent) arguments[2]
                : null;
        if (resultCode == Activity.RESULT_OK
                && (HookProcessStorage.targetPhotoHasBytes(context, output.captureOutput)
                || !containsPickedContent(result))) {
            return completeCameraOutput(context, preferences, output, "result");
        }
        return new CompletedCameraOutput(output, false);
    }

    private static CompletedCameraOutput completeCameraOutput(
            Context context,
            SharedPreferences preferences,
            PendingCameraOutput output,
            String boundary) {
        if (replacePlatformCameraOutput(
                context, preferences, output.uploadOutput, boundary)) {
            return new CompletedCameraOutput(output, true);
        }
        if (!output.redirected()) {
            return new CompletedCameraOutput(output, true);
        }
        try {
            long bytes = HookProcessStorage.copyPrivateCameraCapture(
                    context, output.privateCaptureFile, output.uploadOutput);
            PhotoReplacementTelemetry.platformCameraRedirectFallbackApplied(bytes);
            return new CompletedCameraOutput(output, true);
        } catch (Exception | LinkageError error) {
            PhotoReplacementTelemetry.platformCameraRedirectFallbackFailure(error);
            return new CompletedCameraOutput(
                    output,
                    HookProcessStorage.targetPhotoHasBytes(context, output.uploadOutput));
        }
    }

    private static boolean replacePlatformCameraOutput(
            Context context,
            SharedPreferences preferences,
            Uri output,
            String boundary) {
        if (!PreferenceChecks.enabled(
                preferences, FeaturePreferences.KEY_REPLACE_PHOTO)) {
            PhotoReplacementTelemetry.disabled();
            return false;
        }
        if (!HookProcessStorage.hasPhoto(context)) {
            PhotoReplacementTelemetry.missingPhoto();
            return false;
        }
        try {
            long bytes = HookProcessStorage.replaceTargetPhoto(context, output);
            PhotoReplacementTelemetry.platformCameraReplacementApplied(bytes, boundary);
            return true;
        } catch (Exception | LinkageError error) {
            PhotoReplacementTelemetry.platformCameraReplacementFailure(error, boundary);
            return false;
        }
    }

    private static PendingCameraOutput prepareCameraOutput(
            Context context,
            ClassLoader classLoader,
            Intent launchIntent,
            Uri uploadOutput) {
        File privateCapture = null;
        try {
            privateCapture = HookProcessStorage.createPrivateCameraCapture(context);
            Uri captureOutput = privateCaptureUri(context, classLoader, privateCapture);
            if (!redirectCameraOutputs(launchIntent, uploadOutput, captureOutput)) {
                throw new IllegalStateException("未找到可重定向的相机输出 Intent");
            }
            PhotoReplacementTelemetry.platformCameraRedirectApplied(
                    uploadOutput, captureOutput);
            return new PendingCameraOutput(uploadOutput, captureOutput, privateCapture);
        } catch (Exception | LinkageError error) {
            PhotoReplacementTelemetry.platformCameraRedirectFailure(error);
            cleanupPrivateCapture(context, privateCapture);
            return new PendingCameraOutput(uploadOutput, uploadOutput, null);
        }
    }

    private static Uri privateCaptureUri(
            Context context,
            ClassLoader classLoader,
            File privateCapture) throws ReflectiveOperationException {
        Context application = context.getApplicationContext() == null
                ? context
                : context.getApplicationContext();
        String authority = application.getPackageName() + ".fileprovider";
        ProviderInfo provider = application.getPackageManager().resolveContentProvider(
                authority, PackageManager.GET_META_DATA);
        if (provider == null
                || provider.name == null
                || !application.getPackageName().equals(provider.packageName)) {
            throw new IllegalStateException("企业微信 FileProvider 未解析到唯一自有实现");
        }
        Class<?> providerClass = Class.forName(provider.name, false, classLoader);
        Method getUriForFile = providerClass.getMethod(
                "getUriForFile", Context.class, String.class, File.class);
        if (!Modifier.isStatic(getUriForFile.getModifiers())
                || !Uri.class.isAssignableFrom(getUriForFile.getReturnType())) {
            throw new NoSuchMethodException("FileProvider.getUriForFile 签名不匹配");
        }
        Object result;
        try {
            result = getUriForFile.invoke(null, application, authority, privateCapture);
        } catch (ReflectiveOperationException error) {
            Throwable cause = error.getCause();
            throw new IllegalStateException(
                    "企业微信 FileProvider 无法生成私有相机 Uri",
                    cause == null ? error : cause);
        }
        if (!(result instanceof Uri)) {
            throw new IllegalStateException("企业微信 FileProvider 返回了无效 Uri");
        }
        Uri uri = (Uri) result;
        if (!"content".equalsIgnoreCase(uri.getScheme())
                || !authority.equals(uri.getAuthority())) {
            throw new IllegalStateException("企业微信 FileProvider 返回的 Uri 范围无效");
        }
        return uri;
    }

    private static boolean redirectCameraOutputs(
            Intent launchIntent,
            Uri expectedOutput,
            Uri privateOutput) {
        List<CameraIntentState> states = new ArrayList<>();
        collectCameraIntents(
                launchIntent,
                expectedOutput,
                0,
                Collections.newSetFromMap(new IdentityHashMap<>()),
                states);
        if (states.isEmpty()) {
            return false;
        }
        try {
            for (CameraIntentState state : states) {
                state.intent.putExtra(MediaStore.EXTRA_OUTPUT, privateOutput);
                state.intent.addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                state.intent.setClipData(ClipData.newRawUri(
                        "sidekick-tool-camera-output", privateOutput));
            }
            return true;
        } catch (RuntimeException | LinkageError error) {
            for (CameraIntentState state : states) {
                try {
                    state.intent.putExtra(MediaStore.EXTRA_OUTPUT, state.output);
                    state.intent.setFlags(state.flags);
                    state.intent.setClipData(state.clipData);
                } catch (RuntimeException | LinkageError ignored) {
                    // Preserve the first mutation error; the normal camera path remains best effort.
                }
            }
            throw error;
        }
    }

    private static void collectCameraIntents(
            Intent intent,
            Uri expectedOutput,
            int depth,
            Set<Intent> visited,
            List<CameraIntentState> result) {
        if (intent == null || depth > MAX_CHOOSER_DEPTH || !visited.add(intent)) {
            return;
        }
        String action = intent.getAction();
        if (MediaStore.ACTION_IMAGE_CAPTURE.equals(action)
                || MediaStore.ACTION_IMAGE_CAPTURE_SECURE.equals(action)) {
            Parcelable output = intent.getParcelableExtra(MediaStore.EXTRA_OUTPUT);
            if (expectedOutput.equals(output)) {
                result.add(new CameraIntentState(
                        intent, output, intent.getFlags(), intent.getClipData()));
            }
            return;
        }
        if (!Intent.ACTION_CHOOSER.equals(action)) {
            return;
        }
        Parcelable primary = intent.getParcelableExtra(Intent.EXTRA_INTENT);
        if (primary instanceof Intent) {
            collectCameraIntents(
                    (Intent) primary, expectedOutput, depth + 1, visited, result);
        }
        collectCameraIntentsFromArray(
                intent.getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS),
                expectedOutput,
                depth,
                visited,
                result);
        collectCameraIntentsFromArray(
                intent.getParcelableArrayExtra(Intent.EXTRA_ALTERNATE_INTENTS),
                expectedOutput,
                depth,
                visited,
                result);
    }

    private static void collectCameraIntentsFromArray(
            Parcelable[] values,
            Uri expectedOutput,
            int depth,
            Set<Intent> visited,
            List<CameraIntentState> result) {
        if (values == null) {
            return;
        }
        for (Parcelable value : values) {
            if (value instanceof Intent) {
                collectCameraIntents(
                        (Intent) value,
                        expectedOutput,
                        depth + 1,
                        visited,
                        result);
            }
        }
    }

    private static void finishCameraOutput(
            Context context,
            CompletedCameraOutput completed) {
        if (completed == null) {
            return;
        }
        PendingCameraOutput output = completed.output;
        cleanupPrivateCapture(context, output.privateCaptureFile);
        if (completed.keepUploadOutput) {
            retainTemporaryCameraMedia(context, output.uploadOutput);
            return;
        }
        if (!HookProcessStorage.isTemporaryCameraOutput(context, output.uploadOutput)) {
            return;
        }
        try {
            boolean deleted = HookProcessStorage.deleteTemporaryCameraMedia(
                    context, output.uploadOutput);
            if (HookProcessStorage.forgetTemporaryCameraMedia(
                    context, output.uploadOutput)) {
                PhotoReplacementTelemetry.temporaryMediaCleanupComplete(deleted);
            } else {
                PhotoReplacementTelemetry.temporaryMediaCleanupFailure(
                        new IllegalStateException("无法更新临时媒体清理状态"));
            }
        } catch (Exception | LinkageError error) {
            PhotoReplacementTelemetry.temporaryMediaCleanupFailure(error);
        }
    }

    private static void cleanupPrivateCapture(Context context, File privateCapture) {
        if (privateCapture == null) {
            return;
        }
        try {
            boolean removed = HookProcessStorage.deletePrivateCameraCapture(
                    context, privateCapture);
            PhotoReplacementTelemetry.privateCaptureCleanupComplete(removed);
        } catch (Exception | LinkageError error) {
            PhotoReplacementTelemetry.privateCaptureCleanupFailure(error);
        }
    }

    private static void retainTemporaryCameraMedia(Context context, Uri output) {
        if (output == null) {
            return;
        }
        if (!HookProcessStorage.isTemporaryCameraOutput(context, output)) {
            PhotoReplacementTelemetry.temporaryMediaSkipped(output);
            return;
        }
        boolean hidden = false;
        try {
            hidden = HookProcessStorage.hideTemporaryCameraOutput(context, output);
            PhotoReplacementTelemetry.temporaryMediaHidden(hidden);
        } catch (Exception | LinkageError error) {
            PhotoReplacementTelemetry.temporaryMediaHideFailure(error);
        }
        try {
            if (HookProcessStorage.rememberTemporaryCameraMedia(context, output)) {
                PhotoReplacementTelemetry.temporaryMediaRemembered(hidden);
            }
        } catch (Exception | LinkageError error) {
            PhotoReplacementTelemetry.temporaryMediaRememberFailure(error);
        }
    }

    private static void cleanupRememberedTemporaryMedia(Context context, Uri currentOutput) {
        for (Uri remembered : HookProcessStorage.rememberedTemporaryCameraMedia(context)) {
            if (remembered.equals(currentOutput)) {
                continue;
            }
            try {
                boolean deleted = HookProcessStorage.deleteTemporaryCameraMedia(
                        context, remembered);
                if (HookProcessStorage.forgetTemporaryCameraMedia(context, remembered)) {
                    PhotoReplacementTelemetry.temporaryMediaCleanupComplete(deleted);
                } else {
                    PhotoReplacementTelemetry.temporaryMediaCleanupFailure(
                            new IllegalStateException("无法更新临时媒体清理状态"));
                }
            } catch (Exception | LinkageError error) {
                PhotoReplacementTelemetry.temporaryMediaCleanupFailure(error);
            }
        }
    }

    private static Uri cameraOutput(Intent intent) {
        Set<Intent> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        return cameraOutput(intent, 0, visited);
    }

    @SuppressWarnings("deprecation")
    private static Uri cameraOutput(Intent intent, int depth, Set<Intent> visited) {
        if (intent == null || depth > MAX_CHOOSER_DEPTH || !visited.add(intent)) {
            return null;
        }
        String action = intent.getAction();
        if (MediaStore.ACTION_IMAGE_CAPTURE.equals(action)
                || MediaStore.ACTION_IMAGE_CAPTURE_SECURE.equals(action)) {
            Parcelable output = intent.getParcelableExtra(MediaStore.EXTRA_OUTPUT);
            return output instanceof Uri ? (Uri) output : null;
        }
        if (!Intent.ACTION_CHOOSER.equals(action)) {
            return null;
        }

        Parcelable primary = intent.getParcelableExtra(Intent.EXTRA_INTENT);
        if (primary instanceof Intent) {
            Uri output = cameraOutput((Intent) primary, depth + 1, visited);
            if (output != null) {
                return output;
            }
        }
        Uri output = cameraOutputFromArray(
                intent.getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS),
                depth,
                visited);
        if (output != null) {
            return output;
        }
        return cameraOutputFromArray(
                intent.getParcelableArrayExtra(Intent.EXTRA_ALTERNATE_INTENTS),
                depth,
                visited);
    }

    private static Uri cameraOutputFromArray(
            Parcelable[] values,
            int depth,
            Set<Intent> visited) {
        if (values == null) {
            return null;
        }
        for (Parcelable value : values) {
            if (!(value instanceof Intent)) {
                continue;
            }
            Uri output = cameraOutput((Intent) value, depth + 1, visited);
            if (output != null) {
                return output;
            }
        }
        return null;
    }

    private static boolean containsPickedContent(Intent result) {
        return result != null && (result.getData() != null || result.getClipData() != null);
    }

    private static PendingCameraOutput rememberedCameraOutput(
            Activity activity,
            int requestCode,
            Uri observedOutput) {
        synchronized (PENDING_CAMERA_OUTPUTS) {
            Map<Integer, PendingCameraOutput> outputs = PENDING_CAMERA_OUTPUTS.get(activity);
            if (outputs == null) {
                return null;
            }
            PendingCameraOutput output = outputs.get(requestCode);
            return output != null && output.matches(observedOutput) ? output : null;
        }
    }

    private static void rememberCameraOutput(
            Activity activity,
            int requestCode,
            PendingCameraOutput output) {
        synchronized (PENDING_CAMERA_OUTPUTS) {
            PENDING_CAMERA_OUTPUTS
                    .computeIfAbsent(activity, ignored -> new LinkedHashMap<>())
                    .put(requestCode, output);
        }
    }

    private static PendingCameraOutput takeCameraOutput(
            Activity activity,
            int requestCode) {
        synchronized (PENDING_CAMERA_OUTPUTS) {
            Map<Integer, PendingCameraOutput> outputs = PENDING_CAMERA_OUTPUTS.get(activity);
            if (outputs == null) {
                return null;
            }
            PendingCameraOutput output = outputs.remove(requestCode);
            if (outputs.isEmpty()) {
                PENDING_CAMERA_OUTPUTS.remove(activity);
            }
            return output;
        }
    }

    private static List<PendingCameraOutput> takeReadyCameraOutputs(
            Activity activity,
            Context context) {
        synchronized (PENDING_CAMERA_OUTPUTS) {
            Map<Integer, PendingCameraOutput> outputs = PENDING_CAMERA_OUTPUTS.get(activity);
            if (outputs == null || outputs.isEmpty()) {
                return List.of();
            }
            List<PendingCameraOutput> ready = new ArrayList<>();
            outputs.entrySet().removeIf(entry -> {
                if (!HookProcessStorage.targetPhotoHasBytes(
                        context, entry.getValue().captureOutput)) {
                    return false;
                }
                ready.add(entry.getValue());
                return true;
            });
            if (outputs.isEmpty()) {
                PENDING_CAMERA_OUTPUTS.remove(activity);
            }
            return ready;
        }
    }

    private static Bitmap decodeReplacement(File photo, Bitmap original) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(photo.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new IllegalArgumentException("Selected photo has invalid dimensions");
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = calculateSampleSize(
                bounds.outWidth,
                bounds.outHeight,
                safeDimension(original.getWidth()),
                safeDimension(original.getHeight()));
        return BitmapFactory.decodeFile(photo.getAbsolutePath(), options);
    }

    private static int calculateSampleSize(
            int sourceWidth,
            int sourceHeight,
            int originalWidth,
            int originalHeight) {
        int targetWidth = Math.min(4096, Math.max(2048, originalWidth * 2));
        int targetHeight = Math.min(4096, Math.max(2048, originalHeight * 2));
        int sample = 1;
        while (sample < 8
                && ((sourceWidth / sample) > targetWidth
                || (sourceHeight / sample) > targetHeight
                || ((long) sourceWidth * sourceHeight) / (sample * sample) > 20_000_000L)) {
            sample *= 2;
        }
        return sample;
    }

    private static int safeDimension(int value) {
        return Math.max(1, Math.min(value, 4096));
    }

    private static final class PendingCameraOutput {
        private final Uri uploadOutput;
        private final Uri captureOutput;
        private final File privateCaptureFile;

        private PendingCameraOutput(
                Uri uploadOutput,
                Uri captureOutput,
                File privateCaptureFile) {
            this.uploadOutput = uploadOutput;
            this.captureOutput = captureOutput;
            this.privateCaptureFile = privateCaptureFile;
        }

        private boolean redirected() {
            return privateCaptureFile != null && !uploadOutput.equals(captureOutput);
        }

        private boolean matches(Uri observedOutput) {
            return uploadOutput.equals(observedOutput) || captureOutput.equals(observedOutput);
        }
    }

    private static final class CompletedCameraOutput {
        private final PendingCameraOutput output;
        private final boolean keepUploadOutput;

        private CompletedCameraOutput(
                PendingCameraOutput output,
                boolean keepUploadOutput) {
            this.output = output;
            this.keepUploadOutput = keepUploadOutput;
        }
    }

    private static final class CameraIntentState {
        private final Intent intent;
        private final Parcelable output;
        private final int flags;
        private final ClipData clipData;

        private CameraIntentState(
                Intent intent,
                Parcelable output,
                int flags,
                ClipData clipData) {
            this.intent = intent;
            this.output = output;
            this.flags = flags;
            this.clipData = clipData;
        }
    }
}
