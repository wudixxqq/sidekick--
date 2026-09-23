package io.github.lqb9.sidekicktool.hook;

import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.lqb9.sidekicktool.FeaturePreferences;

/**
 * Private storage owned by the hooked target process.
 *
 * <p>Feature settings and the selected attendance photo are consumed only inside the target
 * process, so keeping them beside that process avoids Android package-visibility and cross-user
 * provider failures. The names are deliberately generic and carry no module identity, because
 * everything in this directory is enumerable by the target itself.</p>
 *
 * <p>Nothing here holds the runtime diagnostic. That report is kept in memory only and rendered
 * on demand inside the host's own quick menu, so no trace of it reaches disk.</p>
 */
final class HookProcessStorage {
    // These files live inside the hooked target's own private directory, so a name
    // that names this module is visible to any code in that process which lists its
    // own preferences or files. Keep the names generic and purpose-only.
    private static final String FEATURE_PREFERENCES = "local.feature_state.v2";
    private static final String MEDIA_STATE = "local.media_state.v1";
    private static final String TEMPORARY_CAMERA_MEDIA = "pending_media";
    private static final String PHOTO_DIRECTORY = "local_media";
    private static final String PHOTO_FILE = "photo.bin";
    private static final String PRIVATE_CAMERA_DIRECTORY = "local_capture";
    private static final String PRIVATE_CAMERA_PREFIX = "cap-";
    private static final String PRIVATE_CAMERA_SUFFIX = ".jpg";

    // Pre-1.0.2 names. Nothing reads these afterwards; they exist only so the one-off
    // migration can move the data across and then delete the old entries. This block
    // can be dropped in a later release once installations have migrated once.
    private static final String LEGACY_FEATURE_PREFERENCES =
            "sidekick-tool.target-feature-state.v1";
    private static final String LEGACY_MEDIA_STATE =
            "sidekick-tool.target-runtime-state.v1";
    private static final String LEGACY_PHOTO_DIRECTORY = "sidekick-tool";
    private static final String LEGACY_PHOTO_FILE = "attendance-photo.bin";
    private static final String LEGACY_PRIVATE_CAMERA_DIRECTORY = "sidekick-tool-camera";

    private static final int MAX_PROFILE_CHARS = 200;
    private static final int MAX_HISTORY_CHARS = 128 * 1024;
    private static final long MAX_PHOTO_BYTES = 25L * 1024L * 1024L;
    private static final long MAX_PRIVATE_CAMERA_BYTES = 100L * 1024L * 1024L;
    private static final long STALE_PRIVATE_CAMERA_AGE_MS = 6L * 60L * 60L * 1000L;
    private static final int MAX_TEMPORARY_CAMERA_MEDIA = 16;

    private HookProcessStorage() {
    }

    static SharedPreferences featurePreferences(Context context) {
        return applicationContext(context).getSharedPreferences(
                FEATURE_PREFERENCES,
                Context.MODE_PRIVATE);
    }

    static synchronized boolean persistPreferences(Context context, Bundle values) {
        if (values == null || values.size() > 16) {
            throw new IllegalArgumentException("配置内容无效");
        }
        SharedPreferences.Editor editor = featurePreferences(context).edit();
        for (String key : values.keySet()) {
            Object value = values.get(key);
            if (value instanceof Boolean && FeaturePreferences.isBooleanKey(key)) {
                editor.putBoolean(key, (Boolean) value);
                continue;
            }
            if (value instanceof String && FeaturePreferences.isStringKey(key)) {
                String text = (String) value;
                if (text.length() > MAX_PROFILE_CHARS) {
                    throw new IllegalArgumentException("配置内容过长：" + key);
                }
                editor.putString(key, text);
                continue;
            }
            if (value instanceof String && isHistoryKey(key)) {
                String text = (String) value;
                if (text.length() > MAX_HISTORY_CHARS) {
                    throw new IllegalArgumentException("历史记录过大：" + key);
                }
                editor.putString(key, text);
                continue;
            }
            throw new IllegalArgumentException("不支持的配置项：" + key);
        }
        return editor.commit();
    }

