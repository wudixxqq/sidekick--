package io.github.lqb9.sidekicktool.hook;

import android.annotation.SuppressLint;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Writes the diagnostic out as a file the user can actually pick up and send.
 *
 * <p>This is the one place the module deliberately puts something on disk, and it only
 * runs when the user presses 导出日志. Everything else about the diagnostic stays in
 * memory, so the file exists because someone asked for it, not because the module
 * decided to keep a record.</p>
 *
 * <p>Three destinations are tried in order, because each one fails on a different
 * device: the Downloads collection through MediaStore (Android 10+, no permission, and
 * the file is reachable from any file manager), the public Downloads directory (older
 * releases, needs a storage permission the host may not hold), and the host's own
 * external files directory (always writable, but awkward to browse on Android 11+).
 * When all three fail the caller falls back to the clipboard rather than losing the
 * text.</p>
 */
final class DiagnosticExport {

    private DiagnosticExport() {
    }

    /** Where the text ended up, or why it could not be written. */
    record Result(boolean successful, String location, String detail) {

        static Result exported(String location) {
            return new Result(true, location, null);
        }

        static Result failed(String detail) {
            return new Result(false, null, detail);
        }
    }

    static Result export(Context context, String panelText, String rawReport) {
        String text = DiagnosticPanel.exportText(panelText, rawReport);
        String name = "sidekick-tool-diagnostic-" + stamp() + ".log";
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);

        Result throughMediaStore = writeThroughMediaStore(context, name, bytes);
        if (throughMediaStore.successful()) {
            return throughMediaStore;
        }
        Result publicDirectory = writeToPublicDownloads(name, bytes);
        if (publicDirectory.successful()) {
            return publicDirectory;
        }
        Result hostDirectory = writeToHostExternalFiles(context, name, bytes);
        if (hostDirectory.successful()) {
            return hostDirectory;
        }
        return Result.failed(
                throughMediaStore.detail() + "；" + publicDirectory.detail()
                        + "；" + hostDirectory.detail());
    }

    /**
     * MediaStore is preferred because the entry it creates belongs to the host app, so
     * no storage permission is involved on Android 10 and later and the result shows up
     * in the normal Downloads view.
     */
    @SuppressLint("NewApi")
    private static Result writeThroughMediaStore(Context context, String name, byte[] bytes) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return Result.failed("系统版本低于 Android 10");
        }
        try {
            ContentResolver resolver = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, name);
            values.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            Uri target = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (target == null) {
                return Result.failed("系统未接受下载条目");
            }
            try (OutputStream output = resolver.openOutputStream(target)) {
                if (output == null) {
                    return Result.failed("无法打开下载条目的输出流");
                }
                output.write(bytes);
                output.flush();
            }
            return Result.exported(Environment.DIRECTORY_DOWNLOADS + "/" + name);
        } catch (Exception | LinkageError error) {
            return Result.failed("下载目录：" + describe(error));
        }
    }

    @SuppressWarnings("deprecation")
    private static Result writeToPublicDownloads(String name, byte[] bytes) {
        try {
            File directory = Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS);
            if (directory == null) {
                return Result.failed("没有公共下载目录");
            }
            if (!directory.isDirectory() && !directory.mkdirs()) {
                return Result.failed("无法创建公共下载目录");
            }
            File target = new File(directory, name);
            try (FileOutputStream output = new FileOutputStream(target)) {
                output.write(bytes);
            }
            return Result.exported(target.getAbsolutePath());
        } catch (Exception | LinkageError error) {
            return Result.failed("公共下载目录：" + describe(error));
        }
    }

    private static Result writeToHostExternalFiles(Context context, String name, byte[] bytes) {
        try {
            File directory = context.getExternalFilesDir(null);
            if (directory == null) {
                return Result.failed("宿主外部目录不可用");
            }
            if (!directory.isDirectory() && !directory.mkdirs()) {
                return Result.failed("无法创建宿主外部目录");
            }
            File target = new File(directory, name);
            try (FileOutputStream output = new FileOutputStream(target)) {
                output.write(bytes);
            }
            return Result.exported(target.getAbsolutePath());
        } catch (Exception | LinkageError error) {
            return Result.failed("宿主外部目录：" + describe(error));
        }
    }

    private static String stamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
    }
}
