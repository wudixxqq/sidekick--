package io.github.lqb9.sidekicktool.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;

/**
 * Pins two contracts that the diagnostics rely on.
 *
 * <p>First, the per-feature hook budget. {@code docs/architecture.md} claimed 38
 * total after the code had already moved to 45, and the mismatch survived a
 * release; asserting the numbers here makes that drift impossible to reintroduce
 * silently. The total is deliberately unchanged while the distribution moved:
 * {@code anti_revoke} gave up its badge hook and {@code wifi_identity} gained the
 * scan-list repair, so 45 still holds and the pin below is what proves it.</p>
 *
 * <p>Second, {@link HookInstallResult#successful()} is the single gate behind
 * "requested hooks installed", and the diagnostic report aggregates it. A result
 * must only count as successful when nothing failed <em>and</em> the framework
 * really returned the expected number of handles.</p>
 */
public final class HookContractTest {

    /** Expected HookHandle count per feature, matching docs/compatibility.md. */
    private static final Map<String, Integer> EXPECTED = new LinkedHashMap<>();

    static {
        EXPECTED.put(FeatureCatalog.SYSTEM_LOCATION, 3);
        EXPECTED.put(FeatureCatalog.TENCENT_LOCATION, 6);
        EXPECTED.put(FeatureCatalog.WIFI_IDENTITY, 5);
        EXPECTED.put(FeatureCatalog.QUICK_MENU, 9);
        EXPECTED.put(FeatureCatalog.CHAT_WATERMARK, 1);
        EXPECTED.put(FeatureCatalog.PHOTO_REPLACEMENT, 8);
        EXPECTED.put(FeatureCatalog.READ_RECEIPT_GUARD, 7);
        EXPECTED.put(FeatureCatalog.ANTI_REVOKE, 3);
        EXPECTED.put(FeatureCatalog.TABLET_MODE, 2);
        EXPECTED.put(FeatureCatalog.VOICE_FORWARD, 1);
    }

    @Test
    public void everyFeatureHasItsDocumentedHookBudget() {
        for (Map.Entry<String, Integer> entry : EXPECTED.entrySet()) {
            assertEquals(
                    "hook budget drifted for " + entry.getKey(),
                    entry.getValue().intValue(),
                    CompatibilityCoordinator.expectedHookCount(entry.getKey()));
        }
    }

    @Test
    public void hookBudgetCoversExactlyTheCataloguedFeatures() {
        assertEquals(
                new java.util.HashSet<>(EXPECTED.keySet()),
                new java.util.HashSet<>(FeatureCatalog.featureIds()));
    }

    @Test
    public void totalHookBudgetIsFortyFive() {
        int total = 0;
        for (String featureId : FeatureCatalog.featureIds()) {
            total += CompatibilityCoordinator.expectedHookCount(featureId);
        }
        assertEquals(45, total);
    }

    @Test
    public void unknownFeatureFallsBackToOneHook() {
        assertEquals(1, CompatibilityCoordinator.expectedHookCount("not_a_feature"));
    }

    @Test
    public void successfulRequiresNoErrorAndAnExactHandleCount() {
        assertTrue(result("demo", 2, List.of("a", "b"), null).successful());
    }

    @Test
    public void missingHandlesAreNotSuccessful() {
        HookInstallResult result = result("demo", 2, List.of("a"), null);
        assertFalse(result.successful());
        assertEquals(1, result.actualHookCount());
        assertEquals(2, result.expectedHookCount());
    }

    @Test
    public void surplusHandlesAreNotSuccessful() {
        assertFalse(result("demo", 1, List.of("a", "b"), null).successful());
    }

    @Test
    public void anyRecordedErrorIsNotSuccessful() {
        HookInstallResult result = result("demo", 2, List.of("a", "b"), "boom");
        assertFalse(result.successful());
        assertEquals("boom", result.error());
    }

    /** A zero-budget feature with no handles and no error counts as successful. */
    @Test
    public void emptyExpectationWithNoHandlesIsSuccessful() {
        HookInstallResult result = result("demo", 0, List.of(), null);
        assertTrue(result.successful());
        assertEquals(0, result.actualHookCount());
        assertNull(result.error());
        assertTrue(result.installedDescriptors().isEmpty());
    }

    @Test(expected = UnsupportedOperationException.class)
    public void installedDescriptorsAreNotMutableThroughTheAccessor() {
        result("demo", 1, List.of("a"), null).installedDescriptors().add("b");
    }

    @Test
    public void descriptorListIsCopiedAtConstruction() {
        List<String> mutable = new ArrayList<>(Arrays.asList("a"));
        HookInstallResult result = result("demo", 1, mutable, null);
        mutable.add("b");
        assertEquals(List.of("a"), result.installedDescriptors());
        assertEquals(1, result.actualHookCount());
    }

    private static HookInstallResult result(
            String featureId, int expectedHookCount, List<String> descriptors, String error) {
        return new HookInstallResult(featureId, expectedHookCount, descriptors, error);
    }
}
