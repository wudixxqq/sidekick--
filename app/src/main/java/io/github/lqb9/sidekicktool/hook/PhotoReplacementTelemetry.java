package io.github.lqb9.sidekicktool.hook;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;

import org.json.JSONObject;

import java.io.File;
import java.util.concurrent.atomic.AtomicLong;

import io.github.lqb9.sidekicktool.FeaturePreferences;

/** Process-local counters used to explain photo replacement without collecting image data. */
final class PhotoReplacementTelemetry {
    private static final AtomicLong INVOCATIONS = new AtomicLong();
    private static final AtomicLong WATERMARK_INVOCATIONS = new AtomicLong();
    private static final AtomicLong UPLOAD_INVOCATIONS = new AtomicLong();
    private static final AtomicLong CAMERA_CAPTURE_INVOCATIONS = new AtomicLong();
    private static final AtomicLong CAMERA_RESULT_INVOCATIONS = new AtomicLong();
    private static final AtomicLong PLATFORM_CAMERA_INTENTS = new AtomicLong();
    private static final AtomicLong PLATFORM_ACTIVITY_RESULTS = new AtomicLong();
    private static final AtomicLong PLATFORM_RESUME_CHECKS = new AtomicLong();
    private static final AtomicLong DYNAMIC_RESULT_HOOKS = new AtomicLong();
    private static final AtomicLong DYNAMIC_RESULT_INVOCATIONS = new AtomicLong();
    private static final AtomicLong DYNAMIC_RESULT_HOOK_FAILURES = new AtomicLong();
    private static final AtomicLong DISABLED = new AtomicLong();
    private static final AtomicLong INVALID_ARGUMENTS = new AtomicLong();
    private static final AtomicLong MISSING_PHOTO = new AtomicLong();
    private static final AtomicLong DECODE_FAILURES = new AtomicLong();
    private static final AtomicLong REPLACEMENTS = new AtomicLong();
    private static final AtomicLong BITMAP_REPLACEMENTS = new AtomicLong();
    private static final AtomicLong FILE_REPLACEMENTS = new AtomicLong();
    private static final AtomicLong FILE_REPLACEMENT_FAILURES = new AtomicLong();
    private static final AtomicLong CAMERA_CAPTURE_REPLACEMENTS = new AtomicLong();
    private static final AtomicLong CAMERA_RESULT_REPLACEMENTS = new AtomicLong();
    private static final AtomicLong PLATFORM_CAMERA_REPLACEMENTS = new AtomicLong();
    private static final AtomicLong PLATFORM_CAMERA_FAILURES = new AtomicLong();
    private static final AtomicLong PLATFORM_CAMERA_REDIRECTS = new AtomicLong();
    private static final AtomicLong PLATFORM_CAMERA_REDIRECT_FAILURES = new AtomicLong();
    private static final AtomicLong PLATFORM_CAMERA_REDIRECT_FALLBACKS = new AtomicLong();
    private static final AtomicLong PLATFORM_CAMERA_REDIRECT_FALLBACK_FAILURES =
            new AtomicLong();
    private static final AtomicLong PRIVATE_CAPTURE_CLEANUPS = new AtomicLong();
    private static final AtomicLong PRIVATE_CAPTURE_CLEANUP_FAILURES = new AtomicLong();
    private static final AtomicLong TEMPORARY_MEDIA_SKIPPED = new AtomicLong();
    private static final AtomicLong TEMPORARY_MEDIA_HIDDEN = new AtomicLong();
    private static final AtomicLong TEMPORARY_MEDIA_HIDE_MISSES = new AtomicLong();
    private static final AtomicLong TEMPORARY_MEDIA_HIDE_FAILURES = new AtomicLong();
    private static final AtomicLong TEMPORARY_MEDIA_REMEMBERED = new AtomicLong();
    private static final AtomicLong TEMPORARY_MEDIA_REMEMBER_FAILURES = new AtomicLong();
    private static final AtomicLong TEMPORARY_MEDIA_DELETED = new AtomicLong();
    private static final AtomicLong TEMPORARY_MEDIA_ALREADY_ABSENT = new AtomicLong();
    private static final AtomicLong TEMPORARY_MEDIA_CLEANUP_FAILURES = new AtomicLong();
    private static final AtomicLong PROCEED_FAILURES = new AtomicLong();

