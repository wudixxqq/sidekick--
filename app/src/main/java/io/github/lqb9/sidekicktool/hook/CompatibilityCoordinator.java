package io.github.lqb9.sidekicktool.hook;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.resolver.ApkIdentity;
import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;
import io.github.lqb9.sidekicktool.resolver.PlatformFeatureCatalog;
import io.github.lqb9.sidekicktool.resolver.ResolutionCache;
import io.github.lqb9.sidekicktool.resolver.ResolutionOutcome;
import io.github.lqb9.sidekicktool.resolver.ResolverEngine;

final class CompatibilityCoordinator {
    private static final String TAG = "sidekick-tool";
    private static final String SCOPE = "Resolver";
    private static final AtomicBoolean STARTED = new AtomicBoolean();
    private static final AtomicBoolean RE_CHECKING = new AtomicBoolean();

    /**
     * How long a resolver pass may run before a stall warning is logged. Set well
     * above the observed cost of hashing base plus split APKs and scanning every
     * DEX, so on a slow device it stays quiet and only a genuine stall trips it.
     */
    private static final long RESOLVER_STALL_WARNING_MS = 90_000L;

    // Everything the first pass produced, kept so the panel can rebuild the report
    // without re-installing anything. Hooks are not idempotent: a second install
    // transaction would stack a duplicate hook on every method the first one touched.
    private static volatile XposedModule moduleRef;
    private static volatile ClassLoader classLoaderRef;
    private static volatile ApkIdentity identityRef;
    private static volatile Map<String, ResolutionOutcome> outcomesRef = Map.of();
    private static volatile List<HookInstallResult> hookResultsRef = List.of();
    private static volatile String fatalErrorRef;
    private static volatile long durationRef;

    private CompatibilityCoordinator() {
    }

    static void start(
            XposedModule module,
            Context context,
            ClassLoader targetClassLoader,
            SharedPreferences featurePreferences) {
        if (!STARTED.compareAndSet(false, true)) {
            return;
        }
        moduleRef = module;
        classLoaderRef = targetClassLoader;
        // Move any pre-1.0.2 storage onto the generic names before anything reads it,
        // and drop the two pre-1.0.2 caches outright: they are rebuildable, so deleting
        // them is cheaper than migrating them and leaves nothing self-naming behind.
        HookProcessStorage.migrateLegacyStorage(context);
        ResolutionCache.deleteLegacyStore(context);
        ApkIdentity.deleteLegacyStore(context);
        if (featurePreferences instanceof LivePreferences) {
            ((LivePreferences) featurePreferences).attachPersistent(
                    HookProcessStorage.featurePreferences(context));
        }
        // A location picked in the module app arrives as a remote preference change. This
        // runs before the resolver switch is consulted: applying a setting is not a hook, and
        // a pick made while the scan is off should still land when it is switched back on.
        MapPickReceiver.install(context, featurePreferences);
        if (!resolverEnabled(featurePreferences)) {
            log(module, Log.INFO, "Automatic compatibility scan is disabled");
            return;
        }

        Thread worker = new Thread(
                () -> resolveInstallAndReport(
                        module, context, targetClassLoader, featurePreferences),
                "sidekick-tool-Resolver");
        worker.setDaemon(true);
        worker.start();
        watchForStall(module, worker);
    }

