package io.github.lqb9.sidekicktool;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Location picker for the attendance location, rendered as the Tencent H5 picker.
 *
 * <p>This runs in the module app, not in the hooked process. The module app declares
 * {@code INTERNET} and does the talking to {@code apis.map.qq.com}; the target process never
 * loads a map, opens a socket for one, or sees the key. The picked point travels back through
 * the framework's remote preferences as a single request string, which the hooked process
 * turns into a saved location profile.</p>
 *
 * <p>The picker is opt-in. The switch on this screen publishes one flag to the hooked process,
 * and the quick menu's 地图选点 button opens this screen only while that flag is set; with the
 * switch off — or with no key filled in — that button keeps opening the target's own picker.
 * The state line under the switch spells out which of the two will happen, because the key
 * itself never has to leave this screen.</p>
 *
 * <p>The key belongs to the user: they create one at lbs.qq.com bound to an application name,
 * and the picker sends that application name as the {@code referer} parameter. Nothing is
 * baked into this build, so a leaked APK leaks no key.</p>
 *
 * <p>Exported because the quick menu inside the target app is what opens it, and the target is
 * a different package. It holds no privileged action: it writes one preference group that only
 * the module can read.</p>
 */
public final class MapPickerActivity extends Activity {

    /** Intercepted before any DNS lookup, so the reserved TLD never resolves. */
    private static final String CALLBACK_HOST = "sidekick-tool.invalid";
    private static final String REQUEST_URL =
            "https://apis.map.qq.com/tools/locpicker?search=1&type=0"
                    + "&backurl=https%3A%2F%2Fsidekick-tool.invalid%2Fpicked";

    private static final int TITLE_COLOR = Color.rgb(32, 38, 57);
    private static final int SUMMARY_COLOR = Color.rgb(100, 107, 125);
    private static final int ACCENT_COLOR = Color.rgb(63, 81, 181);
    private static final int PAGE_COLOR = Color.rgb(246, 247, 251);
    private static final int CARD_BORDER_COLOR = Color.rgb(228, 231, 239);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences preferences;
    private LinearLayout configPanel;
    private TextView stateView;
    private TextView configSummary;
    private TextView statusView;
    private Switch enableSwitch;
    private EditText keyField;
    private EditText refererField;
    private WebView webView;
    private boolean submitted;
    private boolean loaded;
    private boolean bindingSwitch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = MapPickState.preferences(this);
        setContentView(createContent());
        renderConfiguration();
        // Covers the case where the flag was never published: a fresh install upgrades from a
        // build that had no switch at all, so the first open settles it for the quick menu.
        MapPickState.publish(this);
        handler.postDelayed(this::loadPicker, 150L);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    private View createContent() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(PAGE_COLOR);

        TextView title = new TextView(this);
        title.setText("地图选点");
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(TITLE_COLOR);
        title.setPadding(dp(20), dp(18), dp(20), dp(4));
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("选区内的位置会直接写成企业微信打卡使用的位置。"
                + "启用后，企业微信快捷菜单的「地图选点」打开的就是这张地图；关闭则继续用企业微信自带的地图。");
        subtitle.setTextSize(12);
        subtitle.setTextColor(SUMMARY_COLOR);
        subtitle.setPadding(dp(20), 0, dp(20), dp(8));
        root.addView(subtitle);

        LinearLayout configCard = new LinearLayout(this);
        configCard.setOrientation(LinearLayout.VERTICAL);
        configCard.setBackground(rounded(Color.WHITE, 12, CARD_BORDER_COLOR));
        configCard.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.setMargins(dp(16), dp(4), dp(16), dp(8));
        root.addView(configCard, cardParams);

