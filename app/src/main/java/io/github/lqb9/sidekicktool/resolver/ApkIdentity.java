package io.github.lqb9.sidekicktool.resolver;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class ApkIdentity {
    // Generic name on purpose: this store lives in the hooked target's own private
    // directory, where any code in that process can list the preference names.
    private static final String FINGERPRINT_CACHE = "local.apk_digests.v1";
    private static final String LEGACY_FINGERPRINT_CACHE =
            "sidekick-tool.apk.content-digests.v1";

    private final String packageName;
    private final long versionCode;
    private final String versionName;
    private final String fingerprint;
    private final String sourcePath;
    private final List<String> sourcePaths;

    // Package-private rather than private so ApkIdentityCacheKeyTest can build an
    // identity without a Context and pin the cache namespace format. Callers
    // outside this package still go through from(Context).
    ApkIdentity(
            String packageName,
            long versionCode,
            String versionName,
            String fingerprint,
            String sourcePath,
            List<String> sourcePaths) {
        this.packageName = packageName;
        this.versionCode = versionCode;
        this.versionName = versionName;
        this.fingerprint = fingerprint;
        this.sourcePath = sourcePath;
        this.sourcePaths = Collections.unmodifiableList(new ArrayList<>(sourcePaths));
    }

    public static ApkIdentity from(Context context) throws Exception {
        String packageName = context.getPackageName();
        PackageInfo info = context.getPackageManager().getPackageInfo(packageName, 0);
        long versionCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? info.getLongVersionCode()
                : info.versionCode;

        String sourcePath = context.getApplicationInfo().sourceDir;
        if (sourcePath == null) {
            throw new IllegalStateException("Target base APK path is unavailable");
        }

        List<String> paths = new ArrayList<>();
        paths.add(sourcePath);
        String[] splitPaths = context.getApplicationInfo().splitSourceDirs;
        if (splitPaths != null) {
            List<String> orderedSplits = new ArrayList<>(Arrays.asList(splitPaths));
            orderedSplits.removeAll(Collections.singleton(null));
            Collections.sort(orderedSplits);
            for (String splitPath : orderedSplits) {
                if (!paths.contains(splitPath)) {
                    paths.add(splitPath);
                }
            }
        }

        SharedPreferences digestCache = context.getSharedPreferences(
                FINGERPRINT_CACHE, Context.MODE_PRIVATE);
        StringBuilder identity = new StringBuilder(packageName)
                .append('|')
                .append(versionCode);
        for (int i = 0; i < paths.size(); i++) {
            String path = paths.get(i);
            File file = new File(path);
            if (!file.isFile() || !file.canRead()) {
                throw new IllegalStateException("Target APK source is unreadable");
            }
            String digest = cachedContentDigest(digestCache, file);
            identity.append('|')
                    .append(i)
                    .append(':')
                    .append(file.length())
                    .append(':')
                    .append(digest);
        }

        return new ApkIdentity(
                packageName,
                versionCode,
                info.versionName == null ? "unknown" : info.versionName,
                FileDigests.sha256(identity.toString()),
                sourcePath,
                paths);
    }

    private static String cachedContentDigest(
            SharedPreferences cache,
            File file) throws Exception {
        String pathKey = FileDigests.sha256(file.getAbsolutePath());
        String metadata = file.length() + ":" + file.lastModified();
        String digest = cache.getString(pathKey + ".digest", null);
        if (metadata.equals(cache.getString(pathKey + ".metadata", null))
                && digest != null
                && digest.length() == 64) {
            return digest;
        }
        digest = FileDigests.sha256(file);
        cache.edit()
                .putString(pathKey + ".metadata", metadata)
                .putString(pathKey + ".digest", digest)
                .apply();
        return digest;
    }

    public String packageName() {
        return packageName;
    }

    public long versionCode() {
        return versionCode;
    }

    public String versionName() {
        return versionName;
    }

    public String fingerprint() {
        return fingerprint;
    }

    public String sourcePath() {
        return sourcePath;
    }

    public List<String> sourcePaths() {
        return sourcePaths;
    }

    public String cacheNamespace() {
        return packageName + ":" + versionCode + ":" + fingerprint;
    }

    /**
     * Drops the pre-1.0.2 digest store. It is only a cache, so discarding it costs one
     * extra round of hashing and avoids leaving a self-naming file behind.
     */
    public static void deleteLegacyStore(Context context) {
        try {
            context.deleteSharedPreferences(LEGACY_FINGERPRINT_CACHE);
        } catch (RuntimeException ignored) {
            // Best effort.
        }
    }
}
