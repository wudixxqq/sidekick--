package io.github.lqb9.sidekicktool;

import android.os.Handler;
import android.os.Looper;

import io.github.libxposed.service.XposedService;

/**
 * Everything the module app has to tell the hooked process:
 *
 * <ul>
 *   <li>a picked location, as one request string;</li>
 *   <li>whether the in-module picker should be used at all, as one flag.</li>
 * </ul>
 *
 * <p>The module app can only write the framework's remote preferences. The hooked process
 * subscribes to them, so a write there arrives as a change notification: the location is
 * applied by {@code MapPickReceiver} through the same path the in-host form uses, and the
 * flag is what the quick menu routes on. Both live under request-only keys so that anything
 * the hooked process persists for itself can never shadow them.</p>
 */
final class MapPickClient {

    /** How long a write waits for the framework service before giving up. */
    private static final long BIND_TIMEOUT_MS = 2000L;

    interface Callback {
        void onSubmitted(boolean accepted, String detail);
    }

    /** One remote-preference commit, run once the framework service is available. */
    private interface Write {
        boolean commit(XposedService service);
    }

    private MapPickClient() {
    }

    static void submit(LocationProfile profile, Callback callback) {
        String request = MapPickValue.toRequest(profile, System.currentTimeMillis());
        write(callback, service -> service.getRemotePreferences(FeaturePreferences.GROUP)
                .edit()
                .putString(FeaturePreferences.KEY_MAP_PICK, request)
                .commit());
    }

    /**
     * Publishes the effective picker state. The quick menu cannot read the module app's own
     * storage, so this flag is the only way it can tell which map the user asked for.
     */
    static void publishEnabled(boolean enabled, Callback callback) {
        write(callback, service -> service.getRemotePreferences(FeaturePreferences.GROUP)
                .edit()
                .putBoolean(FeaturePreferences.KEY_MAP_PICK_ENABLED, enabled)
                .commit());
    }

    private static void write(Callback callback, Write write) {
        XposedService service = SidekickToolApp.currentService();
        if (service != null) {
            commit(service, write, callback);
            return;
        }
        // The service binds asynchronously after this process starts. A write that lands in
        // that window would otherwise be reported as a failure, so wait for the bind once.
        Handler handler = new Handler(Looper.getMainLooper());
        SidekickToolApp.ServiceStateListener[] holder = new SidekickToolApp.ServiceStateListener[1];
        Runnable timeout = () -> {
            SidekickToolApp.removeServiceStateListener(holder[0]);
            callback.onSubmitted(false, "框架服务未连接");
        };
        holder[0] = bound -> {
            SidekickToolApp.removeServiceStateListener(holder[0]);
            handler.removeCallbacks(timeout);
            if (bound == null) {
                callback.onSubmitted(false, "框架服务未连接");
                return;
            }
            commit(bound, write, callback);
        };
        SidekickToolApp.addServiceStateListener(holder[0], false);
        handler.postDelayed(timeout, BIND_TIMEOUT_MS);
    }

    private static void commit(XposedService service, Write write, Callback callback) {
        try {
            if (write.commit(service)) {
                callback.onSubmitted(true, null);
                return;
            }
            callback.onSubmitted(false, "写入未完成");
        } catch (RuntimeException | LinkageError error) {
            String detail = error.getMessage();
            callback.onSubmitted(
                    false,
                    error.getClass().getSimpleName()
                            + (detail == null || detail.isBlank() ? "" : ": " + detail));
        }
    }
}
