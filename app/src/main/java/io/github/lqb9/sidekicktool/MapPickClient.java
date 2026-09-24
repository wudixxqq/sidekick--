package io.github.lqb9.sidekicktool;

import android.os.Handler;
import android.os.Looper;

import io.github.libxposed.service.XposedService;

/**
 * Hands a picked location from the module app to the hooked process.
 *
 * <p>The module app can only write the framework's remote preferences. The hooked process
 * subscribes to them, so a write there arrives as a change notification and is applied by
 * {@code MapPickReceiver} through the same path the in-host location form uses. The value
 * lives under a request-only key so that the copy the hooked process persists for itself
 * can never shadow it.</p>
 */
final class MapPickClient {

    /** How long a pick waits for the framework service before giving up. */
    private static final long BIND_TIMEOUT_MS = 2000L;

    interface Callback {
        void onSubmitted(boolean accepted, String detail);
    }

    private MapPickClient() {
    }

    static void submit(LocationProfile profile, Callback callback) {
        XposedService service = SidekickToolApp.currentService();
        if (service != null) {
            write(service, profile, callback);
            return;
        }
        // The service binds asynchronously after this process starts. A pick that lands in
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
            write(bound, profile, callback);
        };
        SidekickToolApp.addServiceStateListener(holder[0], false);
        handler.postDelayed(timeout, BIND_TIMEOUT_MS);
    }

    private static void write(
            XposedService service,
            LocationProfile profile,
            Callback callback) {
        try {
            boolean written = service.getRemotePreferences(FeaturePreferences.GROUP)
                    .edit()
                    .putString(
                            FeaturePreferences.KEY_MAP_PICK,
                            MapPickValue.toRequest(profile, System.currentTimeMillis()))
                    .commit();
            if (written) {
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
