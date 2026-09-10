package io.github.lqb9.worktune.resolver;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class ApkIdentity {
    private final String packageName;
    private final long versionCode;
    private final String fingerprint;
    private final String sourcePath;
    private final List<String> sourcePaths;

    private ApkIdentity(
            String packageName,
            long versionCode,
            String fingerprint,
            String sourcePath,
            List<String> sourcePaths) {
        this.packageName = packageName;
        this.versionCode = versionCode;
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

        StringBuilder identity = new StringBuilder(packageName)
                .append('|')
                .append(versionCode);
        List<String> fingerprintPaths = new ArrayList<>(paths);
        Collections.sort(fingerprintPaths);
        for (String path : fingerprintPaths) {
            File file = new File(path);
            identity.append('|')
                    .append(path)
                    .append(':')
                    .append(file.length())
                    .append(':')
                    .append(file.lastModified());
        }

        return new ApkIdentity(
                packageName,
                versionCode,
                sha256(identity.toString()),
                sourcePath,
                paths);
    }

    private static String sha256(String value) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder(digest.length * 2);
        for (byte item : digest) {
            out.append(String.format("%02x", item & 0xff));
        }
        return out.toString();
    }

    public String packageName() {
        return packageName;
    }

    public long versionCode() {
        return versionCode;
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
}
