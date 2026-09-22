package io.github.lqb9.sidekicktool.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.testing.FakeSharedPreferences;

/**
 * Covers the read path every hook callback depends on.
 *
 * <p>{@link PreferenceChecks} is the fail-safe boundary: when a preference source
 * is missing or starts throwing, the answer must be "disabled", never an
 * exception into hooked target code.</p>
 *
 * <p>{@link LivePreferences} is the three-layer read-through facade. Its
 * precedence (in-process overlay, then the target-local store, then the framework
 * remote snapshot) decides which value a feature actually sees, and the facade is
 * intentionally read-only because a second writer would fork cross-process
 * state.</p>
 */
public final class PreferenceFallbackTest {

    private static final String KEY = FeaturePreferences.KEY_QUICK_MENU;

    // ---- PreferenceChecks: fail-safe gating ----------------------------------

    @Test
    public void absentPreferenceSourceMeansDisabled() {
        assertFalse(PreferenceChecks.enabled(null, KEY));
    }

    @Test
    public void unsetKeyFallsBackToDisabled() {
        assertFalse(PreferenceChecks.enabled(new FakeSharedPreferences(), KEY));
    }

    @Test
    public void storedTrueIsReported() {
        SharedPreferencesSpy spy = new SharedPreferencesSpy(true);
        assertTrue(PreferenceChecks.enabled(spy, KEY));
        assertEquals(KEY, spy.lastKey);
        assertFalse("the default passed down must be false", spy.lastDefault);
    }

    @Test
    public void throwingPreferenceSourceMeansDisabled() {
        assertFalse(PreferenceChecks.enabled(new FakeSharedPreferences().failReads(), KEY));
    }

    // ---- LivePreferences: precedence -----------------------------------------

    @Test
    public void remoteSnapshotIsUsedWhenNothingElseIsAttached() {
        LivePreferences preferences = new LivePreferences(
                new FakeSharedPreferences().put(KEY, true));
        assertTrue(preferences.getBoolean(KEY, false));
        assertFalse(preferences.persistentAttached());
    }

    @Test
    public void targetLocalStoreShadowsTheRemoteSnapshot() {
        LivePreferences preferences = new LivePreferences(
                new FakeSharedPreferences().put(KEY, true));
        preferences.attachPersistent(new FakeSharedPreferences().put(KEY, false));
        assertTrue(preferences.persistentAttached());
        assertFalse("target-local store must win over the remote snapshot",
                preferences.getBoolean(KEY, false));
    }

    @Test
    public void remoteSnapshotIsUsedWhenTargetLocalStoreHasNoEntry() {
        LivePreferences preferences = new LivePreferences(
                new FakeSharedPreferences().put(KEY, true));
        preferences.attachPersistent(new FakeSharedPreferences());
        assertTrue(preferences.getBoolean(KEY, false));
    }

    @Test
    public void defaultIsReturnedWhenNeitherLayerHasTheKey() {
        LivePreferences preferences = new LivePreferences(new FakeSharedPreferences());
        assertFalse(preferences.getBoolean(KEY, false));
        assertTrue(preferences.getBoolean(KEY, true));
        assertEquals(7, preferences.getInt("missing", 7));
        assertEquals("fallback", preferences.getString("missing", "fallback"));
    }

    @Test
    public void containsFollowsTheSamePrecedence() {
        LivePreferences preferences = new LivePreferences(
                new FakeSharedPreferences().put("only_remote", true));
        preferences.attachPersistent(new FakeSharedPreferences().put("only_local", true));
        assertTrue(preferences.contains("only_remote"));
        assertTrue(preferences.contains("only_local"));
        assertFalse(preferences.contains("neither"));
    }

