package io.github.lqb9.sidekicktool.testing;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Minimal in-memory {@link SharedPreferences} shared by the unit tests that need to
 * exercise read-through preference and cache code without an Android runtime.
 *
 * <p>It deliberately models two things the production code depends on: reads that
 * can start failing (a preference source going away, which must degrade to the
 * caller's default rather than propagate), and listener registration, which the
 * read-through facade uses to keep the framework subscription alive.</p>
 */
public class FakeSharedPreferences implements SharedPreferences {
    private final Map<String, Object> values = new LinkedHashMap<>();
    private final Set<OnSharedPreferenceChangeListener> listeners = new LinkedHashSet<>();
    private final List<String> events = new ArrayList<>();
    private boolean readsFail;
    private int registrationCount;
    private int unregistrationCount;

    public FakeSharedPreferences put(String key, Object value) {
        values.put(key, value);
        return this;
    }

    /** Makes every subsequent read throw, as an unavailable source would. */
    public FakeSharedPreferences failReads() {
        this.readsFail = true;
        return this;
    }

    public int registrationCount() {
        return registrationCount;
    }

    public int unregistrationCount() {
        return unregistrationCount;
    }

    public Set<OnSharedPreferenceChangeListener> listeners() {
        return new LinkedHashSet<>(listeners);
    }

    /** Snapshot of the keys currently held, in insertion order. */
    public Set<String> keys() {
        return new LinkedHashSet<>(values.keySet());
    }

    /** Delivers a change notification to whoever registered. */
    public void notifyChanged(String key) {
        events.add(key);
        for (OnSharedPreferenceChangeListener listener : new ArrayList<>(listeners)) {
            listener.onSharedPreferenceChanged(this, key);
        }
    }

    @Override
    public Map<String, ?> getAll() {
        checkReadable();
        return new LinkedHashMap<>(values);
    }

    @Override
    public String getString(String key, String defaultValue) {
        checkReadable();
        Object value = values.get(key);
        return value instanceof String ? (String) value : defaultValue;
    }

    @Override
    public Set<String> getStringSet(String key, Set<String> defaultValues) {
        checkReadable();
        Object value = values.get(key);
        if (!(value instanceof Set<?>)) {
            return defaultValues;
        }
        Set<String> copy = new LinkedHashSet<>();
        for (Object item : (Set<?>) value) {
            if (item instanceof String) {
                copy.add((String) item);
            }
        }
        return copy;
    }

    @Override
    public int getInt(String key, int defaultValue) {
        checkReadable();
        Object value = values.get(key);
        return value instanceof Integer ? (Integer) value : defaultValue;
    }

    @Override
    public long getLong(String key, long defaultValue) {
        checkReadable();
        Object value = values.get(key);
        return value instanceof Long ? (Long) value : defaultValue;
    }

    @Override
    public float getFloat(String key, float defaultValue) {
        checkReadable();
        Object value = values.get(key);
        return value instanceof Float ? (Float) value : defaultValue;
    }

    @Override
    public boolean getBoolean(String key, boolean defaultValue) {
        checkReadable();
        Object value = values.get(key);
        return value instanceof Boolean ? (Boolean) value : defaultValue;
    }

    @Override
    public boolean contains(String key) {
        checkReadable();
        return values.containsKey(key);
    }

    @Override
    public Editor edit() {
        return new FakeEditor();
    }

    @Override
    public void registerOnSharedPreferenceChangeListener(
            OnSharedPreferenceChangeListener listener) {
        registrationCount++;
        listeners.add(listener);
    }

    @Override
    public void unregisterOnSharedPreferenceChangeListener(
            OnSharedPreferenceChangeListener listener) {
        unregistrationCount++;
        listeners.remove(listener);
    }

    private void checkReadable() {
        if (readsFail) {
            throw new IllegalStateException("preference source unavailable");
        }
    }

    /**
     * Buffers changes and applies them on {@code commit()}/{@code apply()}, so code
     * under test can store and evict values exactly as it does against a real store.
     */
    private final class FakeEditor implements Editor {
        private final Map<String, Object> pending = new LinkedHashMap<>();
        private final Set<String> removed = new LinkedHashSet<>();
        private boolean cleared;

        @Override
        public Editor putString(String key, String value) {
            return stage(key, value);
        }

        @Override
        public Editor putStringSet(String key, Set<String> value) {
            return stage(key, value == null ? null : new LinkedHashSet<>(value));
        }

        @Override
        public Editor putInt(String key, int value) {
            return stage(key, value);
        }

        @Override
        public Editor putLong(String key, long value) {
            return stage(key, value);
        }

        @Override
        public Editor putFloat(String key, float value) {
            return stage(key, value);
        }

        @Override
        public Editor putBoolean(String key, boolean value) {
            return stage(key, value);
        }

        @Override
        public Editor remove(String key) {
            removed.add(key);
            pending.remove(key);
            return this;
        }

        @Override
        public Editor clear() {
            cleared = true;
            pending.clear();
            return this;
        }

        @Override
        public boolean commit() {
            apply();
            return true;
        }

        @Override
        public void apply() {
            if (cleared) {
                values.clear();
            }
            for (String key : removed) {
                values.remove(key);
            }
            values.putAll(pending);
            pending.clear();
            removed.clear();
            cleared = false;
        }

        private Editor stage(String key, Object value) {
            pending.put(key, value);
            removed.remove(key);
            return this;
        }
    }
}
