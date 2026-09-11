package io.github.lqb9.worktune;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Paint;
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

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.Date;

import io.github.libxposed.service.XposedService;

/**
 * Small module console. Feature-specific settings intentionally live in the in-host quick menu.
 */
public final class MainActivity extends Activity implements WorkTuneApp.ServiceStateListener {
    private static final int REQUEST_EXPORT_DIAGNOSTIC = 1002;
    private static final String PROJECT_URL = "https://github.com/LQB9/worktune-lsposed";

    private TextView informationView;
    private Button exportDiagnosticButton;
    private Switch resolverSwitch;
    private Switch quickMenuSwitch;
    private boolean bindingPreferences;
    private XposedService currentService;
    private String frameworkStatus;
    private String diagnosticStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        frameworkStatus = getString(R.string.status_waiting);
        diagnosticStatus = getString(R.string.diagnostic_missing);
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
        if (requestCode == REQUEST_EXPORT_DIAGNOSTIC
                && resultCode == RESULT_OK
                && data != null
                && data.getData() != null) {
            exportDiagnostic(data.getData());
        }
    }

    private View createContent() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), dp(28), dp(24), dp(24));
        scroll.addView(page, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));

        TextView title = text("WorkTune", 30, Color.rgb(32, 38, 57));
        title.setGravity(Gravity.START);
        page.addView(title, matchWidth());

        TextView subtitle = text(getString(R.string.console_description), 15, Color.DKGRAY);
        subtitle.setPadding(0, dp(8), 0, dp(12));
        page.addView(subtitle, matchWidth());

        resolverSwitch = featureSwitch(
                getString(R.string.resolver_title),
                getString(R.string.resolver_summary));
        resolverSwitch.setOnCheckedChangeListener((button, checked) ->
                updatePreference(FeaturePreferences.KEY_RESOLVER_ENABLED, checked));
        page.addView(resolverSwitch, spaced());

        quickMenuSwitch = featureSwitch(
                getString(R.string.quick_menu_title),
                getString(R.string.quick_menu_summary));
        quickMenuSwitch.setOnCheckedChangeListener((button, checked) ->
                updatePreference(FeaturePreferences.KEY_QUICK_MENU, checked));
        page.addView(quickMenuSwitch, spaced());

        informationView = text("", 14, Color.rgb(42, 47, 65));
        informationView.setPadding(dp(14), dp(14), dp(14), dp(14));
        informationView.setBackgroundColor(Color.rgb(238, 240, 252));
        informationView.setTextIsSelectable(true);
        page.addView(informationView, spaced());

        exportDiagnosticButton = button(getString(R.string.export_diagnostic));
        exportDiagnosticButton.setOnClickListener(view -> chooseDiagnosticDestination());
        page.addView(exportDiagnosticButton, spaced());

        TextView privacy = text(getString(R.string.console_privacy_note), 13, Color.GRAY);
        privacy.setPadding(dp(2), dp(12), dp(2), dp(14));
        page.addView(privacy, matchWidth());

        TextView project = text(PROJECT_URL, 14, Color.rgb(63, 81, 181));
        project.setPaintFlags(project.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        project.setGravity(Gravity.CENTER_HORIZONTAL);
        project.setPadding(0, dp(10), 0, dp(4));
        project.setContentDescription(getString(R.string.github_project));
        project.setOnClickListener(view -> openProject());
        page.addView(project, matchWidth());

        setControlsEnabled(false);
        refreshLocalState();
        return scroll;
    }

    private void bindService(XposedService service) {
        currentService = service;
        if (service == null) {
            frameworkStatus = getString(R.string.status_unavailable);
            setControlsEnabled(false);
            renderInformation();
            return;
        }

        try {
            SharedPreferences preferences = service.getRemotePreferences(FeaturePreferences.GROUP);
            bindingPreferences = true;
            resolverSwitch.setChecked(preferences.getBoolean(
                    FeaturePreferences.KEY_RESOLVER_ENABLED, true));
            quickMenuSwitch.setChecked(preferences.getBoolean(
                    FeaturePreferences.KEY_QUICK_MENU, true));
            bindingPreferences = false;
            frameworkStatus = getString(
                    R.string.status_connected,
                    service.getFrameworkName(),
                    service.getApiVersion());
            setControlsEnabled(true);
        } catch (RuntimeException error) {
            bindingPreferences = false;
            currentService = null;
            frameworkStatus = getString(R.string.status_unavailable);
            setControlsEnabled(false);
        }
        renderInformation();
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
            Toast.makeText(this, R.string.preference_update_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void chooseDiagnosticDestination() {
        if (LocalDataStore.latestDiagnostic(this) == null) {
            Toast.makeText(this, R.string.diagnostic_missing, Toast.LENGTH_SHORT).show();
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
        try (OutputStream output = getContentResolver().openOutputStream(destination, "wt")) {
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
        String report = LocalDataStore.latestDiagnostic(this);
        if (exportDiagnosticButton != null) {
            exportDiagnosticButton.setEnabled(report != null);
        }
        if (report == null) {
            diagnosticStatus = getString(R.string.diagnostic_missing);
            renderInformation();
            return;
        }
        try {
            JSONObject json = new JSONObject(report);
            String time = DateFormat.getDateTimeInstance().format(new Date(
                    LocalDataStore.latestDiagnosticTime(this)));
            int actual = json.optInt("actualHookCount", 0);
            int expected = json.optInt("expectedHookCount", 0);
            int disabledFeatures = countDisabledFeatures(json.optJSONArray("hookInstallations"));
            diagnosticStatus = getString(
                    R.string.diagnostic_console_summary,
                    time,
                    json.optString("targetVersionName", "?"),
                    json.optLong("targetVersionCode", -1),
                    actual,
                    expected,
                    disabledFeatures);
        } catch (Exception error) {
            diagnosticStatus = getString(R.string.diagnostic_invalid);
        }
        renderInformation();
    }

    private int countDisabledFeatures(JSONArray installations) {
        if (installations == null) {
            return 0;
        }
        int count = 0;
        for (int index = 0; index < installations.length(); index++) {
            JSONObject installation = installations.optJSONObject(index);
            if (installation != null && !installation.optBoolean("success", false)) {
                count++;
            }
        }
        return count;
    }

    private void renderInformation() {
        if (informationView == null) {
            return;
        }
        informationView.setText(getString(
                R.string.console_information,
                BuildConfig.VERSION_NAME,
                frameworkStatus,
                diagnosticStatus));
    }

    private void openProject() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PROJECT_URL)));
        } catch (RuntimeException error) {
            Toast.makeText(this, R.string.browser_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    private void setControlsEnabled(boolean enabled) {
        resolverSwitch.setEnabled(enabled);
        quickMenuSwitch.setEnabled(enabled);
    }

    @SuppressWarnings("deprecation")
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
        params.topMargin = dp(12);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