    /** A dying remote snapshot must degrade to the caller's default, not throw. */
    @Test
    public void unreadableRemoteDegradesToDefaults() {
        FakeSharedPreferences remote = new FakeSharedPreferences().put(KEY, true);
        LivePreferences preferences = new LivePreferences(remote);
        remote.failReads();
        assertTrue("must fall back to the supplied default",
                preferences.getBoolean(KEY, true));
        assertFalse(preferences.getBoolean(KEY, false));
        assertEquals(3, preferences.getInt("missing", 3));
        assertFalse(preferences.contains(KEY));
        assertTrue(preferences.getAll().isEmpty());
    }

    @Test
    public void unreadableTargetLocalStoreFallsBackToRemote() {
        LivePreferences preferences = new LivePreferences(
                new FakeSharedPreferences().put(KEY, true));
        preferences.attachPersistent(new FakeSharedPreferences().failReads());
        assertTrue(preferences.getBoolean(KEY, false));
    }

    // ---- LivePreferences: subscription and read-only contract ----------------

    @Test
    public void strongRemoteListenerIsRegisteredAtConstruction() {
        FakeSharedPreferences remote = new FakeSharedPreferences();
        LivePreferences preferences = new LivePreferences(remote);
        assertTrue(preferences.remoteListenerRegistered());
        assertEquals(1, remote.registrationCount());
        assertEquals(1, remote.listeners().size());
    }

    @Test
    public void persistentListenerIsRegisteredAndSwappedOnReattach() {
        LivePreferences preferences = new LivePreferences(new FakeSharedPreferences());
        FakeSharedPreferences first = new FakeSharedPreferences();
        FakeSharedPreferences second = new FakeSharedPreferences();

        preferences.attachPersistent(first);
        assertEquals(1, first.registrationCount());

        preferences.attachPersistent(second);
        assertEquals(1, second.registrationCount());
        assertEquals("the replaced store must be unsubscribed",
                1, first.unregistrationCount());
    }

    @Test
    public void reattachingTheSameStoreTwiceDoesNotResubscribe() {
        LivePreferences preferences = new LivePreferences(new FakeSharedPreferences());
        FakeSharedPreferences local = new FakeSharedPreferences();
        preferences.attachPersistent(local);
        preferences.attachPersistent(local);
        assertEquals(1, local.registrationCount());
    }

    @Test
    public void readOnlyFacadeRefusesToProduceAnEditor() {
        LivePreferences preferences = new LivePreferences(new FakeSharedPreferences());
        UnsupportedOperationException error = assertThrows(
                UnsupportedOperationException.class, preferences::edit);
        assertEquals("Hooked-process preferences are read-only", error.getMessage());
    }

    // ---- LivePreferences: collection reads -----------------------------------

    @Test
    public void stringSetReadsAreDefensiveCopies() {
        Set<String> stored = new HashSet<>();
        stored.add("one");
        LivePreferences preferences = new LivePreferences(
                new FakeSharedPreferences().put("set", stored));

        Set<String> first = preferences.getStringSet("set", Set.of());
        assertEquals(Set.of("one"), first);
        first.add("injected");
        assertEquals("mutating the result must not reach the backing store",
                Set.of("one"), preferences.getStringSet("set", Set.of()));
    }

    @Test
    public void absentStringSetReturnsTheCallerDefault() {
        LivePreferences preferences = new LivePreferences(new FakeSharedPreferences());
        Set<String> fallback = Set.of("fallback");
        assertEquals(fallback, preferences.getStringSet("missing", fallback));
    }

    @Test
    public void nullValuesAreReportedAsNullRatherThanDefaults() {
        LivePreferences preferences = new LivePreferences(new FakeSharedPreferences());
        assertNull(preferences.getStringSet("missing", null));
    }

    /** Records how {@link PreferenceChecks} calls the source. */
    private static final class SharedPreferencesSpy extends FakeSharedPreferences {
        private final boolean value;
        private String lastKey;
        private boolean lastDefault;

        private SharedPreferencesSpy(boolean value) {
            this.value = value;
        }

        @Override
        public boolean getBoolean(String key, boolean defaultValue) {
            this.lastKey = key;
            this.lastDefault = defaultValue;
            return value;
        }
    }
}
