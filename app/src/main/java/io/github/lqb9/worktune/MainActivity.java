package io.github.lqb9.worktune;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.Date;

import io.github.libxposed.service.XposedService;

public final class MainActivity extends Activity implements WorkTuneApp.ServiceStateListener {
    private static final int REQUEST_SELECT_PHOTO = 1001;
    private static final int REQUEST_EXPORT_DIAGNOSTIC = 1002;

    private TextView statusView;
    private TextView photoStateView;
    private TextView diagnosticView;
    private Button exportDiagnosticButton;
    private Switch resolverSwitch;
    private Switch photoSwitch;
    private Switch readReceiptSwitch;
    private Switch antiRevokeSwitch;
    private Switch voiceForwardSwitch;
    private boolean bindingPreferences;
    private XposedService currentService;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(createContent());
    }

    @Override
    protected void onStart() {
        super.onStart();
        WorkTuneApp.addServiceStateListener(this, true);
        refreshLocalState();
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

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQUEST_SELECT_PHOTO) {
            try {
                LocalDataStore.importPhoto(this, uri);
                Toast.makeText(this, R.string.photo_imported, Toast.LENGTH_SHORT).show();
            } catch (Exception error) {
                Toast.makeText(
                        this,
                        getString(R.string.photo_import_failed, error.getMessage()),
                        Toast.LENGTH_LONG).show();
            }
            refreshLocalState();
        } else if (requestCode == REQUEST_EXPORT_DIAGNOSTIC) {
            exportDiagnostic(uri);
        }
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
        resolverSwitch.setOnCheckedChangeListener((button, checked) ->
                updatePreference(FeaturePreferences.KEY_RESOLVER_ENABLED, checked));
        page.addView(resolverSwitch, spaced());

        photoSwitch = featureSwitch(
                getString(R.string.photo_title),
                getString(R.string.photo_summary));
        photoSwitch.setOnCheckedChangeListener((button, checked) ->
                updatePreference(FeaturePreferences.KEY_REPLACE_PHOTO, checked));
        page.addView(photoSwitch, spaced());

        Button choosePhoto = button(getString(R.string.choose_photo));
        choosePhoto.setOnClickListener(view -> choosePhoto());
        page.addView(choosePhoto, compactSpaced());
        photoStateView = text("", 13, Color.GRAY);
        photoStateView.setPadding(dp(4), dp(6), dp(4), 0);
        page.addView(photoStateView);

        readReceiptSwitch = featureSwitch(
                getString(R.string.read_receipt_title),
                getString(R.string.read_receipt_summary));
        readReceiptSwitch.setOnCheckedChangeListener((button, checked) ->
                updatePreference(FeaturePreferences.KEY_HIDE_READ_RECEIPT, checked));
        page.addView(readReceiptSwitch, spaced());

        antiRevokeSwitch = featureSwitch(
                getString(R.string.anti_revoke_title),
                getString(R.string.anti_revoke_summary));
        antiRevokeSwitch.setOnCheckedChangeListener((button, checked) ->
                updatePreference(FeaturePreferences.KEY_ANTI_REVOKE, checked));
        page.addView(antiRevokeSwitch, spaced());

        voiceForwardSwitch = featureSwitch(
                getString(R.string.voice_forward_title),
                getString(R.string.voice_forward_summary));
        voiceForwardSwitch.setOnCheckedChangeListener((button, checked) ->
                updatePreference(FeaturePreferences.KEY_VOICE_FORWARD, checked));
        page.addView(voiceForwardSwitch, spaced());

        TextView diagnosticTitle = text(getString(R.string.diagnostic_title), 17,
                Color.rgb(32, 38, 57));
        diagnosticTitle.setPadding(0, dp(24), 0, dp(6));
        page.addView(diagnosticTitle);
        diagnosticView = text("", 13, Color.DKGRAY);
        diagnosticView.setPadding(dp(14), dp(12), dp(14), dp(12));
        diagnosticView.setBackgroundColor(Color.rgb(247, 247, 249));
        page.addView(diagnosticView, matchWidth());
        exportDiagnosticButton = button(getString(R.string.export_diagnostic));
        exportDiagnosticButton.setOnClickListener(view -> chooseDiagnosticDestination());
        page.addView(exportDiagnosticButton, compactSpaced());

        TextView restart = text(getString(R.string.restart_hint), 13, Color.DKGRAY);
        restart.setPadding(0, dp(18), 0, dp(8));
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
        refreshLocalState();
        return scroll;
    }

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
            photoSwitch.setChecked(preferences.getBoolean(
                    FeaturePreferences.KEY_REPLACE_PHOTO, false));
            readReceiptSwitch.setChecked(preferences.getBoolean(
                    FeaturePreferences.KEY_HIDE_READ_RECEIPT, false));
            antiRevokeSwitch.setChecked(preferences.getBoolean(
                    FeaturePreferences.KEY_ANTI_REVOKE, false));
            voiceForwardSwitch.setChecked(preferences.getBoolean(
                    FeaturePreferences.KEY_VOICE_FORWARD, false));
            bindingPreferences = false;
            setControlsEnabled(true);
        } catch (RuntimeException error) {
            bindingPreferences = false;
            statusView.setText(R.string.status_unavailable);
            setControlsEnabled(false);
        }
    }

    private void updatePreference(String key, boolean value) {
        if (bindingPreferences) {
            return;
        }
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

    private void choosePhoto() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent, REQUEST_SELECT_PHOTO);
    }

    private void chooseDiagnosticDestination() {
        if (LocalDataStore.latestDiagnostic(this) == null) {
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(
                Intent.EXTRA_TITLE,
                "WorkTune-runtime-diagnostic-" + System.currentTimeMillis() + ".json");
        startActivityForResult(intent, REQUEST_EXPORT_DIAGNOSTIC);
    }

    private void exportDiagnostic(Uri destination) {
        String report = LocalDataStore.latestDiagnostic(this);
        if (report == null) {
            return;
        }
        try (OutputStream output = getContentResolver().openOutputStream(
                destination, "wt")) {
            if (output == null) {
                throw new IllegalStateException("Unable to open export destination");
            }
            output.write(report.getBytes(StandardCharsets.UTF_8));
            Toast.makeText(this, R.string.diagnostic_exported, Toast.LENGTH_SHORT).show();
        } catch (Exception error) {
            Toast.makeText(
                    this,
                    getString(R.string.diagnostic_export_failed, error.getMessage()),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void refreshLocalState() {
        if (photoStateView != null) {
            photoStateView.setText(LocalDataStore.hasPhoto(this)
                    ? R.string.photo_ready : R.string.photo_missing);
        }
        if (diagnosticView == null) {
            return;
        }
        String report = LocalDataStore.latestDiagnostic(this);
        exportDiagnosticButton.setEnabled(report != null);
        if (report == null) {
            diagnosticView.setText(R.string.diagnostic_missing);
            return;
        }
        try {
            JSONObject json = new JSONObject(report);
            String time = DateFormat.getDateTimeInstance().format(new Date(
                    LocalDataStore.latestDiagnosticTime(this)));
            diagnosticView.setText(getString(
                    R.string.diagnostic_summary,
                    time,
                    json.optString("targetVersionName", "?"),
                    json.optLong("targetVersionCode", -1),
                    json.optInt("actualHookCount", 0),
                    json.optInt("expectedHookCount", 0)));
        } catch (Exception error) {
            diagnosticView.setText(R.string.diagnostic_invalid);
        }
    }

    private void setControlsEnabled(boolean enabled) {
        resolverSwitch.setEnabled(enabled);
        photoSwitch.setEnabled(enabled);
        readReceiptSwitch.setEnabled(enabled);
        antiRevokeSwitch.setEnabled(enabled);
        voiceForwardSwitch.setEnabled(enabled);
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

    private Button button(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        return button;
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

    private LinearLayout.LayoutParams compactSpaced() {
        LinearLayout.LayoutParams params = matchWidth();
        params.topMargin = dp(6);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
