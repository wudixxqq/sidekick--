package io.github.lqb9.sidekicktool.hook;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Bounded, in-memory-only record of what the module did inside the host process.
 *
 * <p>The report is held in memory because anything written into the host's own
 * private directory is enumerable by the host and readable by whatever inspects the
 * device later; the log follows the same rule. It is small, the oldest entries are
 * dropped, only strings are retained, and nothing here ever reaches disk. Rendering
 * happens on demand in the diagnostic panel.</p>
 */
final class DiagnosticLog {
    /** Enough to cover a resolver pass plus the first few user actions. */
    static final int CAPACITY = 96;

    private static final Deque<Entry> ENTRIES = new ArrayDeque<>();

    private DiagnosticLog() {
    }

    static void record(String scope, String message) {
        if (message == null || message.isEmpty()) {
            return;
        }
        Entry entry = new Entry(
                System.currentTimeMillis(),
                scope == null ? "" : scope,
                message);
        synchronized (ENTRIES) {
            while (ENTRIES.size() >= CAPACITY) {
                ENTRIES.removeFirst();
            }
            ENTRIES.addLast(entry);
        }
    }

    static List<Entry> snapshot() {
        synchronized (ENTRIES) {
            return List.copyOf(ENTRIES);
        }
    }

    /** The whole buffer as rendered lines, oldest first. */
    static List<String> lines() {
        List<String> lines = new ArrayList<>();
        for (Entry entry : snapshot()) {
            lines.add(entry.line());
        }
        return lines;
    }

    static void clear() {
        synchronized (ENTRIES) {
            ENTRIES.clear();
        }
    }

    /**
     * One recorded line. Timestamps stay raw epoch milliseconds: that is the form the
     * surrounding ecosystem shows them in, and it saves the panel from needing a
     * formatter on a code path that may run before the target has finished starting.
     */
    record Entry(long epochMs, String scope, String message) {
        String line() {
            return epochMs + "  (" + scope + ") " + message;
        }
    }
}
