package io.github.lqb9.sidekicktool.hook;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;

public final class SidekickToolModule extends XposedModule {
    private static final String TAG = "sidekick-tool";
    private static final String SCOPE = "Module";

    private volatile SharedPreferences featurePreferences;
    private volatile String processName;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        processName = param.getProcessName();
        try {
            LivePreferences livePreferences = new LivePreferences(
                    getRemotePreferences(FeaturePreferences.GROUP));
            featurePreferences = livePreferences;
            logAndRecord(
                    livePreferences.remoteListenerRegistered() ? Log.INFO : Log.WARN,
                    "Remote preference live updates="
                            + livePreferences.remoteListenerRegistered());
        } catch (RuntimeException error) {
            featurePreferences = null;
            logAndRecord(
                    Log.WARN,
                    "Remote preferences unavailable; all modifying features stay off");
        }
        logAndRecord(Log.INFO, "Module loaded in " + processName);
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!TargetPackages.PRIMARY.equals(param.getPackageName())) {
            return;
        }
        if (!TargetPackages.PRIMARY.equals(processName)) {
            logAndRecord(
                    Log.INFO, "Skipping resolver in secondary process " + processName);
            return;
        }

        try {
            Method attach = Application.class.getDeclaredMethod("attach", Context.class);
            attach.setAccessible(true);
            ClassLoader targetClassLoader = param.getClassLoader();
            XposedInterface.HookHandle bootstrap = hook(attach)
                    .setId("sidekick-tool.bootstrap")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        Object base = chain.getArg(0);
                        if (base instanceof Context) {
                            Context context = (Context) base;
                            CompatibilityCoordinator.start(
                                    this,
                                    context,
                                    targetClassLoader,
                                    featurePreferences);
                        }
                        return result;
                    });
            if (!attach.equals(bootstrap.getExecutable())) {
                bootstrap.unhook();
                throw new IllegalStateException("bootstrap hook handle mismatch");
            }
            logAndRecord(Log.INFO, "Bootstrap hook verified: actual/expected=1/1");
        } catch (ReflectiveOperationException | RuntimeException error) {
            logAndRecord(
                    Log.ERROR,
                    "Unable to install the stable Application bootstrap",
                    error);
        }
    }

    /**
     * Writes one line to the framework log and to the in-memory diagnostic log.
     *
     * <p>Named around the inherited {@code log(int, String, String)} rather than
     * overloading it: a same-signature private method in this subclass would be a
     * visibility clash, and shadowing the framework entry point would be worse.</p>
     */
    private void logAndRecord(int priority, String message) {
        DiagnosticLog.record(SCOPE, message);
        try {
            log(priority, TAG, message);
        } catch (RuntimeException | LinkageError ignored) {
            // A lost log line is never worth failing module startup for.
        }
    }

    private void logAndRecord(int priority, String message, Throwable error) {
        String detail = error.getClass().getSimpleName()
                + (error.getMessage() == null || error.getMessage().isBlank()
                        ? "" : ": " + error.getMessage());
        DiagnosticLog.record(SCOPE, message + " -> " + detail);
        try {
            log(priority, TAG, message, error);
        } catch (RuntimeException | LinkageError ignored) {
            // See above.
        }
    }
}
