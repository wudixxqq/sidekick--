package io.github.lqb9.sidekicktool;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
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
public final class MainActivity extends Activity implements SidekickToolApp.ServiceStateListener {
    public static final String EXTRA_DIAGNOSTIC_REPORT =
            "io.github.lqb9.sidekicktool.extra.DIAGNOSTIC_REPORT";
    private static final int REQUEST_EXPORT_DIAGNOSTIC = 1002;
    private static final int MAX_DIAGNOSTIC_CHARS = 256 * 1024;
    private static final int MIN_DIAGNOSTIC_SCHEMA = 2;
    private static final int MAX_DIAGNOSTIC_SCHEMA = 4;
    private static final String TARGET_PACKAGE = "com.tencent.wework";
    private static final String PROJECT_URL = "https://github.com/LQB9/sidekick-tool";
    private static final int TITLE_COLOR = Color.rgb(32, 38, 57);
    private static final int SUMMARY_COLOR = Color.rgb(100, 107, 125);
    private static final int ACCENT_COLOR = Color.rgb(63, 81, 181);
    private static final int ACCENT_DARK_COLOR = Color.rgb(48, 63, 159);
    private static final int PAGE_COLOR = Color.rgb(246, 247, 251);
    private static final int CARD_BORDER_COLOR = Color.rgb(228, 231, 239);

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
        acceptTransferredDiagnostic(getIntent());
        frameworkStatus = getString(R.string.status_waiting);
        diagnosticStatus = getString(R.string.diagnostic_missing);
        setContentView(createContent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (acceptTransferredDiagnostic(intent)) {
            refreshLocalState();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        SidekickToolApp.addServiceStateListener(this, true);
        refreshLocalState();
    }

    @Override
    protected void onStop() {
        SidekickToolApp.removeServiceStateListener(this);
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
        scroll.setBackgroundColor(PAGE_COLOR);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(24), dp(20), dp(24));
        scroll.addView(page, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));
        applySystemBarInsets(scroll, page);

        TextView title = text("sidekick-tool", 30, TITLE_COLOR);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setGravity(Gravity.START);
        page.addView(title, matchWidth());

        TextView subtitle = text(getString(R.string.console_description), 15, SUMMARY_COLOR);
        subtitle.setPadding(dp(1), dp(7), dp(1), dp(10));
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
        informationView.setBackground(roundedBackground(
                Color.rgb(237, 240, 252), 12, 1, Color.rgb(213, 218, 242)));
        informationView.setElevation(dp(1));
        informationView.setTextIsSelectable(true);
        page.addView(informationView, spaced());

        TextView project = text(
                "GitHub 项目  ↗\n" + PROJECT_URL,
                15,
                Color.WHITE);
        project.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        project.setGravity(Gravity.CENTER);
        project.setPadding(dp(14), dp(12), dp(14), dp(12));
        project.setBackground(roundedRipple(
                ACCENT_COLOR, Color.argb(70, 255, 255, 255), 12,
                1, ACCENT_DARK_COLOR));
        project.setElevation(dp(2));
        project.setContentDescription(getString(R.string.github_project));
        project.setOnClickListener(view -> openProject());
        page.addView(project, spaced());

        exportDiagnosticButton = button(getString(R.string.export_diagnostic));
        exportDiagnosticButton.setTextColor(ACCENT_DARK_COLOR);
        exportDiagnosticButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        exportDiagnosticButton.setBackground(roundedRipple(
                Color.rgb(232, 235, 248), Color.argb(44, 63, 81, 181), 11, 0, 0));
        exportDiagnosticButton.setOnClickListener(view -> chooseDiagnosticDestination());
        page.addView(exportDiagnosticButton, spaced());

