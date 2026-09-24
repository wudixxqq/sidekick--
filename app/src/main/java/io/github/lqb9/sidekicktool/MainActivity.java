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

import io.github.libxposed.service.XposedService;

/**
 * Small module console. Feature-specific settings intentionally live in the in-host quick menu.
 *
 * <p>The runtime diagnostic is no longer received or exported here. It is rendered inside the
 * host's own quick menu and copied to the clipboard from there, which keeps the module app out of
 * the host's package-visibility picture and leaves no report on disk.</p>
 */
public final class MainActivity extends Activity implements SidekickToolApp.ServiceStateListener {
    private static final String PROJECT_URL = "https://github.com/LQB9/sidekick-tool";
    private static final int TITLE_COLOR = Color.rgb(32, 38, 57);
    private static final int SUMMARY_COLOR = Color.rgb(100, 107, 125);
    private static final int ACCENT_COLOR = Color.rgb(63, 81, 181);
    private static final int ACCENT_DARK_COLOR = Color.rgb(48, 63, 159);
    private static final int PAGE_COLOR = Color.rgb(246, 247, 251);
    private static final int CARD_BORDER_COLOR = Color.rgb(228, 231, 239);

    private TextView informationView;
    private Switch resolverSwitch;
    private Switch quickMenuSwitch;
    private boolean bindingPreferences;
    private XposedService currentService;
    private String frameworkStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        frameworkStatus = getString(R.string.status_waiting);
        setContentView(createContent());
    }

    @Override
    protected void onStart() {
        super.onStart();
        SidekickToolApp.addServiceStateListener(this, true);
        // Republish which map the quick menu should open: the flag lives in the remote
        // preferences, and this is the cheapest moment to make sure it matches the switch.
        MapPickState.publish(this);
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

        // The picker usually opens from the quick menu inside the target app. This entry is
        // for the first run, when the map key has to be entered, and for checking it later.
        Button mapPicker = button("地图选点（腾讯地图 Key 设置）");
        mapPicker.setOnClickListener(ignored -> startActivity(
                new Intent(this, MapPickerActivity.class)));
        page.addView(mapPicker, spaced());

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

        TextView privacy = text(getString(R.string.console_privacy_note), 13, Color.GRAY);
        privacy.setPadding(dp(2), dp(12), dp(2), dp(14));
        page.addView(privacy, matchWidth());

        setControlsEnabled(false);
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


    private void renderInformation() {
        if (informationView == null) {
            return;
        }
        informationView.setText(getString(
                R.string.console_information,
                BuildConfig.VERSION_NAME,
                frameworkStatus));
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
