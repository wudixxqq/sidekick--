package io.github.lqb9.sidekicktool.resolver;

import android.content.Context;
import android.content.SharedPreferences;

public final class ResolutionCache {
    private static final String FILE_NAME = "sidekick-tool.resolver.cache.v10";
    private static final String SCHEMA = "10";

    private final SharedPreferences preferences;
    private final String namespace;

    public ResolutionCache(Context context, ApkIdentity identity) {
        this(context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE), identity);
    }

    // Package-private so ResolutionCacheTest can supply a fake store instead of a
    // Context and assert the key layout, the feature-id guard and the corrupt-entry
    // path without an Android runtime.
    ResolutionCache(SharedPreferences preferences, ApkIdentity identity) {
        this.preferences = preferences;
        namespace = SCHEMA + "." + identity.cacheNamespace() + ".";
    }

    public ResolvedFeature load(String featureId) {
        String key = key(featureId);
        String value = preferences.getString(key, null);
        if (value == null) {
            return null;
        }
        try {
            ResolvedFeature feature = ResolvedFeature.fromJson(value);
            return featureId.equals(feature.featureId()) ? feature : null;
        } catch (Exception error) {
            preferences.edit().remove(key).apply();
            return null;
        }
    }

    public void save(String featureId, ResolvedFeature feature) {
        try {
            preferences.edit().putString(key(featureId), feature.toJson()).apply();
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