        TextView privacy = text(getString(R.string.console_privacy_note), 13, Color.GRAY);
        privacy.setPadding(dp(2), dp(12), dp(2), dp(14));
        page.addView(privacy, matchWidth());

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
        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(
                    Intent.EXTRA_TITLE,
                    "sidekick-tool-runtime-diagnostic-" + System.currentTimeMillis() + ".json");
            startActivityForResult(intent, REQUEST_EXPORT_DIAGNOSTIC);
        } catch (RuntimeException error) {
            Toast.makeText(
                    this,
                    getString(R.string.diagnostic_export_failed, describe(error)),
                    Toast.LENGTH_LONG).show();
        }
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
            exportDiagnosticButton.setEnabled(true);
            exportDiagnosticButton.setAlpha(report == null ? 0.72f : 1f);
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
                    disabledFeatures,
                    json.optString("moduleVersion", "?"));
        } catch (Exception error) {
            diagnosticStatus = getString(R.string.diagnostic_invalid);
        }
        renderInformation();
    }

    private boolean acceptTransferredDiagnostic(Intent intent) {
        if (intent == null) {
            return false;
        }
        try {
            String report = intent.getStringExtra(EXTRA_DIAGNOSTIC_REPORT);
            intent.removeExtra(EXTRA_DIAGNOSTIC_REPORT);
            if (report == null || report.length() > MAX_DIAGNOSTIC_CHARS) {
                return false;
            }
            JSONObject json = new JSONObject(report);
            int schema = json.optInt("schema");
            if ((schema < MIN_DIAGNOSTIC_SCHEMA || schema > MAX_DIAGNOSTIC_SCHEMA)
                    || !TARGET_PACKAGE.equals(json.optString("targetPackage"))) {
                return false;
            }
            LocalDataStore.saveDiagnostic(this, report);
            return true;
        } catch (Exception ignored) {
            return false;
        }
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

    private void applySystemBarInsets(ScrollView scroll, LinearLayout page) {
        int horizontal = dp(20);
        int top = dp(24);
        int bottom = dp(24);
        scroll.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            int insetLeft;
            int insetTop;
            int insetRight;
            int insetBottom;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Insets bars = windowInsets.getInsets(WindowInsets.Type.systemBars());
                insetLeft = bars.left;
                insetTop = bars.top;
                insetRight = bars.right;
                insetBottom = bars.bottom;
            } else {
                insetLeft = windowInsets.getSystemWindowInsetLeft();
                insetTop = windowInsets.getSystemWindowInsetTop();
                insetRight = windowInsets.getSystemWindowInsetRight();
                insetBottom = windowInsets.getSystemWindowInsetBottom();
            }
            page.setPadding(
                    horizontal + insetLeft,
                    top + insetTop,
                    horizontal + insetRight,
                    bottom + insetBottom);
            return windowInsets;
        });
        scroll.post(scroll::requestApplyInsets);
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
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
        SpannableStringBuilder label = new SpannableStringBuilder(title + "\n" + summary);
        label.setSpan(new StyleSpan(Typeface.BOLD), 0, title.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int summaryStart = title.length() + 1;
        label.setSpan(new ForegroundColorSpan(SUMMARY_COLOR), summaryStart, label.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        label.setSpan(new RelativeSizeSpan(0.86f), summaryStart, label.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        feature.setText(label);
        feature.setTextSize(15);
        feature.setTextColor(TITLE_COLOR);
        feature.setGravity(Gravity.CENTER_VERTICAL);
        feature.setPadding(dp(14), dp(14), dp(14), dp(14));
        feature.setBackground(roundedBackground(Color.WHITE, 12, 1, CARD_BORDER_COLOR));
        feature.setElevation(dp(1));
        styleSwitch(feature);
        return feature;
    }

    private Button button(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setStateListAnimator(null);
        return button;
    }

    @SuppressWarnings("deprecation")
    private void styleSwitch(Switch control) {
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        control.setThumbTintList(new ColorStateList(states, new int[]{
                ACCENT_COLOR,
                Color.rgb(187, 191, 201)
        }));
        control.setTrackTintList(new ColorStateList(states, new int[]{
                Color.rgb(159, 168, 218),
                Color.rgb(220, 223, 230)
        }));
    }

    private GradientDrawable roundedBackground(
            int color, int radiusDp, int strokeDp, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) {
            drawable.setStroke(dp(strokeDp), strokeColor);
        }
        return drawable;
    }

    private RippleDrawable roundedRipple(
            int color, int rippleColor, int radiusDp, int strokeDp, int strokeColor) {
        GradientDrawable content = roundedBackground(color, radiusDp, strokeDp, strokeColor);
        GradientDrawable mask = roundedBackground(Color.WHITE, radiusDp, 0, 0);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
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