    private static volatile long lastEventEpochMs;
    private static volatile String lastOutcome = "not_invoked";
    private static volatile String lastError;
    private static volatile int lastOriginalWidth;
    private static volatile int lastOriginalHeight;
    private static volatile int lastReplacementWidth;
    private static volatile int lastReplacementHeight;
    private static volatile long lastReplacementBytes;
    private static volatile String lastDynamicResultHook;
    private static volatile String lastCameraOutputScheme;
    private static volatile String lastCameraOutputAuthority;
    private static volatile String lastPrivateCaptureScheme;
    private static volatile String lastPrivateCaptureAuthority;

    private PhotoReplacementTelemetry() {
    }

    static void watermarkInvocation() {
        INVOCATIONS.incrementAndGet();
        WATERMARK_INVOCATIONS.incrementAndGet();
        event("watermark_pipeline_invoked", null, null, null);
    }

    static void uploadInvocation() {
        INVOCATIONS.incrementAndGet();
        UPLOAD_INVOCATIONS.incrementAndGet();
        event("attendance_upload_invoked", null, null, null);
    }

    static void cameraCaptureInvocation() {
        INVOCATIONS.incrementAndGet();
        CAMERA_CAPTURE_INVOCATIONS.incrementAndGet();
        event("generic_camera_capture_invoked", null, null, null);
    }

    static void cameraResultInvocation() {
        INVOCATIONS.incrementAndGet();
        CAMERA_RESULT_INVOCATIONS.incrementAndGet();
        event("generic_camera_result_invoked", null, null, null);
    }

    static void platformCameraIntent(Uri output) {
        INVOCATIONS.incrementAndGet();
        PLATFORM_CAMERA_INTENTS.incrementAndGet();
        recordOutput(output);
        event("platform_camera_intent_detected", null, null, null);
    }

    static void platformActivityResult() {
        INVOCATIONS.incrementAndGet();
        PLATFORM_ACTIVITY_RESULTS.incrementAndGet();
        event("platform_camera_result_received", null, null, null);
    }

    static void platformResumeCheck() {
        INVOCATIONS.incrementAndGet();
        PLATFORM_RESUME_CHECKS.incrementAndGet();
        event("platform_camera_resume_checked", null, null, null);
    }

    static void dynamicResultHookInstalled(String descriptor) {
        DYNAMIC_RESULT_HOOKS.incrementAndGet();
        lastDynamicResultHook = descriptor;
        event("dynamic_activity_result_hook_installed", null, null, null);
    }

    static void dynamicResultInvocation() {
        DYNAMIC_RESULT_INVOCATIONS.incrementAndGet();
        event("dynamic_activity_result_invoked", null, null, null);
    }

    static void dynamicResultHookFailure(Throwable error) {
        DYNAMIC_RESULT_HOOK_FAILURES.incrementAndGet();
        event("dynamic_activity_result_hook_failed", error, null, null);
    }

    static void disabled() {
        DISABLED.incrementAndGet();
        event("feature_disabled", null, null, null);
    }

    static void invalidArguments() {
        INVALID_ARGUMENTS.incrementAndGet();
        event("invalid_hook_arguments", null, null, null);
    }

    static void missingPhoto() {
        MISSING_PHOTO.incrementAndGet();
        event("selected_photo_missing", null, null, null);
    }

    static void decodeFailure(Throwable error) {
        DECODE_FAILURES.incrementAndGet();
        event("decode_failed", error, null, null);
    }

    static void replacementApplied(Bitmap original, Bitmap replacement) {
        REPLACEMENTS.incrementAndGet();
        BITMAP_REPLACEMENTS.incrementAndGet();
        event("replacement_applied", null, original, replacement);
    }

    static void fileReplacementApplied(long bytes) {
        REPLACEMENTS.incrementAndGet();
        FILE_REPLACEMENTS.incrementAndGet();
        lastReplacementBytes = bytes;
        event("attendance_camera_file_replaced", null, null, null);
    }

    static void cameraCaptureReplacementApplied(
            Bitmap original,
            Bitmap replacement,
            long bytes) {
        REPLACEMENTS.incrementAndGet();
        BITMAP_REPLACEMENTS.incrementAndGet();
        FILE_REPLACEMENTS.incrementAndGet();
        CAMERA_CAPTURE_REPLACEMENTS.incrementAndGet();
        lastReplacementBytes = bytes;
        event("generic_camera_bitmap_and_file_replaced", null, original, replacement);
    }

    static void cameraResultReplacementApplied(long bytes) {
        REPLACEMENTS.incrementAndGet();
        FILE_REPLACEMENTS.incrementAndGet();
        CAMERA_RESULT_REPLACEMENTS.incrementAndGet();
        lastReplacementBytes = bytes;
        event("generic_camera_result_file_replaced", null, null, null);
    }

