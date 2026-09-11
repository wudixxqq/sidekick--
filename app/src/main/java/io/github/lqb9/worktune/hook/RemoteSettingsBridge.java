package io.github.lqb9.worktune.hook;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;

import io.github.lqb9.worktune.LocalBridgeContract;

final class RemoteSettingsBridge {
    private static final String TAG = "WorkTune";

    private RemoteSettingsBridge() {
    }

    static UpdateResult update(
            Context context,
            SharedPreferences preferences,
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
            if (result == null) {
                return sessionFallback(preferences, values, "配置桥没有返回结果");
            }
            boolean applied = result.getBoolean("applied", false);
            boolean queued = result.getBoolean("queued", false);
            if (!applied && !queued) {
                return sessionFallback(preferences, values, "LSPosed 未接受配置");
            }
            if (preferences instanceof LivePreferences) {
                ((LivePreferences) preferences).applyAcceptedUpdate(values);
            }
            return applied ? UpdateResult.applied() : UpdateResult.queued();
        } catch (RuntimeException error) {
            Log.w(TAG, "Quick-settings bridge failed", error);
            return sessionFallback(preferences, values, describe(error));
        }
    }

    private static UpdateResult sessionFallback(
            SharedPreferences preferences,
            Bundle values,
            String detail) {
        if (preferences instanceof LivePreferences) {
            ((LivePreferences) preferences).applyAcceptedUpdate(values);
            return UpdateResult.sessionOnly(detail);
        }
        return UpdateResult.failed(detail);
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
    }

    static final class UpdateResult {
        private final State state;
        private final String detail;

        private UpdateResult(State state, String detail) {
            this.state = state;
            this.detail = detail;
        }

        static UpdateResult applied() {
            return new UpdateResult(State.APPLIED, null);
        }

        static UpdateResult queued() {
            return new UpdateResult(State.QUEUED, null);
        }

        static UpdateResult failed(String detail) {
            return new UpdateResult(State.FAILED, detail);
        }

        static UpdateResult sessionOnly(String detail) {
            return new UpdateResult(State.SESSION_ONLY, detail);
        }

        boolean accepted() {
            return state != State.FAILED;
        }

        boolean persisted() {
            return state == State.APPLIED;
        }

        String message(String label) {
            if (state == State.APPLIED) {
                return label + "已保存并在当前进程生效";
            }
            if (state == State.QUEUED) {
                return label + "已在当前进程生效，等待 LSPosed 持久化";
            }
            if (state == State.SESSION_ONLY) {
                return label + "已在当前进程生效，但持久化失败：" + detail;
            }
            return label + "保存失败：" + detail;
        }

        private enum State {
            APPLIED,
            QUEUED,
            SESSION_ONLY,
            FAILED
        }
    }
}