        LinearLayout switchRow = new LinearLayout(this);
        switchRow.setOrientation(LinearLayout.HORIZONTAL);
        switchRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView switchLabel = new TextView(this);
        switchLabel.setText("启用自建地图选点");
        switchLabel.setTextSize(15);
        switchLabel.setTextColor(TITLE_COLOR);
        switchLabel.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        switchLabel.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        switchRow.addView(switchLabel);
        enableSwitch = new Switch(this);
        enableSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (bindingSwitch) {
                return;
            }
            preferences.edit().putBoolean(MapPickState.ENABLED_STORE, checked).apply();
            MapPickState.publish(this);
            renderConfiguration();
            if (checked) {
                // The map was not loaded while the switch was off, so this is the first load.
                loaded = false;
                loadPicker();
            } else {
                show("已关闭自建地图选点：企业微信「地图选点」会用它自带的地图。"
                        + "打开开关即可改用这里的地图。");
            }
        });
        switchRow.addView(enableSwitch);
        configCard.addView(switchRow);

        stateView = new TextView(this);
        stateView.setTextSize(12);
        stateView.setTextColor(SUMMARY_COLOR);
        stateView.setPadding(0, dp(4), 0, dp(8));
        configCard.addView(stateView);

        LinearLayout summaryRow = new LinearLayout(this);
        summaryRow.setOrientation(LinearLayout.HORIZONTAL);
        summaryRow.setGravity(Gravity.CENTER_VERTICAL);
        configSummary = new TextView(this);
        configSummary.setTextSize(12);
        configSummary.setTextColor(SUMMARY_COLOR);
        configSummary.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        summaryRow.addView(configSummary);
        TextView edit = new TextView(this);
        edit.setText("修改 Key");
        edit.setTextSize(13);
        edit.setTextColor(ACCENT_COLOR);
        edit.setPadding(dp(12), dp(4), dp(4), dp(4));
        edit.setOnClickListener(view -> toggleConfig());
        summaryRow.addView(edit);
        configCard.addView(summaryRow);

        TextView hint = new TextView(this);
        hint.setText("在 lbs.qq.com 控制台创建应用并添加 Key，创建时勾选 WebServiceAPI。"
                + "应用名称就是下面的「应用名」，两边必须完全一致。\n"
                + "Key 只保存在模块自己的存储里，不会写进企业微信，也不随安装包分发。");
        hint.setTextSize(11);
        hint.setTextColor(SUMMARY_COLOR);
        hint.setPadding(0, dp(6), 0, dp(6));
        configCard.addView(hint);

        keyField = field("腾讯地图 Key");
        refererField = field("应用名（控制台里的应用名称）");
        configPanel = new LinearLayout(this);
        configPanel.setOrientation(LinearLayout.VERTICAL);
        configPanel.addView(keyField);
        configPanel.addView(refererField);
        Button save = new Button(this);
        save.setText("保存并加载");
        save.setTextSize(13);
        save.setOnClickListener(view -> saveConfiguration());
        configPanel.addView(save);
        configCard.addView(configPanel);

        statusView = new TextView(this);
        statusView.setTextSize(12);
        statusView.setTextColor(SUMMARY_COLOR);
        statusView.setPadding(dp(20), 0, dp(20), dp(6));
        root.addView(statusView);

        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        webView.setWebViewClient(new PickerClient());
        root.addView(webView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        applySystemBarInsets(root);
        return root;
    }

    private void applySystemBarInsets(View root) {
        root.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            int top;
            int bottom;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Insets bars = windowInsets.getInsets(WindowInsets.Type.systemBars());
                top = bars.top;
                bottom = bars.bottom;
            } else {
                top = windowInsets.getSystemWindowInsetTop();
                bottom = windowInsets.getSystemWindowInsetBottom();
            }
            view.setPadding(0, top, 0, bottom);
            return windowInsets;
        });
    }

    private EditText field(String hint) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setTextSize(13);
        input.setSingleLine(true);
        input.setInputType(
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        return input;
    }

    private void renderConfiguration() {
        String key = preferences.getString(MapPickState.KEY_STORE, "");
        String referer = preferences.getString(MapPickState.REFERER_STORE, "");
        boolean configured = MapPickState.configured(preferences);
        boolean requested = MapPickState.requested(preferences);
        boolean effective = MapPickState.effective(preferences);

        keyField.setText(key);
        refererField.setText(referer);
        // Guarded: the listener publishes and reloads, so rendering the stored state must not
        // look like a user toggle.
        bindingSwitch = true;
        enableSwitch.setChecked(requested);
        bindingSwitch = false;
        configPanel.setVisibility(configured ? View.GONE : View.VISIBLE);
        configSummary.setText(configured
                ? "Key " + mask(key) + " · 应用名 " + referer
                : "还没有配置腾讯地图 Key");
        stateView.setText(effective
                ? "已启用：企业微信「地图选点」打开下面这张地图。"
                : configured
                        ? "已关闭：企业微信「地图选点」继续使用企业微信自带的地图。"
                        : "未就绪：填好 Key 与应用名后才会接管企业微信的「地图选点」。");
    }

    private void toggleConfig() {
        configPanel.setVisibility(
                configPanel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
    }

    private void saveConfiguration() {
        String key = keyField.getText().toString().trim();
        String referer = refererField.getText().toString().trim();
        if (key.isEmpty() || referer.isEmpty()) {
            show("Key 和应用名都要填");
            return;
        }
        SharedPreferences.Editor editor = preferences.edit()
                .putString(MapPickState.KEY_STORE, key)
                .putString(MapPickState.REFERER_STORE, referer);
        if (!preferences.contains(MapPickState.ENABLED_STORE)) {
            // Filling in a key is the clearest possible statement of intent.
            editor.putBoolean(MapPickState.ENABLED_STORE, true);
        }
        editor.apply();
        MapPickState.publish(this);
        renderConfiguration();
        configPanel.setVisibility(View.GONE);
        loaded = false;
        loadPicker();
    }

    private void loadPicker() {
        if (!MapPickState.configured(preferences)) {
            show("填好 Key 与应用名后开始加载地图");
            return;
        }
        if (!MapPickState.requested(preferences)) {
            show("已关闭自建地图选点：企业微信「地图选点」会用它自带的地图。"
                    + "打开上面的开关即可改用这里的地图。");
            return;
        }
        if (loaded || webView == null) {
            return;
        }
        loaded = true;
        show("正在加载地图…");
        webView.loadUrl(REQUEST_URL
                + "&key=" + Uri.encode(preferences.getString(MapPickState.KEY_STORE, ""))
                + "&referer=" + Uri.encode(
                        preferences.getString(MapPickState.REFERER_STORE, "")));
    }

    private static String mask(String key) {
        return key.length() <= 8 ? "****" : key.substring(0, 8) + "…";
    }

    private void show(String message) {
        if (statusView != null) {
            statusView.setText(message);
        }
    }

    private void acceptPick(String query) {
        LocationProfile profile;
        try {
            profile = MapPickValue.parseCallback(query);
        } catch (RuntimeException error) {
            show("这个点位的坐标没法解析：" + error.getMessage());
            return;
        }
        show("已选中 " + profile.name() + "，正在回传…");
        MapPickClient.submit(profile, (accepted, detail) -> {
            if (!accepted) {
                show("回传失败：" + detail);
                return;
            }
            submitted = true;
            show("已回传 " + profile.name() + "（" + profile.latitude() + ", "
                    + profile.longitude() + "），返回企业微信即可用");
            Toast.makeText(
                    this,
                    "位置已更新：" + profile.name(),
                    Toast.LENGTH_SHORT).show();
            handler.postDelayed(this::finish, 900L);
        });
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    private GradientDrawable rounded(int fill, int radiusDp, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radiusDp));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private final class PickerClient extends WebViewClient {

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            // The picker hands the same backurl through as a parameter of its own redirect, so
            // only the host itself counts as the callback. Matching on "contains" would swallow
            // that redirect and leave the WebView blank.
            if (CALLBACK_HOST.equals(uri.getHost())) {
                acceptPick(uri.getQuery());
                return true;
            }
            return false;
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (!submitted) {
                show("在地图上点一个位置，或搜索地点后选中");
            }
        }

        @Override
        public void onReceivedError(
                WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) {
                show("网页加载失败：" + error.getDescription() + "（检查网络后重新进入）");
            }
        }
    }
}
