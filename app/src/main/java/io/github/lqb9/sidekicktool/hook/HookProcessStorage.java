package io.github.lqb9.sidekicktool.hook;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

import io.github.lqb9.sidekicktool.FeaturePreferences;

/**
 * Private storage owned by the hooked target process.
 *
 * <p>Feature settings and the selected attendance photo are consumed only inside the target
 * process, so keeping them beside that process avoids Android package-visibility and cross-user
 * provider failures. The module's own app continues to hold only its console settings and any
 * diagnostic explicitly transferred by the user.</p>
 */
final class HookProcessStorage {
    private static final String FEATURE_PREFERENCES =
            "sidekick-tool.target-feature-state.v1";
    private static final String RUNTIME_STATE =
            "sidekick-tool.target-runtime-state.v1";
    private static final String DIAGNOSTIC = "diagnostic.json";
    private static final String PHOTO_DIRECTORY = "sidekick-tool";
    private static final String PHOTO_FILE = "attendance-photo.bin";
    private static final int MAX_PROFILE_CHARS = 200;
    private static final int MAX_HISTORY_CHARS = 128 * 1024;
    private static final int MAX_DIAGNOSTIC_CHARS = 256 * 1024;
    private static final long MAX_PHOTO_BYTES = 25L * 1024L * 1024L;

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

    static void saveDiagnostic(Context context, String report) {
        if (report == null || report.length() > MAX_DIAGNOSTIC_CHARS) {
            throw new IllegalArgumentException("诊断报告大小无效");
        }
        applicationContext(context)
                .getSharedPreferences(RUNTIME_STATE, Context.MODE_PRIVATE)
                .edit()
                .putString(DIAGNOSTIC, report)
                .apply();
    }

    static String latestDiagnostic(Context context) {
        return applicationContext(context)
                .getSharedPreferences(RUNTIME_STATE, Context.MODE_PRIVATE)
                .getString(DIAGNOSTIC, null);
    }

    static boolean hasPhoto(Context context) {
        File file = photoFile(context);
        return file.isFile() && file.length() > 0L;
    }

    static File photoFile(Context context) {
        return new File(photoDirectory(context), PHOTO_FILE);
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

    private static boolean isHistoryKey(String key) {
        return FeaturePreferences.KEY_LOCATION_HISTORY.equals(key)
                || FeaturePreferences.KEY_WIFI_HISTORY.equals(key);
    }

    private static Context applicationContext(Context context) {
        Context application = context.getApplicationContext();
        return application == null ? context : application;
    }
}
