package io.github.lqb9.worktune;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import io.github.libxposed.service.XposedService;

public final class MainActivity extends Activity implements WorkTuneApp.ServiceStateListener {
    private TextView statusView;
    private Switch resolverSwitch;
    private Switch readReceiptSwitch;
    private boolean bindingPreferences;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(createContent());
    }

    @Override
    protected void onStart() {
        super.onStart();
        WorkTuneApp.addServiceStateListener(this, true);
    }

    @Override
    protected void onStop() {
        WorkTuneApp.removeServiceStateListener(this);
        super.onStop();
    }

    @Override
    public void onServiceStateChanged(XposedService service) {
        runOnUiThread(() -> bindService(service));
    }

    private View createContent() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), dp(28), dp(24), dp(28));
        scroll.addView(page, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));

        TextView title = text("WorkTune", 30, Color.rgb(32, 38, 57));
        title.setGravity(Gravity.START);
        page.addView(title);

        TextView subtitle = text(getString(R.string.module_description), 15, Color.DKGRAY);
        subtitle.setPadding(0, dp(8), 0, dp(20));
        page.addView(subtitle);

        statusView = text(getString(R.string.status_waiting), 14, Color.rgb(63, 81, 181));
        statusView.setPadding(dp(14), dp(12), dp(14), dp(12));
        statusView.setBackgroundColor(Color.rgb(238, 240, 252));
        page.addView(statusView, matchWidth());

        resolverSwitch = featureSwitch(
                getString(R.string.resolver_title),
                getString(R.string.resolver_summary));
        resolverSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!bindingPreferences) {
                updatePreference(FeaturePreferences.KEY_RESOLVER_ENABLED, checked);
            }
        });
        page.addView(resolverSwitch, spaced());

        readReceiptSwitch = featureSwitch(
                getString(R.string.read_receipt_title),
                getString(R.string.read_receipt_summary));
        readReceiptSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (!bindingPreferences) {
                updatePreference(FeaturePreferences.KEY_HIDE_READ_RECEIPT, checked);
            }
        });
        page.addView(readReceiptSwitch, spaced());

        TextView restart = text(getString(R.string.restart_hint), 13, Color.DKGRAY);
        restart.setPadding(0, dp(12), 0, dp(8));
        page.addView(restart);

        TextView privacy = text(getString(R.string.privacy_note), 13, Color.GRAY);
        privacy.setPadding(0, dp(8), 0, dp(8));
        page.addView(privacy);

        TextView version = text(
                getString(R.string.version_format, BuildConfig.VERSION_NAME),
                12,
                Color.GRAY);
        page.addView(version);

        setControlsEnabled(false);
        return scroll;
    }

    private XposedService currentService;

    private void bindService(XposedService service) {
        currentService = service;
        if (service == null) {
            statusView.setText(R.string.status_unavailable);
            setControlsEnabled(false);
            return;
        }

        try {
            statusView.setText(getString(
                    R.string.status_connected,
                    service.getFrameworkName(),
                    service.getApiVersion()));
            SharedPreferences preferences = service.getRemotePreferences(FeaturePreferences.GROUP);
            bindingPreferences = true;
            resolverSwitch.setChecked(preferences.getBoolean(
                    FeaturePreferences.KEY_RESOLVER_ENABLED, true));
            readReceiptSwitch.setChecked(preferences.getBoolean(
                    FeaturePreferences.KEY_HIDE_READ_RECEIPT, false));
            bindingPreferences = false;
            setControlsEnabled(true);
        } catch (RuntimeException error) {
            bindingPreferences = false;
            statusView.setText(R.string.status_unavailable);
            setControlsEnabled(false);
        }
    }

    private void updatePreference(String key, boolean value) {
        XposedService service = currentService;
        if (service == null) {
            return;
        }
        try {
            service.getRemotePreferences(FeaturePreferences.GROUP)
                    .edit()
                    .putBoolean(key, value)
                    .apply();
        } catch (RuntimeException error) {
            bindService(null);
        }
    }

    private void setControlsEnabled(boolean enabled) {
        resolverSwitch.setEnabled(enabled);
        readReceiptSwitch.setEnabled(enabled);
    }

    private Switch featureSwitch(String title, String summary) {
        Switch feature = new Switch(this);
        feature.setText(title + "\n" + summary);
        feature.setTextSize(15);
        feature.setGravity(Gravity.CENTER_VERTICAL);
        feature.setPadding(dp(14), dp(14), dp(14), dp(14));
        feature.setBackgroundColor(Color.rgb(247, 247, 249));
        return feature;
    }

    private TextView text(String value, int sizeSp, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setLineSpacing(0, 1.15f);
        return view;
    }

    private LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams spaced() {
        LinearLayout.LayoutParams params = matchWidth();
        params.topMargin = dp(14);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
