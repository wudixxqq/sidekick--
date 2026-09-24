package io.github.lqb9.sidekicktool.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;

/**
 * The counters are process-wide state, which makes "installed" and "actually fired"
 * distinguishable on a device. Their shape is pinned so a future hook cannot quietly
 * start reporting under a key the panel does not read.
 */
public final class RuntimeTallyTest {

    @Before
    public void reset() {
        RuntimeTally.reset();
    }

    @Test
    public void hitsStartAtZeroForEveryCataloguedFeature() {
        for (String featureId : FeatureCatalog.featureIds()) {
            assertEquals(0L, RuntimeTally.hits(featureId));
        }
        assertEquals(0L, RuntimeTally.hits("not_a_feature"));
    }

    @Test
    public void hitsAccumulatePerFeature() {
        RuntimeTally.hit(FeatureCatalog.SYSTEM_LOCATION);
        RuntimeTally.hit(FeatureCatalog.SYSTEM_LOCATION);
        RuntimeTally.hit(FeatureCatalog.TABLET_MODE);
        assertEquals(2L, RuntimeTally.hits(FeatureCatalog.SYSTEM_LOCATION));
        assertEquals(1L, RuntimeTally.hits(FeatureCatalog.TABLET_MODE));
        assertEquals(0L, RuntimeTally.hits(FeatureCatalog.VOICE_FORWARD));
    }

    @Test
    public void aSampleAlsoCountsAsAHit() {
        RuntimeTally.sample(FeatureCatalog.SYSTEM_LOCATION, "26.5, 106.8");
        assertEquals(1L, RuntimeTally.hits(FeatureCatalog.SYSTEM_LOCATION));
        assertEquals("26.5, 106.8", RuntimeTally.allSamples().get(FeatureCatalog.SYSTEM_LOCATION));
    }

    @Test
    public void anEmptySampleStillCountsButKeepsNoValue() {
        RuntimeTally.sample(FeatureCatalog.SYSTEM_LOCATION, "");
        assertEquals(1L, RuntimeTally.hits(FeatureCatalog.SYSTEM_LOCATION));
        assertNull(RuntimeTally.allSamples().get(FeatureCatalog.SYSTEM_LOCATION));
    }

    @Test
    public void notesAreNotCounters() {
        RuntimeTally.note(WifiIdentityHook.NOTE_SCAN, "已补充");
        assertEquals("已补充", RuntimeTally.note(WifiIdentityHook.NOTE_SCAN));
        assertNull(RuntimeTally.note(WifiIdentityHook.NOTE_FIELDS));
        assertTrue(RuntimeTally.allHits().containsKey(FeatureCatalog.WIFI_IDENTITY));
        assertEquals(0L, RuntimeTally.hits(FeatureCatalog.WIFI_IDENTITY));
    }

    @Test
    public void hitSnapshotFollowsCatalogueOrder() {
        Map<String, Long> snapshot = RuntimeTally.allHits();
        assertEquals(FeatureCatalog.featureIds(), List.copyOf(snapshot.keySet()));
    }

    @Test
    public void resetClearsCountersSamplesAndNotes() {
        RuntimeTally.sample(FeatureCatalog.SYSTEM_LOCATION, "1.0, 2.0");
        RuntimeTally.note(WifiIdentityHook.NOTE_SCAN, "已补充");
        RuntimeTally.reset();
        assertEquals(0L, RuntimeTally.hits(FeatureCatalog.SYSTEM_LOCATION));
        assertTrue(RuntimeTally.allSamples().isEmpty());
        assertNull(RuntimeTally.note(WifiIdentityHook.NOTE_SCAN));
    }

    @Test
    public void samplesAndNotesAreCopiesOfTheLiveMaps() {
        RuntimeTally.sample(FeatureCatalog.SYSTEM_LOCATION, "1.0, 2.0");
        Map<String, String> samples = RuntimeTally.allSamples();
        samples.clear();
        assertEquals(1, RuntimeTally.allSamples().size());
    }
}