    static void platformCameraReplacementApplied(long bytes, String boundary) {
        REPLACEMENTS.incrementAndGet();
        FILE_REPLACEMENTS.incrementAndGet();
        PLATFORM_CAMERA_REPLACEMENTS.incrementAndGet();
        lastReplacementBytes = bytes;
        event("platform_camera_uri_replaced_" + boundary, null, null, null);
    }

    static void platformCameraReplacementFailure(Throwable error, String boundary) {
        FILE_REPLACEMENT_FAILURES.incrementAndGet();
        PLATFORM_CAMERA_FAILURES.incrementAndGet();
        event("platform_camera_uri_replace_failed_" + boundary, error, null, null);
    }

    static void platformCameraRedirectApplied(Uri uploadOutput, Uri privateOutput) {
        PLATFORM_CAMERA_REDIRECTS.incrementAndGet();
        recordOutput(uploadOutput);
        recordPrivateCapture(privateOutput);
        event("platform_camera_redirected_to_private_capture", null, null, null);
    }

    static void platformCameraRedirectFailure(Throwable error) {
        PLATFORM_CAMERA_REDIRECT_FAILURES.incrementAndGet();
        event("platform_camera_private_redirect_failed", error, null, null);
    }

    static void platformCameraRedirectFallbackApplied(long bytes) {
        PLATFORM_CAMERA_REDIRECT_FALLBACKS.incrementAndGet();
        lastReplacementBytes = bytes;
        event("platform_camera_original_restored_from_private_capture", null, null, null);
    }

    static void platformCameraRedirectFallbackFailure(Throwable error) {
        PLATFORM_CAMERA_REDIRECT_FALLBACK_FAILURES.incrementAndGet();
        event("platform_camera_private_capture_restore_failed", error, null, null);
    }

    static void privateCaptureCleanupComplete(boolean removed) {
        if (removed) {
            PRIVATE_CAPTURE_CLEANUPS.incrementAndGet();
            event("private_camera_capture_deleted", null, null, null);
        } else {
            PRIVATE_CAPTURE_CLEANUP_FAILURES.incrementAndGet();
            event(
                    "private_camera_capture_delete_failed",
                    new IllegalStateException("私有相机临时文件仍然存在"),
                    null,
                    null);
        }
    }

    static void privateCaptureCleanupFailure(Throwable error) {
        PRIVATE_CAPTURE_CLEANUP_FAILURES.incrementAndGet();
        event("private_camera_capture_delete_failed", error, null, null);
    }

    static void temporaryMediaSkipped(Uri output) {
        TEMPORARY_MEDIA_SKIPPED.incrementAndGet();
        recordOutput(output);
        event("temporary_media_cleanup_not_applicable", null, null, null);
    }

    static void temporaryMediaHidden(boolean hidden) {
        if (hidden) {
            TEMPORARY_MEDIA_HIDDEN.incrementAndGet();
            event("temporary_media_hidden_from_gallery", null, null, null);
        } else {
            TEMPORARY_MEDIA_HIDE_MISSES.incrementAndGet();
            event("temporary_media_hide_not_applied", null, null, null);
        }
    }

    static void temporaryMediaHideFailure(Throwable error) {
        TEMPORARY_MEDIA_HIDE_FAILURES.incrementAndGet();
        event("temporary_media_hide_failed", error, null, null);
    }

    static void temporaryMediaRemembered(boolean hidden) {
        TEMPORARY_MEDIA_REMEMBERED.incrementAndGet();
        event(hidden
                ? "temporary_media_hidden_and_remembered"
                : "temporary_media_remembered_for_cleanup", null, null, null);
    }

    static void temporaryMediaRememberFailure(Throwable error) {
        TEMPORARY_MEDIA_REMEMBER_FAILURES.incrementAndGet();
        event("temporary_media_remember_failed", error, null, null);
    }

    static void temporaryMediaCleanupComplete(boolean deleted) {
        if (deleted) {
            TEMPORARY_MEDIA_DELETED.incrementAndGet();
            event("temporary_media_deleted", null, null, null);
        } else {
            TEMPORARY_MEDIA_ALREADY_ABSENT.incrementAndGet();
            event("temporary_media_already_absent", null, null, null);
        }
    }

    static void temporaryMediaCleanupFailure(Throwable error) {
        TEMPORARY_MEDIA_CLEANUP_FAILURES.incrementAndGet();
        event("temporary_media_cleanup_failed", error, null, null);
    }

