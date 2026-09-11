package io.github.lqb9.worktune.hook;

import android.content.Context;
import android.os.Bundle;

import io.github.lqb9.worktune.LocalBridgeContract;

final class RemoteSettingsBridge {
    private RemoteSettingsBridge() {
    }

    static boolean update(
            Context context,
            Bundle values,
            boolean recordLocation,
            boolean recordWifi) {
        try {
            Bundle extras = new Bundle();
            extras.putBundle(LocalBridgeContract.EXTRA_VALUES, values);
            extras.putBoolean(LocalBridgeContract.EXTRA_RECORD_LOCATION, recordLocation);
            extras.putBoolean(LocalBridgeContract.EXTRA_RECORD_WIFI, recordWifi);
            Bundle result = context.getContentResolver().call(
                    LocalBridgeContract.bridgeUri(),
                    LocalBridgeContract.METHOD_UPDATE_PREFERENCES,
                    null,
                    extras);
            return result != null
                    && (result.getBoolean("applied", false)
                    || result.getBoolean("queued", false));
        } catch (RuntimeException error) {
            return false;
        }
    }
}
