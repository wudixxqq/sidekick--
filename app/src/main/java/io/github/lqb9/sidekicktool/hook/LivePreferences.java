package io.github.lqb9.sidekicktool.hook;

import android.content.SharedPreferences;
import android.os.Bundle;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Read-through preferences for the hooked process.
 *
 * <p>The Modern API delivers later remote-preference changes only while a listener is
 * registered. The strong listener below keeps that subscription alive. Values accepted by the
 * in-host quick settings are also overlaid immediately, so a feature does not need to wait for a
 * framework round trip before it becomes active in the current process.</p>
 */
final class LivePreferences implements SharedPreferences {
    private final SharedPreferences remote;
    private volatile SharedPreferences persistent;
    private final Map<String, Object> localValues = new ConcurrentHashMap<>();
    private final Set<OnSharedPreferenceChangeListener> listeners =
            new CopyOnWriteArraySet<>();
    private final OnSharedPreferenceChangeListener remoteListener;
    private final OnSharedPreferenceChangeListener persistentListener;
    private final boolean remoteListenerRegistered;

    LivePreferences(SharedPreferences remote) {
        this.remote = remote;
        remoteListener = (preferences, key) -> {
            if (key == null) {
                localValues.clear();
            } else {
                localValues.remove(key);
            }
            notifyListeners(key);
        };
        persistentListener = (preferences, key) -> {
            if (key == null) {
                localValues.clear();
            } else {
                localValues.remove(key);
            }
            notifyListeners(key);
        };
        boolean registered = false;
        try {
            remote.registerOnSharedPreferenceChangeListener(remoteListener);
            registered = true;
        } catch (RuntimeException ignored) {
            // The initial snapshot remains usable; diagnostics expose the missing subscription.
        }
        remoteListenerRegistered = registered;
    }

    void attachPersistent(SharedPreferences preferences) {
        if (preferences == null || persistent == preferences) {
            return;
        }
        SharedPreferences previous = persistent;
        if (previous != null) {
            try {
                previous.unregisterOnSharedPreferenceChangeListener(persistentListener);
            } catch (RuntimeException ignored) {
                // The new target-local store can still be attached.
            }
        }
        persistent = preferences;
        try {
            preferences.registerOnSharedPreferenceChangeListener(persistentListener);
        } catch (RuntimeException ignored) {
            // Direct reads remain available even when listener registration is unavailable.
        }
    }

    void applyAcceptedUpdate(Bundle values) {
        for (String key : values.keySet()) {
            Object value = values.get(key);
            if (value instanceof Boolean || value instanceof String) {
                localValues.put(key, value);
                notifyListeners(key);
            }
        }
    }

    boolean remoteListenerRegistered() {
        return remoteListenerRegistered;
    }

    boolean persistentAttached() {
        return persistent != null;
    }

    @Override
    public Map<String, ?> getAll() {
        Map<String, Object> values = new HashMap<>();
        try {
            values.putAll(remote.getAll());
        } catch (RuntimeException ignored) {
            // Retain any locally accepted values if the remote snapshot becomes unavailable.
        }
        SharedPreferences stored = persistent;
        if (stored != null) {
            try {
                values.putAll(stored.getAll());
            } catch (RuntimeException ignored) {
                // Retain the remote snapshot and session overlay.
            }
        }
        values.putAll(localValues);
        return values;
    }

    @Override
    public String getString(String key, String defaultValue) {
        Object local = localValues.get(key);
        if (localValues.containsKey(key)) {
            return local instanceof String ? (String) local : defaultValue;
        }
        SharedPreferences stored = persistent;
        if (stored != null) {
            try {
                if (stored.contains(key)) {
                    return stored.getString(key, defaultValue);
                }
            } catch (RuntimeException ignored) {
                // Fall through to the module preference snapshot.
            }
        }
        try {
            return remote.getString(key, defaultValue);
        } catch (RuntimeException ignored) {
            return defaultValue;
        }
    }