    static void cameraCaptureReplacementFailure(Throwable error) {
        FILE_REPLACEMENT_FAILURES.incrementAndGet();
        event("generic_camera_capture_replace_failed", error, null, null);
    }

    static void cameraResultReplacementFailure(Throwable error) {
        FILE_REPLACEMENT_FAILURES.incrementAndGet();
        event("generic_camera_result_replace_failed", error, null, null);
    }

    static void fileReplacementFailure(Throwable error) {
        FILE_REPLACEMENT_FAILURES.incrementAndGet();
        event("attendance_camera_file_replace_failed", error, null, null);
    }

    static void proceedFailure(Throwable error) {
        PROCEED_FAILURES.incrementAndGet();
        event("target_method_failed", error, null, null);
    }

    static JSONObject snapshot(Context context, SharedPreferences preferences) {
        JSONObject value = new JSONObject();
        try {
            File photo = HookProcessStorage.photoFile(context);
            value.put("featureEnabled", PreferenceChecks.enabled(
                    preferences, FeaturePreferences.KEY_REPLACE_PHOTO));
            value.put("selectedPhotoPresent", photo.isFile() && photo.length() > 0L);
            value.put("selectedPhotoBytes", photo.isFile() ? photo.length() : 0L);
            value.put("hookInvocationCount", INVOCATIONS.get());
            value.put("watermarkInvocationCount", WATERMARK_INVOCATIONS.get());
            value.put("attendanceUploadInvocationCount", UPLOAD_INVOCATIONS.get());
            value.put("genericCameraCaptureInvocationCount", CAMERA_CAPTURE_INVOCATIONS.get());
            value.put("genericCameraResultInvocationCount", CAMERA_RESULT_INVOCATIONS.get());
            value.put("platformCameraIntentCount", PLATFORM_CAMERA_INTENTS.get());
            value.put("platformCameraResultCount", PLATFORM_ACTIVITY_RESULTS.get());
            value.put("platformCameraResumeCheckCount", PLATFORM_RESUME_CHECKS.get());
            value.put("dynamicActivityResultHookCount", DYNAMIC_RESULT_HOOKS.get());
            value.put("dynamicActivityResultInvocationCount", DYNAMIC_RESULT_INVOCATIONS.get());
            value.put("dynamicActivityResultHookFailureCount",
                    DYNAMIC_RESULT_HOOK_FAILURES.get());
            value.put("disabledInvocationCount", DISABLED.get());
            value.put("invalidArgumentCount", INVALID_ARGUMENTS.get());
            value.put("missingPhotoCount", MISSING_PHOTO.get());
            value.put("decodeFailureCount", DECODE_FAILURES.get());
            value.put("replacementAppliedCount", REPLACEMENTS.get());
            value.put("bitmapReplacementAppliedCount", BITMAP_REPLACEMENTS.get());
            value.put("cameraFileReplacementAppliedCount", FILE_REPLACEMENTS.get());
            value.put("cameraFileReplacementFailureCount", FILE_REPLACEMENT_FAILURES.get());
            value.put("genericCameraCaptureReplacementCount", CAMERA_CAPTURE_REPLACEMENTS.get());
            value.put("genericCameraResultReplacementCount", CAMERA_RESULT_REPLACEMENTS.get());
            value.put("platformCameraReplacementCount", PLATFORM_CAMERA_REPLACEMENTS.get());
            value.put("platformCameraReplacementFailureCount", PLATFORM_CAMERA_FAILURES.get());
            value.put("platformCameraPrivateRedirectCount", PLATFORM_CAMERA_REDIRECTS.get());
            value.put("platformCameraPrivateRedirectFailureCount",
                    PLATFORM_CAMERA_REDIRECT_FAILURES.get());
            value.put("platformCameraPrivateRedirectFallbackCount",
                    PLATFORM_CAMERA_REDIRECT_FALLBACKS.get());
            value.put("platformCameraPrivateRedirectFallbackFailureCount",
                    PLATFORM_CAMERA_REDIRECT_FALLBACK_FAILURES.get());
            value.put("privateCameraCaptureDeleteCount", PRIVATE_CAPTURE_CLEANUPS.get());
            value.put("privateCameraCaptureDeleteFailureCount",
                    PRIVATE_CAPTURE_CLEANUP_FAILURES.get());
            value.put("temporaryMediaCleanupPolicy",
                    "redirect camera to target-private capture; copy only the selected replacement "
                            + "to the target upload URI; delete exact private capture after result; "
                            + "defer upload URI cleanup until next capture/process start");
            value.put("temporaryMediaSkippedCount", TEMPORARY_MEDIA_SKIPPED.get());
            value.put("temporaryMediaHiddenCount", TEMPORARY_MEDIA_HIDDEN.get());
            value.put("temporaryMediaHideMissCount", TEMPORARY_MEDIA_HIDE_MISSES.get());
            value.put("temporaryMediaHideFailureCount", TEMPORARY_MEDIA_HIDE_FAILURES.get());
            value.put("temporaryMediaRememberedCount", TEMPORARY_MEDIA_REMEMBERED.get());
            value.put("temporaryMediaRememberFailureCount",
                    TEMPORARY_MEDIA_REMEMBER_FAILURES.get());
            value.put("temporaryMediaDeletedCount", TEMPORARY_MEDIA_DELETED.get());
            value.put("temporaryMediaAlreadyAbsentCount",
                    TEMPORARY_MEDIA_ALREADY_ABSENT.get());
            value.put("temporaryMediaCleanupFailureCount",
                    TEMPORARY_MEDIA_CLEANUP_FAILURES.get());
            value.put("temporaryMediaPendingCount",
                    HookProcessStorage.rememberedTemporaryCameraMedia(context).size());
            value.put("targetMethodFailureCount", PROCEED_FAILURES.get());
            value.put("lastOutcome", lastOutcome);
            value.put("lastEventEpochMs", lastEventEpochMs);
            if (lastError != null) {
                value.put("lastError", lastError);
            }
            if (lastOriginalWidth > 0 && lastOriginalHeight > 0) {
                value.put("lastOriginalWidth", lastOriginalWidth);
                value.put("lastOriginalHeight", lastOriginalHeight);
            }
            if (lastReplacementWidth > 0 && lastReplacementHeight > 0) {
                value.put("lastReplacementWidth", lastReplacementWidth);
                value.put("lastReplacementHeight", lastReplacementHeight);
            }
            if (lastReplacementBytes > 0L) {
                value.put("lastReplacementBytes", lastReplacementBytes);
            }
            if (lastDynamicResultHook != null) {
                value.put("lastDynamicActivityResultHook", lastDynamicResultHook);
            }
            if (lastCameraOutputScheme != null) {
                value.put("lastCameraOutputScheme", lastCameraOutputScheme);
            }
            if (lastCameraOutputAuthority != null) {
                value.put("lastCameraOutputAuthority", lastCameraOutputAuthority);
            }
            if (lastPrivateCaptureScheme != null) {
                value.put("lastPrivateCaptureScheme", lastPrivateCaptureScheme);
            }
            if (lastPrivateCaptureAuthority != null) {
                value.put("lastPrivateCaptureAuthority", lastPrivateCaptureAuthority);
            }
        } catch (Exception | LinkageError ignored) {
            // Diagnostics must never affect the host process.
        }
        return value;
    }