    /**
     * One-off move from the pre-1.0.2 storage names to the generic ones.
     *
     * <p>Runs on every launch but does nothing once the legacy entries are gone. It
     * exists so an existing installation keeps its feature switches, location and
     * Wi-Fi profiles, history and selected attendance photo instead of silently
     * resetting — and so the old files are removed rather than left behind as
     * obvious orphans.</p>
     *
     * <p>Everything here is best-effort: a failure degrades to re-entering settings
     * and must never disturb the hooked process.</p>
     */
    static void migrateLegacyStorage(Context context) {
        Context app = applicationContext(context);
        try {
            migratePreferences(app, LEGACY_FEATURE_PREFERENCES, FEATURE_PREFERENCES);
            migratePreferences(app, LEGACY_MEDIA_STATE, MEDIA_STATE);
        } catch (RuntimeException ignored) {
            // Best effort.
        }
        try {
            moveLegacyPhoto(app);
        } catch (RuntimeException | IOException ignored) {
            // Best effort.
        }
        try {
            deleteLegacyCameraDirectory(app);
        } catch (RuntimeException ignored) {
            // Best effort.
        }
    }

    private static void migratePreferences(Context app, String legacyName, String newName) {
        SharedPreferences legacy = app.getSharedPreferences(legacyName, Context.MODE_PRIVATE);
        Map<String, ?> values = legacy.getAll();
        if (!values.isEmpty()) {
            SharedPreferences.Editor editor =
                    app.getSharedPreferences(newName, Context.MODE_PRIVATE).edit();
            for (Map.Entry<String, ?> entry : values.entrySet()) {
                Object value = entry.getValue();
                if (value instanceof Boolean) {
                    editor.putBoolean(entry.getKey(), (Boolean) value);
                } else if (value instanceof String) {
                    editor.putString(entry.getKey(), (String) value);
                } else if (value instanceof Integer) {
                    editor.putInt(entry.getKey(), (Integer) value);
                } else if (value instanceof Long) {
                    editor.putLong(entry.getKey(), (Long) value);
                } else if (value instanceof Float) {
                    editor.putFloat(entry.getKey(), (Float) value);
                } else if (value instanceof Set<?>) {
                    Set<String> strings = new LinkedHashSet<>();
                    for (Object item : (Set<?>) value) {
                        if (item instanceof String) {
                            strings.add((String) item);
                        }
                    }
                    editor.putStringSet(entry.getKey(), strings);
                }
            }
            editor.apply();
        }
        app.deleteSharedPreferences(legacyName);
    }

