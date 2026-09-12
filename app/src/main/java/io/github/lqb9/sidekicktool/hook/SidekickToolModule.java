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

    private volatile SharedPreferences featurePreferences;
    private volatile String processName;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        processName = param.getProcessName();
        try {
            LivePreferences livePreferences = new LivePreferences(
                    getRemotePreferences(FeaturePreferences.GROUP));
            featurePreferences = livePreferences;
            log(
                    livePreferences.remoteListenerRegistered() ? Log.INFO : Log.WARN,
                    TAG,
                    "Remote preference live updates="
                            + livePreferences.remoteListenerRegistered());
        } catch (RuntimeException error) {
            featurePreferences = null;
            log(Log.WARN, TAG, "Remote preferences unavailable; all modifying features stay off");
        }
        log(Log.INFO, TAG, "Module loaded in " + processName);
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!TargetPackages.PRIMARY.equals(param.getPackageName())) {
            return;
        }
        if (!TargetPackages.PRIMARY.equals(processName)) {
            log(Log.INFO, TAG, "Skipping resolver in secondary process " + processName);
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
            log(Log.INFO, TAG, "Bootstrap hook verified: actual/expected=1/1");
        } catch (ReflectiveOperationException | RuntimeException error) {
            log(Log.ERROR, TAG, "Unable to install the stable Application bootstrap", error);
        }
    }
}