    /**
     * Logs a warning when the resolver pass has not finished within
     * {@link #RESOLVER_STALL_WARNING_MS}.
     *
     * <p>Observation only: the pass is never interrupted or preempted. A pass that
     * overruns has already installed some hooks, so aborting it part-way would
     * trade a slow start for a partially installed feature set. The warning exists
     * because the local diagnostic is built only after the pass ends, which leaves a
     * stalled pass otherwise completely silent.</p>
     */
    private static void watchForStall(XposedModule module, Thread worker) {
        Thread watchdog = new Thread(() -> {
            try {
                worker.join(RESOLVER_STALL_WARNING_MS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
            if (worker.isAlive()) {
                log(module, Log.WARN, "Resolver pass still running after "
                        + RESOLVER_STALL_WARNING_MS
                        + " ms; it is left running, and no local diagnostic is built "
                        + "until it finishes");
            }
        }, "sidekick-tool-Resolver-Watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }

    private static void resolveInstallAndReport(
            XposedModule module,
            Context context,
            ClassLoader targetClassLoader,
            SharedPreferences featurePreferences) {
        long startedAt = SystemClock.elapsedRealtime();
        ApkIdentity identity = null;
        Map<String, ResolutionOutcome> outcomes = new LinkedHashMap<>();
        List<HookInstallResult> hookResults = new ArrayList<>();
        String fatalError = null;
        try {
            identity = ApkIdentity.from(context);
            log(module, Log.INFO, "Resolver scan starting: versionCode="
                    + identity.versionCode()
                    + ", sources=" + identity.sourcePaths().size()
                    + ", APK content fingerprint="
                    + identity.fingerprint().substring(0, 12));
            ResolverEngine engine = new ResolverEngine(
                    identity,
                    new ResolutionCache(context, identity),
                    targetClassLoader);
            outcomes.putAll(PlatformFeatureCatalog.resolve());
            outcomes.putAll(engine.resolveAll(FeatureCatalog.resolvers()));

            for (ResolutionOutcome outcome : outcomes.values()) {
                log(module, outcome.isResolved() ? Log.INFO : Log.WARN,
                        "Resolver " + outcome.featureId() + " => "
                                + outcome.status() + ", candidates="
                                + outcome.candidateCount() + " (" + outcome.detail() + ")");
            }

            for (String featureId : FeatureCatalog.featureIds()) {
                installOne(
                        module,
                        context,
                        targetClassLoader,
                        featurePreferences,
                        featureId,
                        outcomes.get(featureId),
                        hookResults);
            }
        } catch (Exception | LinkageError error) {
            fatalError = describe(error);
            log(module, Log.ERROR, "Compatibility startup failed safely", error);
        } finally {
            long duration = SystemClock.elapsedRealtime() - startedAt;
            log(module, Log.INFO, "Resolver/install pass finished safely in "
                    + duration + " ms");
            identityRef = identity;
            outcomesRef = outcomes;
            hookResultsRef = List.copyOf(hookResults);
            fatalErrorRef = fatalError;
            durationRef = duration;
            if (identity != null) {
                try {
                    RuntimeDiagnosticReport.hold(RuntimeDiagnosticReport.create(
                            context,
                            identity,
                            duration,
                            outcomes,
                            hookResults,
                            fatalError,
                            featurePreferences));
                    log(module, Log.INFO,
                            "Runtime diagnostic held in memory; nothing written to disk");
                } catch (Exception | LinkageError error) {
                    log(module, Log.WARN, "Unable to build the runtime diagnostic", error);
                }
            }
        }
    }

    /**
     * Re-runs resolution against the APK that is already open and rebuilds the held
     * report, which is what the panel's 重新检测 button calls.
     *
     * <p>Only resolution is repeated. Installing again is not safe: the first pass's
     * hooks are still attached, and a second transaction would stack a duplicate on
     * every method it touched. Cached descriptors are re-validated by loading them
     * against the live class loader, so a pass that returns the same answer has still
     * proved that every descriptor is reachable in this process.</p>
     *
     * @return false when a re-check is already running, or when the first pass has not
     *     produced anything to re-check yet
     */
    static boolean recheck(Context context, SharedPreferences preferences, Runnable onFinished) {
        if (!RE_CHECKING.compareAndSet(false, true)) {
            return false;
        }
        XposedModule module = moduleRef;
        ApkIdentity identity = identityRef;
        ClassLoader classLoader = classLoaderRef;
        if (module == null || identity == null || classLoader == null) {
            RE_CHECKING.set(false);
            return false;
        }
        Thread worker = new Thread(() -> {
            try {
                log(module, Log.INFO, "Re-check starting: re-validating every descriptor");
                Map<String, ResolutionOutcome> outcomes =
                        new LinkedHashMap<>(PlatformFeatureCatalog.resolve());
                outcomes.putAll(new ResolverEngine(
                        identity,
                        new ResolutionCache(context, identity),
                        classLoader).resolveAll(FeatureCatalog.resolvers()));
                int resolved = 0;
                for (ResolutionOutcome outcome : outcomes.values()) {
                    log(module, outcome.isResolved() ? Log.INFO : Log.WARN,
                            "Re-check " + outcome.featureId() + " => " + outcome.status()
                                    + ", candidates=" + outcome.candidateCount());
                    if (outcome.isResolved()) {
                        resolved++;
                    }
                }
                outcomesRef = outcomes;
                rebuildReport(context, preferences);
                log(module, Log.INFO, "Re-check finished: " + resolved + "/"
                        + FeatureCatalog.featureIds().size() + " features resolved");
            } catch (Exception | LinkageError error) {
                log(module, Log.ERROR, "Re-check failed safely", error);
            } finally {
                RE_CHECKING.set(false);
                if (onFinished != null) {
                    new Handler(Looper.getMainLooper()).post(onFinished);
                }
            }
        }, "sidekick-tool-Recheck");
        worker.setDaemon(true);
        worker.start();
        return true;
    }

    private static void rebuildReport(Context context, SharedPreferences preferences) {
        ApkIdentity identity = identityRef;
        if (identity == null) {
            return;
        }
        try {
            RuntimeDiagnosticReport.hold(RuntimeDiagnosticReport.create(
                    context,
                    identity,
                    durationRef,
                    outcomesRef,
                    hookResultsRef,
                    fatalErrorRef,
                    preferences));
        } catch (Exception | LinkageError error) {
            log(moduleRef, Log.WARN, "Unable to rebuild the runtime diagnostic", error);
        }
    }

    private static void installOne(
            XposedModule module,
            Context context,
            ClassLoader classLoader,
            SharedPreferences preferences,
            String featureId,
            ResolutionOutcome outcome,
            List<HookInstallResult> results) {
        int expectedHookCount = expectedHookCount(featureId);
        if (outcome == null) {
            results.add(new HookInstallResult(
                    featureId,
                    expectedHookCount,
                    List.of(),
                    "resolution outcome missing"));
            return;
        }
        if (!outcome.isResolved()) {
            results.add(new HookInstallResult(
                    featureId,
                    expectedHookCount,
                    List.of(),
                    "resolution " + outcome.status() + ": " + outcome.detail()));
            return;
        }
        HookInstallResult result;
        try {
            if (FeatureCatalog.SYSTEM_LOCATION.equals(outcome.featureId())) {
                result = SystemLocationHook.install(
                        module, outcome.feature(), classLoader, preferences);
            } else if (FeatureCatalog.TENCENT_LOCATION.equals(outcome.featureId())) {
                result = TencentLocationHook.install(
                        module, outcome.feature(), classLoader, preferences);
            } else if (FeatureCatalog.WIFI_IDENTITY.equals(outcome.featureId())) {
                result = WifiIdentityHook.install(
                        module, outcome.feature(), classLoader, preferences);
            } else if (FeatureCatalog.QUICK_MENU.equals(outcome.featureId())) {
                result = QuickMenuHook.install(
                        module, outcome.feature(), classLoader, preferences);
            } else if (FeatureCatalog.CHAT_WATERMARK.equals(outcome.featureId())) {
                result = ChatWatermarkHook.install(
                        module, outcome.feature(), classLoader, preferences);
            } else if (FeatureCatalog.PHOTO_REPLACEMENT.equals(outcome.featureId())) {
                result = PhotoReplacementHook.install(
                        module, outcome.feature(), classLoader, context, preferences);
            } else if (FeatureCatalog.READ_RECEIPT_GUARD.equals(outcome.featureId())) {
                result = ReadReceiptHook.install(
                        module, outcome.feature(), classLoader, preferences);
            } else if (FeatureCatalog.ANTI_REVOKE.equals(outcome.featureId())) {
                result = AntiRevokeHook.install(
                        module, outcome.feature(), classLoader, preferences);
            } else if (FeatureCatalog.TABLET_MODE.equals(outcome.featureId())) {
                result = TabletModeHook.install(
                        module, outcome.feature(), classLoader, preferences);
            } else if (FeatureCatalog.VOICE_FORWARD.equals(outcome.featureId())) {
                result = VoiceForwardHook.install(
                        module, outcome.feature(), classLoader, preferences);
            } else {
                result = new HookInstallResult(
                        outcome.featureId(), expectedHookCount, List.of(), "unknown feature");
            }
        } catch (Throwable error) {
            result = new HookInstallResult(
                    outcome.featureId(), expectedHookCount, List.of(), describe(error));
        }
        results.add(result);
        if (result.successful()) {
            log(module, Log.INFO,
                    "Hook install verified: feature=" + result.featureId()
                            + ", actual/expected=" + result.actualHookCount()
                            + "/" + result.expectedHookCount()
                            + ", descriptors=" + result.installedDescriptors());
        } else {
            log(module, Log.ERROR,
                    "Hook install rolled back: feature=" + result.featureId()
                            + ", actual/expected=" + result.actualHookCount()
                            + "/" + result.expectedHookCount()
                            + ", error=" + result.error());
        }
    }

    // Package-private rather than private so HookContractTest can pin the
    // per-feature expectations and their total. Those numbers drifted from the
    // code in docs/architecture.md once already (38 vs 45).
    static int expectedHookCount(String featureId) {
        if (FeatureCatalog.SYSTEM_LOCATION.equals(featureId)) {
            return 3;
        }
        if (FeatureCatalog.WIFI_IDENTITY.equals(featureId)) {
            return 5;
        }
        if (FeatureCatalog.TENCENT_LOCATION.equals(featureId)) {
            return 6;
        }
        if (FeatureCatalog.QUICK_MENU.equals(featureId)) {
            return 9;
        }
        if (FeatureCatalog.READ_RECEIPT_GUARD.equals(featureId)) {
            return 7;
        }
        if (FeatureCatalog.ANTI_REVOKE.equals(featureId)) {
            return 3;
        }
        if (FeatureCatalog.TABLET_MODE.equals(featureId)) {
            return 2;
        }
        if (FeatureCatalog.PHOTO_REPLACEMENT.equals(featureId)) {
            return 8;
        }
        return 1;
    }

    /**
     * Logs to the framework and to the in-memory diagnostic log in one step.
     *
     * <p>The two destinations have different fates on purpose: the framework log is
     * what a developer reads through LSPosed, the in-memory log is what the panel can
     * still show on a device where nothing else is reachable. Neither one may throw
     * into a hook.</p>
     */
    private static void log(XposedModule module, int priority, String message) {
        DiagnosticLog.record(SCOPE, message);
        if (module == null) {
            return;
        }
        try {
            module.log(priority, TAG, message);
        } catch (RuntimeException | LinkageError ignored) {
            // A lost log line is never worth affecting the target process.
        }
    }

    private static void log(
            XposedModule module, int priority, String message, Throwable error) {
        log(module, priority, message + " -> " + describe(error));
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
    }

    /**
     * Whether to run the automatic compatibility scan.
     *
     * <p>Note the deliberate asymmetry with {@link PreferenceChecks#enabled}: an
     * unavailable preference source answers "disabled" there, but "enabled" here.
     * With no source, every feature guard reads false, so the scan cannot change
     * the target's behaviour — and running it still fills in the local diagnostic,
     * which is the only way to see resolution status on a device where remote
     * preferences are unavailable. Answering false here would collapse
     * "source unavailable" and "user switched the scan off" into one
     * indistinguishable state.</p>
     */
    private static boolean resolverEnabled(SharedPreferences preferences) {
        if (preferences == null) {
            return true;
        }
        try {
            return preferences.getBoolean(FeaturePreferences.KEY_RESOLVER_ENABLED, true);
        } catch (RuntimeException ignored) {
            return true;
        }
    }
}