    private static void moveLegacyPhoto(Context app) throws IOException {
        File legacyDirectory = new File(app.getFilesDir(), LEGACY_PHOTO_DIRECTORY);
        File legacy = new File(legacyDirectory, LEGACY_PHOTO_FILE).getCanonicalFile();
        if (!legacy.isFile() || legacy.length() <= 0L) {
            return;
        }
        File target = photoFile(app);
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            return;
        }
        if (legacy.renameTo(target)) {
            //noinspection ResultOfMethodCallIgnored
            legacyDirectory.delete();
        }
    }

    private static void deleteLegacyCameraDirectory(Context app) {
        File directory = new File(app.getFilesDir(), LEGACY_PRIVATE_CAMERA_DIRECTORY);
        File[] children = directory.listFiles();
        if (children != null) {
            for (File child : children) {
                //noinspection ResultOfMethodCallIgnored
                child.delete();
            }
        }
        //noinspection ResultOfMethodCallIgnored
        directory.delete();
    }

    static boolean hasPhoto(Context context) {
        File file = photoFile(context);
        return file.isFile() && file.length() > 0L;
    }

    static File photoFile(Context context) {
        return new File(photoDirectory(context), PHOTO_FILE);
    }

    static synchronized long replaceTargetPhoto(
            Context context,
            String destinationPath) throws IOException {
        if (destinationPath == null
                || destinationPath.isBlank()
                || destinationPath.length() > 4096) {
            throw new IOException("目标照片路径无效");
        }
        File source = photoFile(context).getCanonicalFile();
        if (!source.isFile() || source.length() <= 0L || source.length() > MAX_PHOTO_BYTES) {
            throw new IOException("已选照片不可用");
        }
        File destination = new File(destinationPath).getCanonicalFile();
        if (!destination.isFile() || destination.length() <= 0L) {
            throw new IOException("相机照片文件不存在");
        }
        if (source.equals(destination)) {
            return source.length();
        }
        File parent = destination.getParentFile();
        if (parent == null || !parent.isDirectory()) {
            throw new IOException("相机照片目录不可用");
        }

        File temporary = null;
        try {
            temporary = File.createTempFile(".sidekick-photo-", ".tmp", parent);
            Files.copy(
                    source.toPath(),
                    temporary.toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
            if (temporary.length() != source.length()) {
                throw new IOException("照片替换副本不完整");
            }
            try {
                Files.move(
                        temporary.toPath(),
                        destination.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(
                        temporary.toPath(),
                        destination.toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException atomicFailure) {
            if (temporary != null && temporary.exists()) {
                temporary.delete();
            }
            Files.copy(
                    source.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            if (temporary != null && temporary.exists()) {
                temporary.delete();
            }
        }
        if (destination.length() != source.length()) {
            throw new IOException("照片替换后大小校验失败");
        }
        return destination.length();
    }

    static synchronized long replaceTargetPhoto(
            Context context,
            Uri destinationUri) throws IOException {
        if (destinationUri == null) {
            throw new IOException("目标照片 Uri 无效");
        }
        String scheme = destinationUri.getScheme();
        if (scheme == null || "file".equalsIgnoreCase(scheme)) {
            String path = destinationUri.getPath();
            if (path == null || path.isBlank()) {
                throw new IOException("目标照片文件路径无效");
            }
            return replaceTargetPhoto(context, path);
        }
        if (!"content".equalsIgnoreCase(scheme)) {
            throw new IOException("不支持的目标照片 Uri：" + scheme);
        }

        File source = photoFile(context).getCanonicalFile();
        if (!source.isFile() || source.length() <= 0L || source.length() > MAX_PHOTO_BYTES) {
            throw new IOException("已选照片不可用");
        }

        return copyFileToContentUri(context, source, destinationUri, MAX_PHOTO_BYTES);
    }

    static synchronized long copyPrivateCameraCapture(
            Context context,
            File sourceFile,
            Uri destinationUri) throws IOException {
        File source = requirePrivateCameraCapture(context, sourceFile);
        if (!source.isFile()
                || source.length() <= 0L
                || source.length() > MAX_PRIVATE_CAMERA_BYTES) {
            throw new IOException("相机私有临时照片不可用");
        }
        if (destinationUri == null) {
            throw new IOException("目标照片 Uri 无效");
        }
        String scheme = destinationUri.getScheme();
        if (scheme == null || "file".equalsIgnoreCase(scheme)) {
            String path = destinationUri.getPath();
            if (path == null || path.isBlank()) {
                throw new IOException("目标照片文件路径无效");
            }
            File destination = new File(path).getCanonicalFile();
            if (source.equals(destination)) {
                return source.length();
            }
            File parent = destination.getParentFile();
            if (parent == null || !parent.isDirectory()) {
                throw new IOException("相机照片目录不可用");
            }
            Files.copy(
                    source.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
            if (destination.length() != source.length()) {
                throw new IOException("相机照片恢复后大小校验失败");
            }
            return destination.length();
        }
        if (!"content".equalsIgnoreCase(scheme)) {
            throw new IOException("不支持的目标照片 Uri：" + scheme);
        }
        return copyFileToContentUri(
                context, source, destinationUri, MAX_PRIVATE_CAMERA_BYTES);
    }

    static synchronized File createPrivateCameraCapture(Context context) throws IOException {
        File directory = privateCameraDirectory(context);
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("无法创建相机私有临时目录");
        }
        cleanupStalePrivateCameraCaptures(context, directory);
        File capture = File.createTempFile(
                PRIVATE_CAMERA_PREFIX, PRIVATE_CAMERA_SUFFIX, directory).getCanonicalFile();
        return requirePrivateCameraCapture(context, capture);
    }

    static synchronized boolean deletePrivateCameraCapture(
            Context context,
            File capture) throws IOException {
        File safeCapture = requirePrivateCameraCapture(context, capture);
        return !safeCapture.exists() || safeCapture.delete();
    }

    private static long copyFileToContentUri(
            Context context,
            File source,
            Uri destinationUri,
            long maximumBytes) throws IOException {
        if (!source.isFile() || source.length() <= 0L || source.length() > maximumBytes) {
            throw new IOException("源照片不可用");
        }

        IOException firstFailure = null;
        OutputStream output = null;
        try {
            try {
                output = context.getContentResolver().openOutputStream(destinationUri, "rwt");
            } catch (IOException | RuntimeException error) {
                firstFailure = error instanceof IOException
                        ? (IOException) error
                        : new IOException(error);
            }
            if (output == null) {
                try {
                    output = context.getContentResolver().openOutputStream(destinationUri, "w");
                } catch (RuntimeException error) {
                    throw new IOException("无法打开相机照片 Uri", error);
                }
            }
            if (output == null) {
                throw firstFailure == null
                        ? new IOException("无法写入相机照片 Uri")
                        : firstFailure;
            }
            try (InputStream input = new FileInputStream(source);
                 OutputStream destination = output) {
                output = null;
                byte[] buffer = new byte[128 * 1024];
                long total = 0L;
                int read;
                while ((read = input.read(buffer)) != -1) {
                    destination.write(buffer, 0, read);
                    total += read;
                }
                destination.flush();
                if (total != source.length()) {
                    throw new IOException("照片写入 Uri 后大小不完整");
                }
            }
        } finally {
            if (output != null) {
                try {
                    output.close();
                } catch (IOException ignored) {
                    // Preserve the original write failure.
                }
            }
        }

        long destinationLength = contentLength(context, destinationUri);
        if (destinationLength >= 0L && destinationLength != source.length()) {
            throw new IOException("照片写入 Uri 后大小校验失败");
        }
        return source.length();
    }

    private static File requirePrivateCameraCapture(
            Context context,
            File capture) throws IOException {
        if (capture == null) {
            throw new IOException("相机私有临时照片为空");
        }
        File canonical = capture.getCanonicalFile();
        File directory = privateCameraDirectory(context);
        File parent = canonical.getParentFile();
        String name = canonical.getName();
        if (parent == null
                || !directory.equals(parent)
                || !name.startsWith(PRIVATE_CAMERA_PREFIX)
                || !name.endsWith(PRIVATE_CAMERA_SUFFIX)) {
            throw new IOException("拒绝访问非模块相机临时文件");
        }
        return canonical;
    }

    private static void cleanupStalePrivateCameraCaptures(
            Context context,
            File directory) throws IOException {
        File safeDirectory = privateCameraDirectory(context);
        if (!safeDirectory.equals(directory.getCanonicalFile())) {
            throw new IOException("相机私有临时目录校验失败");
        }
        File[] files = safeDirectory.listFiles();
        if (files == null) {
            return;
        }
        long cutoff = System.currentTimeMillis() - STALE_PRIVATE_CAMERA_AGE_MS;
        for (File file : files) {
            if (!file.isFile()
                    || file.lastModified() > cutoff
                    || !file.getName().startsWith(PRIVATE_CAMERA_PREFIX)
                    || !file.getName().endsWith(PRIVATE_CAMERA_SUFFIX)) {
                continue;
            }
            File safeFile = requirePrivateCameraCapture(context, file);
            safeFile.delete();
        }
    }

    static boolean targetPhotoHasBytes(Context context, Uri destinationUri) {
        if (destinationUri == null) {
            return false;
        }
        String scheme = destinationUri.getScheme();
        if (scheme == null || "file".equalsIgnoreCase(scheme)) {
            String path = destinationUri.getPath();
            return path != null && new File(path).isFile() && new File(path).length() > 0L;
        }
        if (!"content".equalsIgnoreCase(scheme)) {
            return false;
        }
        long length = contentLength(context, destinationUri);
        if (length >= 0L) {
            return length > 0L;
        }
        try (InputStream input = context.getContentResolver().openInputStream(destinationUri)) {
            return input != null && input.read() != -1;
        } catch (IOException | RuntimeException ignored) {
            return false;
        }
    }

    /**
     * Returns whether the URI is one exact camera output owned by MediaStore or the target app.
     *
     * <p>The check is intentionally narrow: cleanup must never target a collection, a gallery
     * selection, another app's provider, or an arbitrary file URI.</p>
     */
    static boolean isTemporaryCameraOutput(Context context, Uri uri) {
        if (uri == null || !"content".equalsIgnoreCase(uri.getScheme())) {
            return false;
        }
        return isTemporaryMediaStoreImage(uri)
                || isTargetFileProviderOutput(context, uri);
    }

    private static boolean isTemporaryMediaStoreImage(Uri uri) {
        String authority = uri.getAuthority();
        if (authority == null
                || (!MediaStore.AUTHORITY.equalsIgnoreCase(authority)
                && !authority.toLowerCase(java.util.Locale.ROOT)
                .endsWith("@" + MediaStore.AUTHORITY))) {
            return false;
        }
        List<String> segments = uri.getPathSegments();
        if (segments == null || !segments.contains("images") || !segments.contains("media")) {
            return false;
        }
        try {
            return ContentUris.parseId(uri) >= 0L;
        } catch (NumberFormatException | UnsupportedOperationException ignored) {
            return false;
        }
    }

    private static boolean isTargetFileProviderOutput(Context context, Uri uri) {
        String authority = uri.getAuthority();
        if (authority == null
                || !authority.equals(applicationContext(context).getPackageName()
                + ".fileprovider")) {
            return false;
        }
        List<String> segments = uri.getPathSegments();
        return segments != null && segments.size() >= 2;
    }

    /** Hide the exact camera output while the WebView still consumes it. */
    static synchronized boolean hideTemporaryCameraOutput(
            Context context,
            Uri uri) throws IOException {
        if (!isTemporaryCameraOutput(context, uri)) {
            return false;
        }
        if (isTargetFileProviderOutput(context, uri)) {
            return ensureExternalPicturesExcludedFromGallery(context);
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return false;
        }
        ContentValues values = new ContentValues(1);
        values.put("is_pending", 1);
        try {
            return context.getContentResolver().update(uri, values, null, null) > 0;
        } catch (RuntimeException error) {
            throw new IOException("无法隐藏相机临时媒体项", error);
        }
    }

    static synchronized boolean rememberTemporaryCameraMedia(
            Context context,
            Uri uri) throws IOException {
        if (!isTemporaryCameraOutput(context, uri)) {
            return false;
        }
        SharedPreferences state = applicationContext(context)
                .getSharedPreferences(MEDIA_STATE, Context.MODE_PRIVATE);
        Set<String> stored = state.getStringSet(
                TEMPORARY_CAMERA_MEDIA,
                Collections.emptySet());
        LinkedHashSet<String> values = new LinkedHashSet<>(
                stored == null ? Collections.emptySet() : stored);
        if (!values.add(uri.toString())) {
            return false;
        }
        while (values.size() > MAX_TEMPORARY_CAMERA_MEDIA) {
            String oldest = values.iterator().next();
            values.remove(oldest);
        }
        if (!state.edit().putStringSet(TEMPORARY_CAMERA_MEDIA, values).commit()) {
            throw new IOException("无法保存临时媒体清理状态");
        }
        return true;
    }

    static synchronized List<Uri> rememberedTemporaryCameraMedia(Context context) {
        SharedPreferences state = applicationContext(context)
                .getSharedPreferences(MEDIA_STATE, Context.MODE_PRIVATE);
        Set<String> stored = state.getStringSet(
                TEMPORARY_CAMERA_MEDIA,
                Collections.emptySet());
        if (stored == null || stored.isEmpty()) {
            return List.of();
        }
        List<Uri> result = new ArrayList<>(stored.size());
        LinkedHashSet<String> valid = new LinkedHashSet<>();
        for (String value : stored) {
            if (value == null || value.isBlank()) {
                continue;
            }
            Uri uri;
            try {
                uri = Uri.parse(value);
            } catch (RuntimeException ignored) {
                continue;
            }
            if (!isTemporaryCameraOutput(context, uri)) {
                continue;
            }
            result.add(uri);
            valid.add(uri.toString());
        }
        if (valid.size() != stored.size()) {
            state.edit().putStringSet(TEMPORARY_CAMERA_MEDIA, valid).commit();
        }
        return List.copyOf(result);
    }

    static synchronized boolean deleteTemporaryCameraMedia(
            Context context,
            Uri uri) throws IOException {
        if (!isTemporaryCameraOutput(context, uri)) {
            return false;
        }
        try {
            return context.getContentResolver().delete(uri, null, null) > 0;
        } catch (RuntimeException error) {
            throw new IOException("无法删除相机临时媒体项", error);
        }
    }

    static synchronized boolean forgetTemporaryCameraMedia(Context context, Uri uri) {
        if (uri == null) {
            return false;
        }
        SharedPreferences state = applicationContext(context)
                .getSharedPreferences(MEDIA_STATE, Context.MODE_PRIVATE);
        Set<String> stored = state.getStringSet(
                TEMPORARY_CAMERA_MEDIA,
                Collections.emptySet());
        LinkedHashSet<String> values = new LinkedHashSet<>(
                stored == null ? Collections.emptySet() : stored);
        if (!values.remove(uri.toString())) {
            return true;
        }
        return state.edit().putStringSet(TEMPORARY_CAMERA_MEDIA, values).commit();
    }

    private static boolean ensureExternalPicturesExcludedFromGallery(
            Context context) throws IOException {
        File directory = applicationContext(context)
                .getExternalFilesDir(Environment.DIRECTORY_PICTURES);
        if (directory == null) {
            throw new IOException("企业微信外部图片目录不可用");
        }
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("无法创建企业微信外部图片目录");
        }
        File marker = new File(directory, ".nomedia");
        if (marker.isFile()) {
            return true;
        }
        return marker.createNewFile() || marker.isFile();
    }

    static synchronized void importPhoto(Context context, Uri source) throws IOException {
        if (source == null) {
            throw new IOException("未选择图片");
        }
        File directory = photoDirectory(context);
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("无法创建照片存储目录");
        }
        File temporary = File.createTempFile("attendance-photo-", ".tmp", directory);
        long total = 0L;
        try (InputStream input = context.getContentResolver().openInputStream(source);
             OutputStream output = new FileOutputStream(temporary, false)) {
            if (input == null) {
                throw new IOException("无法读取所选图片");
            }
            byte[] buffer = new byte[128 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > MAX_PHOTO_BYTES) {
                    throw new IOException("图片不能超过 25 MiB");
                }
                output.write(buffer, 0, read);
            }
        } catch (IOException error) {
            temporary.delete();
            throw error;
        }
        commitPhoto(temporary, photoFile(context));
    }

    private static void commitPhoto(File temporary, File destination) throws IOException {
        if (!temporary.isFile()
                || temporary.length() <= 0L
                || temporary.length() > MAX_PHOTO_BYTES) {
            temporary.delete();
            throw new IOException("所选文件大小无效");
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream input = new FileInputStream(temporary)) {
            BitmapFactory.decodeStream(input, null, bounds);
        }
        if (bounds.outWidth <= 0
                || bounds.outHeight <= 0
                || bounds.outWidth > 12000
                || bounds.outHeight > 12000) {
            temporary.delete();
            throw new IOException("所选文件不是支持的图片");
        }
        try {
            Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            if (temporary.exists()) {
                temporary.delete();
            }
        }
    }

    private static File photoDirectory(Context context) {
        return new File(applicationContext(context).getFilesDir(), PHOTO_DIRECTORY);
    }

    private static File privateCameraDirectory(Context context) throws IOException {
        File filesDirectory = applicationContext(context).getFilesDir().getCanonicalFile();
        File directory = new File(filesDirectory, PRIVATE_CAMERA_DIRECTORY).getCanonicalFile();
        if (!filesDirectory.equals(directory.getParentFile())) {
            throw new IOException("相机私有临时目录越界");
        }
        return directory;
    }

    private static long contentLength(Context context, Uri uri) {
        try (AssetFileDescriptor descriptor =
                     context.getContentResolver().openAssetFileDescriptor(uri, "r")) {
            return descriptor == null ? -1L : descriptor.getLength();
        } catch (IOException | RuntimeException ignored) {
            return -1L;
        }
    }

    private static boolean isHistoryKey(String key) {
        return FeaturePreferences.KEY_LOCATION_HISTORY.equals(key)
                || FeaturePreferences.KEY_WIFI_HISTORY.equals(key);
    }

    private static Context applicationContext(Context context) {
        Context application = context.getApplicationContext();
        return application == null ? context : application;
    }
}
