package io.github.lqb9.worktune.resolver;

import android.content.Context;
import android.content.SharedPreferences;

public final class ResolutionCache {
    private static final String FILE_NAME = "worktune.resolver.cache.v1";
    private static final String SCHEMA = "1";

    private final SharedPreferences preferences;
    private final String namespace;

    public ResolutionCache(Context context, ApkIdentity identity) {
        preferences = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE);
        namespace = SCHEMA + "." + identity.cacheNamespace() + ".";
    }

    public ResolvedMethod load(String featureId) {
        String key = key(featureId);
        String value = preferences.getString(key, null);
        if (value == null) {
            return null;
        }
        try {
            return ResolvedMethod.fromJson(value);
        } catch (Exception error) {
            preferences.edit().remove(key).apply();
            return null;
        }
    }

    public void save(String featureId, ResolvedMethod method) {
        try {
            preferences.edit().putString(key(featureId), method.toJson()).apply();
        } catch (Exception ignored) {
            // Cache failure must never affect the host process.
        }
    }

    public void remove(String featureId) {
        preferences.edit().remove(key(featureId)).apply();
    }

    private String key(String featureId) {
        return namespace + featureId;
    }
}
