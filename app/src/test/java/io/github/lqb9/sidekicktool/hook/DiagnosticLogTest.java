package io.github.lqb9.sidekicktool.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.util.List;

/**
 * The log is the only part of the diagnostic that a user reads line by line, and the
 * only part that can grow, so its bounds and ordering are pinned here.
 */
public final class DiagnosticLogTest {

    @Before
    public void reset() {
        DiagnosticLog.clear();
    }

    @Test
    public void keepsInsertionOrderOldestFirst() {
        DiagnosticLog.record("Resolver", "first");
        DiagnosticLog.record("Resolver", "second");
        DiagnosticLog.record("Module", "third");

        List<DiagnosticLog.Entry> entries = DiagnosticLog.snapshot();
        assertEquals(3, entries.size());
        assertEquals("first", entries.get(0).message());
        assertEquals("Module", entries.get(2).scope());
    }

    @Test
    public void dropsTheOldestEntryOnceCapacityIsReached() {
        for (int index = 0; index < DiagnosticLog.CAPACITY + 5; index++) {
            DiagnosticLog.record("Resolver", "line-" + index);
        }

        List<DiagnosticLog.Entry> entries = DiagnosticLog.snapshot();
        assertEquals(DiagnosticLog.CAPACITY, entries.size());
        assertEquals("line-5", entries.get(0).message());
        assertEquals(
                "line-" + (DiagnosticLog.CAPACITY + 4),
                entries.get(entries.size() - 1).message());
    }

    @Test
    public void ignoresNullAndEmptyMessages() {
        DiagnosticLog.record("Resolver", null);
        DiagnosticLog.record("Resolver", "");
        assertTrue(DiagnosticLog.snapshot().isEmpty());
    }

    @Test
    public void nullScopeBecomesAnEmptyOne() {
        DiagnosticLog.record(null, "message");
        assertEquals("", DiagnosticLog.snapshot().get(0).scope());
    }

    @Test
    public void renderedLineCarriesTimestampScopeAndMessage() {
        DiagnosticLog.record("Resolver", "pass finished");
        assertTrue(
                DiagnosticLog.lines().get(0).matches(
                        "\\d+ {2}\\(Resolver\\) pass finished"));
    }

    @Test
    public void snapshotDoesNotFollowLaterRecords() {
        DiagnosticLog.record("Resolver", "first");
        List<DiagnosticLog.Entry> taken = DiagnosticLog.snapshot();
        DiagnosticLog.record("Resolver", "second");
        assertEquals(1, taken.size());
        assertEquals(2, DiagnosticLog.snapshot().size());
    }

    @Test
    public void clearEmptiesTheBuffer() {
        DiagnosticLog.record("Resolver", "first");
        DiagnosticLog.clear();
        assertTrue(DiagnosticLog.snapshot().isEmpty());
        assertTrue(DiagnosticLog.lines().isEmpty());
    }
}