    private static synchronized void event(
            String outcome,
            Throwable error,
            Bitmap original,
            Bitmap replacement) {
        lastEventEpochMs = System.currentTimeMillis();
        lastOutcome = outcome;
        lastError = error == null ? null : describe(error);
        if (original != null) {
            lastOriginalWidth = safeWidth(original);
            lastOriginalHeight = safeHeight(original);
        }
        if (replacement != null) {
            lastReplacementWidth = safeWidth(replacement);
            lastReplacementHeight = safeHeight(replacement);
        }
    }

    private static void recordOutput(Uri output) {
        if (output == null) {
            return;
        }
        lastCameraOutputScheme = safeComponent(output.getScheme());
        lastCameraOutputAuthority = safeComponent(output.getAuthority());
    }

    private static void recordPrivateCapture(Uri output) {
        if (output == null) {
            return;
        }
        lastPrivateCaptureScheme = safeComponent(output.getScheme());
        lastPrivateCaptureAuthority = safeComponent(output.getAuthority());
    }

    private static String safeComponent(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String sanitized = value.replace('\n', ' ').replace('\r', ' ');
        return sanitized.length() <= 96 ? sanitized : sanitized.substring(0, 96);
    }

    private static int safeWidth(Bitmap bitmap) {
        try {
            return bitmap.getWidth();
        } catch (RuntimeException ignored) {
            return 0;
        }
    }

    private static int safeHeight(Bitmap bitmap) {
        try {
            return bitmap.getHeight();
        } catch (RuntimeException ignored) {
            return 0;
        }
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        String value = error.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
        value = value.replace('\n', ' ').replace('\r', ' ');
        return value.length() <= 240 ? value : value.substring(0, 240);
    }
}
