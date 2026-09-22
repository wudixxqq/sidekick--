package io.github.lqb9.sidekicktool.hook;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Minimal in-memory {@link SharedPreferences} used to exercise the read-through
 * preference facade without an Android runtime.
 *
 * <p>It deliberately models two things the production code depends on: reads that
 * can start failing (the remote snapshot going away, which must degrade to the
 * caller's default rather than propagate), and listener registration, which the
 * facade uses to keep the framework subscription alive.</p>
 */
class FakeSharedPreferences implements SharedPreferences {
    private final Map<String, Object> values = new LinkedHashMap<>();
    private final Set<OnSharedPreferenceChangeListener> listeners = new LinkedHashSet<>();
    private final List<String> events = new ArrayList<>();
    private boolean readsFail;
    private int registrationCount;
    private int unregistrationCount;

    FakeSharedPreferences put(String key, Object value) {
        values.put(key, value);
        return this;
    }

    /** Makes every subsequent read throw, as an unavailable remote snapshot does. */
    FakeSharedPreferences failReads() {
        this.readsFail = true;
        return this;
    }

    int registrationCount() {
        return registrationCount;
    }

    int unregistrationCount() {
        return unregistrationCount;
    }

    Set<OnSharedPreferenceChangeListener> listeners() {
        return new LinkedHashSet<>(listeners);
    }

    /** Delivers a change notification to whoever registered. */
    void notifyChanged(String key) {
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
        throw new UnsupportedOperationException("fake values are set through put()");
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
}