    @Override
    public Set<String> getStringSet(String key, Set<String> defaultValues) {
        Object local = localValues.get(key);
        if (localValues.containsKey(key)) {
            if (local instanceof Set<?>) {
                Set<String> copy = new HashSet<>();
                for (Object item : (Set<?>) local) {
                    if (item instanceof String) {
                        copy.add((String) item);
                    }
                }
                return copy;
            }
            return defaultValues;
        }
        SharedPreferences stored = persistent;
        if (stored != null) {
            try {
                if (stored.contains(key)) {
                    Set<String> values = stored.getStringSet(key, defaultValues);
                    return values == null ? null : new HashSet<>(values);
                }
            } catch (RuntimeException ignored) {
                // Fall through to the module preference snapshot.
            }
        }
        try {
            Set<String> values = remote.getStringSet(key, defaultValues);
            return values == null ? null : new HashSet<>(values);
        } catch (RuntimeException ignored) {
            return defaultValues;
        }
    }

    @Override
    public int getInt(String key, int defaultValue) {
        Object local = localValues.get(key);
        if (localValues.containsKey(key)) {
            return local instanceof Integer ? (Integer) local : defaultValue;
        }
        SharedPreferences stored = persistent;
        if (stored != null) {
            try {
                if (stored.contains(key)) {
                    return stored.getInt(key, defaultValue);
                }
            } catch (RuntimeException ignored) {
                // Fall through to the module preference snapshot.
            }
        }
        try {
            return remote.getInt(key, defaultValue);
        } catch (RuntimeException ignored) {
            return defaultValue;
        }
    }

    @Override
    public long getLong(String key, long defaultValue) {
        Object local = localValues.get(key);
        if (localValues.containsKey(key)) {
            return local instanceof Long ? (Long) local : defaultValue;
        }
        SharedPreferences stored = persistent;
        if (stored != null) {
            try {
                if (stored.contains(key)) {
                    return stored.getLong(key, defaultValue);
                }
            } catch (RuntimeException ignored) {
                // Fall through to the module preference snapshot.
            }
        }
        try {
            return remote.getLong(key, defaultValue);
        } catch (RuntimeException ignored) {
            return defaultValue;
        }
    }

    @Override
    public float getFloat(String key, float defaultValue) {
        Object local = localValues.get(key);
        if (localValues.containsKey(key)) {
            return local instanceof Float ? (Float) local : defaultValue;
        }
        SharedPreferences stored = persistent;
        if (stored != null) {
            try {
                if (stored.contains(key)) {
                    return stored.getFloat(key, defaultValue);
                }
            } catch (RuntimeException ignored) {
                // Fall through to the module preference snapshot.
            }
        }
        try {
            return remote.getFloat(key, defaultValue);
        } catch (RuntimeException ignored) {
            return defaultValue;
        }
    }

    @Override
    public boolean getBoolean(String key, boolean defaultValue) {
        Object local = localValues.get(key);
        if (localValues.containsKey(key)) {
            return local instanceof Boolean ? (Boolean) local : defaultValue;
        }
        SharedPreferences stored = persistent;
        if (stored != null) {
            try {
                if (stored.contains(key)) {
                    return stored.getBoolean(key, defaultValue);
                }
            } catch (RuntimeException ignored) {
                // Fall through to the module preference snapshot.
            }
        }
        try {
            return remote.getBoolean(key, defaultValue);
        } catch (RuntimeException ignored) {
            return defaultValue;
        }
    }

    @Override
    public boolean contains(String key) {
        if (localValues.containsKey(key)) {
            return true;
        }
        SharedPreferences stored = persistent;
        if (stored != null) {
            try {
                if (stored.contains(key)) {
                    return true;
                }
            } catch (RuntimeException ignored) {
                // Fall through to the module preference snapshot.
            }
        }
        try {
            return remote.contains(key);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    @Override
    public Editor edit() {
        throw new UnsupportedOperationException("Hooked-process preferences are read-only");
    }

    @Override
    public void registerOnSharedPreferenceChangeListener(
            OnSharedPreferenceChangeListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    @Override
    public void unregisterOnSharedPreferenceChangeListener(
            OnSharedPreferenceChangeListener listener) {
        listeners.remove(listener);
    }

    private void notifyListeners(String key) {
        for (OnSharedPreferenceChangeListener listener : listeners) {
            listener.onSharedPreferenceChanged(this, key);
        }
    }
}
