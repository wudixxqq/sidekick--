package io.github.lqb9.sidekicktool;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Republishes the map-picker flag immediately after an upgrade.
 *
 * <p>The flag lives in the framework's remote preferences, which survive an install, and the
 * switch behind it does not change during one — so nothing would refresh it, and the quick
 * menu could keep routing on whatever the previous build left behind (including nothing at
 * all, which reads as "use the built-in picker"). {@code MY_PACKAGE_REPLACED} is delivered to
 * the package that was replaced, which makes this the one moment this app is started without
 * the user opening it.</p>
 */
public final class PackageReplacedReceiver extends BroadcastReceiver {

    private static final String TAG = "sidekick-tool";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null
                || !Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            return;
        }
        // Logged because this is the only place the app is started without a user action, and
        // "did the quick menu get told which map to open" is otherwise invisible after an
        // upgrade: the switch looks the same either way.
        Log.i(TAG, "Package replaced: republishing the map picker state");
        MapPickState.publish(context);
    }
}
