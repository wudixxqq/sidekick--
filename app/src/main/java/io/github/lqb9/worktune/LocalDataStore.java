package io.github.lqb9.worktune;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public final class LocalDataStore {
    private static final String PREFERENCES = "worktune.local-state.v1";
    private static final String DIAGNOSTIC_JSON = "diagnostic.json";
    private static final String DIAGNOSTIC_TIME = "diagnostic.time";
    private static final String PHOTO_FILE = "selected-photo.bin";
    private static final long MAX_PHOTO_BYTES = 25L * 1024L * 1024L;

    private LocalDataStore() {
    }

    public static void saveDiagnostic(Context context, String report) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putString(DIAGNOSTIC_JSON, report)
                .putLong(DIAGNOSTIC_TIME, System.currentTimeMillis())
                .apply();
    }

    public static String latestDiagnostic(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .getString(DIAGNOSTIC_JSON, null);
    }

    public static long latestDiagnosticTime(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .getLong(DIAGNOSTIC_TIME, 0L);
    }

    public static boolean hasPhoto(Context context) {
        File file = photoFile(context);
        return file.isFile() && file.length() > 0;
    }

    public static File photoFile(Context context) {
        return new File(context.getFilesDir(), PHOTO_FILE);
    }

    static File photoImportFile(Context context) {
        return new File(context.getFilesDir(), PHOTO_FILE + ".import");
    }

    static void commitPhotoImport(Context context) throws IOException {
        commitPhotoFile(photoImportFile(context), photoFile(context));
    }

    public static void importPhoto(Context context, Uri source) throws IOException {
        File destination = photoFile(context);
        File temporary = new File(context.getFilesDir(), PHOTO_FILE + ".tmp");
        long total = 0;
        try (InputStream input = context.getContentResolver().openInputStream(source);
             OutputStream output = new FileOutputStream(temporary, false)) {
            if (input == null) {
                throw new IOException("Unable to open selected image");
            }
            byte[] buffer = new byte[128 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > MAX_PHOTO_BYTES) {
                    throw new IOException("Selected image exceeds 25 MiB");
                }
                output.write(buffer, 0, read);
            }
        } catch (IOException error) {
            temporary.delete();
            throw error;
        }

        commitPhotoFile(temporary, destination);
    }

    private static void commitPhotoFile(File temporary, File destination) throws IOException {
        if (!temporary.isFile() || temporary.length() <= 0
                || temporary.length() > MAX_PHOTO_BYTES) {
            temporary.delete();
            throw new IOException("Selected image exceeds the allowed size");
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
            throw new IOException("Selected file is not a supported image");
        }
        if (destination.exists() && !destination.delete()) {
            temporary.delete();
            throw new IOException("Unable to replace the previous image");
        }
        if (!temporary.renameTo(destination)) {
            temporary.delete();
            throw new IOException("Unable to commit the selected image");
        }
    }
}
