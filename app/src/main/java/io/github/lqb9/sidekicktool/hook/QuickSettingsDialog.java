package io.github.lqb9.sidekicktool.hook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.github.lqb9.sidekicktool.BuildConfig;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.LocationProfile;
import io.github.lqb9.sidekicktool.ProfileHistory;
import io.github.lqb9.sidekicktool.WifiProfile;

/** Clean-room recreation of the compact 1.9.9 quick-settings layout. */
final class QuickSettingsDialog {
    static final int REQUEST_NATIVE_LOCATION = 0x5754;
    static final int REQUEST_PHOTO_IMPORT = 0x5755;

    /** How many log lines the on-screen panel shows; the exported file keeps them all. */
    private static final int DIAGNOSTIC_LOG_TAIL = 40;

    private static final int TITLE_COLOR = Color.rgb(32, 33, 36);
    private static final int SUMMARY_COLOR = Color.rgb(117, 117, 117);
    private static final int ACCENT_COLOR = Color.rgb(63, 81, 181);
    private static final int ACCENT_DARK_COLOR = Color.rgb(48, 63, 159);
    private static final int PAGE_COLOR = Color.rgb(246, 247, 251);
    private static final int CARD_COLOR = Color.WHITE;
    private static final int CARD_BORDER_COLOR = Color.rgb(228, 231, 239);
    private static final int BUTTON_COLOR = Color.rgb(237, 240, 249);
    private static final int DIAGNOSTIC_COLOR = Color.rgb(232, 245, 239);
    private static final int DIAGNOSTIC_TEXT_COLOR = Color.rgb(34, 112, 73);
    private static WeakReference<QuickSettingsDialog> active = new WeakReference<>(null);
    private static String lastBlurState;

    private final Activity activity;
    private final SharedPreferences preferences;
    private final LinearLayout page;

    private AlertDialog dialog;
    private Switch location;
    private Switch photo;
    private Switch wifi;
    private Switch watermark;
    private Switch antiRevoke;
    private Switch receipt;
    private Switch voice;
    private Switch blur;
    private Switch tablet;
    private LinearLayout locationDetails;
    private LinearLayout photoDetails;
    private LinearLayout wifiDetails;
    private LinearLayout chatDetails;
    private LinearLayout interfaceDetails;
    private TextView locationSummary;
    private TextView photoSummary;
    private TextView wifiSummary;
    private TextView chatHeader;
    private TextView interfaceHeader;
    private ImageView photoPreview;

    private QuickSettingsDialog(Activity activity, SharedPreferences preferences) {
        this.activity = activity;
        this.preferences = preferences;
        page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(14), dp(10), dp(14), dp(12));
        page.setBackgroundColor(PAGE_COLOR);
    }

    static void show(Context context, SharedPreferences preferences) {
        Activity activity = activityFrom(context);
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            Toast.makeText(context, "当前界面无法打开 sidekick-tool", Toast.LENGTH_SHORT).show();
            return;
        }
        activity.runOnUiThread(() -> new QuickSettingsDialog(activity, preferences).show());
    }

    static void refreshLocationFromStorage() {
        QuickSettingsDialog current = active.get();
        if (current != null) {
            current.activity.runOnUiThread(current::refreshLocationSummary);
        }
    }

    static void refreshPhotoFromStorage() {
        QuickSettingsDialog current = active.get();
        if (current != null) {
            current.activity.runOnUiThread(current::refreshPhotoSummary);
        }
    }

    private void show() {
        if (preferences == null) {
            Toast.makeText(activity, "LSPosed 设置服务不可用", Toast.LENGTH_SHORT).show();
            return;
        }
        buildContent();
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.addView(page, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));
        dialog = new AlertDialog.Builder(activity)
                .setView(scroll)
                .setNegativeButton("关闭", null)
                .create();
        dialog.setOnShowListener(ignored -> {
            active = new WeakReference<>(this);
            applyBlur();
        });
        dialog.setOnDismissListener(ignored -> {
            if (active.get() == this) {
                active.clear();
            }
        });
        dialog.show();
    }

    private void buildContent() {
        addHeader();
        addDiagnosticButton();

        LinearLayout locationCard = card();
        location = addPrimarySwitch(
                locationCard,
                "开启定位修改",
                enabled(FeaturePreferences.KEY_LOCATION_SPOOF, false));
        locationDetails = detailGroup();
        locationSummary = summaryText();
        locationDetails.addView(locationSummary, matchWidth());
        locationDetails.addView(fourButtonRow(
                "地图选点", ignored -> openNativeMap(),
                "手动编辑", ignored -> editLocation(),
                "粘贴坐标", ignored -> pasteCoordinates(),
                "历史记录", ignored -> chooseLocationHistory()), matchWidth());
        locationCard.addView(locationDetails, matchWidth());
        addCard(locationCard);

        LinearLayout photoCard = card();
        photo = addPrimarySwitch(
                photoCard,
                "打卡照片替换",
                enabled(FeaturePreferences.KEY_REPLACE_PHOTO, false));
        photoDetails = detailGroup();
        photoSummary = summaryText();
        photoDetails.addView(photoSummary, matchWidth());
        photoPreview = new ImageView(activity);
        photoPreview.setAdjustViewBounds(true);
        photoPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photoPreview.setClipToOutline(true);
        photoPreview.setBackground(roundedBackground(Color.rgb(225, 228, 236), 10, 0, 0));
        LinearLayout.LayoutParams previewParams = matchWidth();
        previewParams.height = dp(132);
        previewParams.topMargin = dp(4);
        photoDetails.addView(photoPreview, previewParams);
        addFullButton(photoDetails, "选择图片", ignored -> choosePhoto());
        photoCard.addView(photoDetails, matchWidth());
        addCard(photoCard);

        LinearLayout wifiCard = card();
        wifi = addPrimarySwitch(
                wifiCard,
                "开启wifi模拟",
                enabled(FeaturePreferences.KEY_WIFI_SPOOF, false));
        wifiDetails = detailGroup();
        wifiSummary = summaryText();
        wifiDetails.addView(wifiSummary, matchWidth());
        wifiDetails.addView(threeButtonRow(
                "获取当前", ignored -> captureWifi(),
                "手动编辑", ignored -> editWifi(),
                "历史记录", ignored -> chooseWifiHistory()), matchWidth());
        wifiCard.addView(wifiDetails, matchWidth());
        addCard(wifiCard);

        LinearLayout chatCard = card();
        chatHeader = expandableHeader();
        chatDetails = detailGroup();
        watermark = addDescribedSwitch(
                chatDetails,
                "隐藏聊天水印",
                "移除聊天界面的浮水印",
                FeaturePreferences.KEY_CHAT_WATERMARK);
        antiRevoke = addDescribedSwitch(
                chatDetails,
                "撤回消息保留",
                "撤回的消息不再从列表中消失",
                FeaturePreferences.KEY_ANTI_REVOKE);
        receipt = addDescribedSwitch(
                chatDetails,
                "已读回执拦截",
                "拦截已读与回执 ACK 上报",
                FeaturePreferences.KEY_HIDE_READ_RECEIPT);
        voice = addDescribedSwitch(
                chatDetails,
                "语音消息转发",
                "开启后长按语音消息可选择转发",
                FeaturePreferences.KEY_VOICE_FORWARD);
        chatDetails.setVisibility(View.GONE);
        updateChatHeader();
        chatHeader.setOnClickListener(view -> {
            toggle(chatDetails);
            updateChatHeader();
        });
        chatCard.addView(chatHeader, matchWidth());
        chatCard.addView(chatDetails, matchWidth());
        addCard(chatCard);

        LinearLayout interfaceCard = card();
        interfaceHeader = expandableHeader();
        interfaceDetails = detailGroup();
        blur = addDescribedSwitch(
                interfaceDetails,
                "企业背景模糊",
                "用系统背景模糊，不改动企业微信界面",
                FeaturePreferences.KEY_BACKGROUND_BLUR);
        tablet = addDescribedSwitch(
                interfaceDetails,
                "平板模式模拟",
                "实验功能，重启企业微信后生效",
                FeaturePreferences.KEY_TABLET_MODE);
        interfaceDetails.setVisibility(View.GONE);
        updateInterfaceHeader();
        interfaceHeader.setOnClickListener(view -> {
            toggle(interfaceDetails);
            updateInterfaceHeader();
        });
        interfaceCard.addView(interfaceHeader, matchWidth());
        interfaceCard.addView(interfaceDetails, matchWidth());
        addCard(interfaceCard);

        bindExpandableSwitch(location, FeaturePreferences.KEY_LOCATION_SPOOF,
                "定位修改", locationDetails);
        bindExpandableSwitch(photo, FeaturePreferences.KEY_REPLACE_PHOTO,
                "打卡照片替换", photoDetails);
        bindExpandableSwitch(wifi, FeaturePreferences.KEY_WIFI_SPOOF,
                "wifi模拟", wifiDetails);
        bindSwitch(watermark, FeaturePreferences.KEY_CHAT_WATERMARK, "隐藏聊天水印",
                this::updateChatHeader);
        bindSwitch(antiRevoke, FeaturePreferences.KEY_ANTI_REVOKE, "撤回消息保留",
                this::updateChatHeader);
        bindSwitch(receipt, FeaturePreferences.KEY_HIDE_READ_RECEIPT, "已读回执拦截",
                this::updateChatHeader);
        bindSwitch(voice, FeaturePreferences.KEY_VOICE_FORWARD, "语音消息转发",
                this::updateChatHeader);
        bindSwitch(blur, FeaturePreferences.KEY_BACKGROUND_BLUR, "企业背景模糊", () -> {
            updateInterfaceHeader();
            applyBlur();
        });
        bindSwitch(tablet, FeaturePreferences.KEY_TABLET_MODE, "平板模式模拟",
                this::updateInterfaceHeader);

        locationDetails.setVisibility(location.isChecked() ? View.VISIBLE : View.GONE);
        photoDetails.setVisibility(photo.isChecked() ? View.VISIBLE : View.GONE);
        wifiDetails.setVisibility(wifi.isChecked() ? View.VISIBLE : View.GONE);
        chatDetails.setVisibility(View.GONE);
        interfaceDetails.setVisibility(View.GONE);
        updateChatHeader();
        updateInterfaceHeader();
        refreshLocationSummary();
        refreshPhotoSummary();
        refreshWifiSummary();
    }

    private void addHeader() {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(4), dp(4), dp(7));
        TextView title = text("sidekick-tool", 23, TITLE_COLOR);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        row.addView(title, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView version = text("V" + BuildConfig.VERSION_NAME, 12, ACCENT_DARK_COLOR);
        version.setGravity(Gravity.CENTER);
        version.setPadding(dp(9), dp(4), dp(9), dp(4));
        version.setBackground(roundedBackground(Color.rgb(231, 234, 249), 20, 0, 0));
        LinearLayout.LayoutParams versionParams = wrapContent();
        row.addView(version, versionParams);
        page.addView(row, matchWidth());
    }

    private void addDiagnosticButton() {
        String report = RuntimeDiagnosticReport.latest();
        String label = report == null || report.isBlank()
                ? "● 正在检测　诊断中心  ›"
                : "● 检测完成　诊断中心  ›";
        Button button = button(label);
        button.setTextSize(13);
        button.setTextColor(DIAGNOSTIC_TEXT_COLOR);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setBackground(roundedRipple(
                DIAGNOSTIC_COLOR, Color.argb(42, 34, 112, 73), 11));
        button.setOnClickListener(ignored -> showDiagnostic());
        LinearLayout.LayoutParams params = matchWidth();
        params.bottomMargin = dp(3);
        page.addView(button, params);
    }

    @SuppressWarnings("deprecation")
    private Switch addPrimarySwitch(
            LinearLayout parent, String label, boolean checked) {
        Switch control = new Switch(activity);
        control.setText(label);
        control.setTextSize(17);
        control.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        control.setTextColor(TITLE_COLOR);
        control.setGravity(Gravity.CENTER_VERTICAL);
        control.setMinHeight(dp(50));
        control.setChecked(checked);
        styleSwitch(control);
        parent.addView(control, matchWidth());
        return control;
    }

    @SuppressWarnings("deprecation")
    private Switch addDescribedSwitch(
            LinearLayout parent,
            String title,
            String description,
            String key) {
        Switch control = new Switch(activity);
        control.setText(title);
        control.setTextSize(15);
        control.setTextColor(TITLE_COLOR);
        control.setGravity(Gravity.CENTER_VERTICAL);
        control.setMinHeight(dp(36));
        control.setChecked(enabled(key, false));
        styleSwitch(control);
        parent.addView(control, matchWidth());
        TextView summary = text(description, 12, SUMMARY_COLOR);
        summary.setPadding(dp(2), 0, dp(38), dp(7));
        parent.addView(summary, matchWidth());
        return control;
    }

    private TextView expandableHeader() {
        TextView header = text("", 16, TITLE_COLOR);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinHeight(dp(48));
        header.setPadding(dp(2), dp(4), dp(4), dp(4));
        header.setClickable(true);
        header.setFocusable(true);
        header.setBackground(roundedRipple(
                Color.TRANSPARENT, Color.argb(36, 63, 81, 181), 9));
        return header;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(3), dp(12), dp(4));
        card.setBackground(roundedBackground(CARD_COLOR, 13, 1, CARD_BORDER_COLOR));
        card.setElevation(dp(1));
        return card;
    }

    private void addCard(LinearLayout card) {
        LinearLayout.LayoutParams params = matchWidth();
        params.topMargin = dp(8);
        page.addView(card, params);
    }

    private LinearLayout detailGroup() {
        LinearLayout group = new LinearLayout(activity);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setPadding(dp(2), 0, dp(2), dp(7));
        return group;
    }

    private TextView summaryText() {
        TextView view = text("", 13, SUMMARY_COLOR);
        view.setPadding(dp(2), 0, dp(2), dp(5));
        view.setTextIsSelectable(true);
        return view;
    }

    private LinearLayout threeButtonRow(
            String firstLabel, View.OnClickListener firstListener,
            String secondLabel, View.OnClickListener secondListener,
            String thirdLabel, View.OnClickListener thirdListener) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        addRowButton(row, firstLabel, firstListener, 0, dp(3));
        addRowButton(row, secondLabel, secondListener, dp(3), dp(3));
        addRowButton(row, thirdLabel, thirdListener, dp(3), 0);
        return row;
    }

    private LinearLayout fourButtonRow(
            String firstLabel, View.OnClickListener firstListener,
            String secondLabel, View.OnClickListener secondListener,
            String thirdLabel, View.OnClickListener thirdListener,
            String fourthLabel, View.OnClickListener fourthListener) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        addRowButton(row, firstLabel, firstListener, 0, dp(3));
        addRowButton(row, secondLabel, secondListener, dp(3), dp(3));
        addRowButton(row, thirdLabel, thirdListener, dp(3), dp(3));
        addRowButton(row, fourthLabel, fourthListener, dp(3), 0);
        return row;
    }

    private void addRowButton(
            LinearLayout row, String label, View.OnClickListener listener,
            int leftMargin, int rightMargin) {
        Button button = button(label);
        button.setTextSize(14);
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        params.leftMargin = leftMargin;
        params.rightMargin = rightMargin;
        row.addView(button, params);
    }

    private void addFullButton(
            LinearLayout parent, String label, View.OnClickListener listener) {
        Button button = button(label);
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = matchWidth();
        params.topMargin = dp(4);
        parent.addView(button, params);
    }

    private Button button(String label) {
        Button button = new Button(activity);
        button.setText(label);
        button.setAllCaps(false);
        button.setMinHeight(dp(42));
        button.setTextColor(ACCENT_DARK_COLOR);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setPadding(dp(10), 0, dp(10), 0);
        button.setBackground(roundedRipple(
                BUTTON_COLOR, Color.argb(44, 63, 81, 181), 9));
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

    private RippleDrawable roundedRipple(int color, int rippleColor, int radiusDp) {
        GradientDrawable content = roundedBackground(color, radiusDp, 0, 0);
        GradientDrawable mask = roundedBackground(Color.WHITE, radiusDp, 0, 0);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    private void bindExpandableSwitch(
            Switch control, String key, String label, View details) {
        control.setOnCheckedChangeListener((button, checked) -> {
            details.setVisibility(checked ? View.VISIBLE : View.GONE);
            persistBoolean(key, checked, label);
        });
    }

    private void bindSwitch(
            Switch control, String key, String label, Runnable afterChange) {
        control.setOnCheckedChangeListener((button, checked) -> {
            persistBoolean(key, checked, label);
            afterChange.run();
        });
    }

    private void persistBoolean(String key, boolean checked, String label) {
        Bundle values = new Bundle();
        values.putBoolean(key, checked);
        RemoteSettingsBridge.UpdateResult result = RemoteSettingsBridge.update(
                activity, preferences, values, false, false);
        if (!result.persisted()) {
            notifySaved(result, label);
        }
    }

    private RemoteSettingsBridge.UpdateResult persistLocation(LocationProfile profile) {
        Bundle values = new Bundle();
        values.putString(FeaturePreferences.KEY_LATITUDE, Double.toString(profile.latitude()));
        values.putString(FeaturePreferences.KEY_LONGITUDE, Double.toString(profile.longitude()));
        values.putString(FeaturePreferences.KEY_PLACE_NAME, profile.name());
        values.putString(FeaturePreferences.KEY_PLACE_ADDRESS, profile.address());
        values.putBoolean(FeaturePreferences.KEY_LOCATION_SPOOF, location.isChecked());
        RemoteSettingsBridge.UpdateResult result = RemoteSettingsBridge.update(
                activity, preferences, values, true, false);
        refreshLocationSummary();
        return result;
    }

    private RemoteSettingsBridge.UpdateResult persistWifi(WifiProfile profile) {
        Bundle values = new Bundle();
        values.putString(FeaturePreferences.KEY_WIFI_SSID, profile.ssid());
        values.putString(FeaturePreferences.KEY_WIFI_BSSID, profile.bssid());
        values.putString(FeaturePreferences.KEY_WIFI_MAC, profile.mac());
        values.putBoolean(FeaturePreferences.KEY_WIFI_SPOOF, wifi.isChecked());
        RemoteSettingsBridge.UpdateResult result = RemoteSettingsBridge.update(
                activity, preferences, values, false, true);
        refreshWifiSummary();
        return result;
    }

    /**
     * Opens the target's own location picker.
     *
     * <p>The component is a candidate rather than a constant: the first name is the one
     * this feature was written against, the rest are declared activities whose name
     * also reads like a picker. A name that no longer resolves throws immediately, so
     * trying the list costs nothing when the first entry is right — and turns a rename
     * from "the button does nothing" into "the button still works".</p>
     */
    private void openNativeMap() {
        RuntimeException lastFailure = null;
        for (String component : MapPicker.candidates(activity)) {
            try {
                Intent intent = new Intent();
                intent.setClassName(activity.getPackageName(), component);
                intent.putExtra("key_from", 4);
                intent.putExtra("key_title", "选择位置");
                activity.startActivityForResult(intent, REQUEST_NATIVE_LOCATION);
                return;
            } catch (RuntimeException error) {
                lastFailure = error;
            }
        }
        showMessage("无法打开企业微信原生地图",
                "当前版本无法打开原生地图，可改用「手动编辑」或「粘贴坐标」。\n\n"
                        + describe(lastFailure));
    }

    /**
     * Takes coordinates from anywhere as text.
     *
     * <p>This is the fallback that costs nothing: no map to render, no network, no key.
     * If the clipboard already holds something that parses, it is filled in, so the
     * common case is one tap.</p>
     */
    private void pasteCoordinates() {
        LinearLayout form = form();
        EditText field = addLabeledField(
                form, "粘贴坐标（纬度, 经度）：", clipboardCoordinates(), false);
        form.addView(text(
                "支持 26.538664, 106.80582、geo: 链接、地图 App 的分享链接。\n"
                        + "默认按「纬度, 经度」理解；若第一个数不可能是纬度，会自动交换。",
                11, SUMMARY_COLOR));

        AlertDialog editor = new AlertDialog.Builder(activity)
                .setTitle("粘贴坐标")
                .setView(form)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();
        editor.setOnShowListener(ignored -> editor.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(button -> {
                    try {
                        LocationProfile profile = LocationProfile.parseCoordinates(
                                field.getText().toString());
                        RemoteSettingsBridge.UpdateResult result = persistLocation(profile);
                        notifySaved(result, "GPS信息");
                        if (result.persisted()) {
                            editor.dismiss();
                        }
                    } catch (RuntimeException error) {
                        field.setError(error.getMessage());
                    }
                }));
        editor.show();
    }

    /** The clipboard contents when they already look like coordinates, else empty. */
    private String clipboardCoordinates() {
        try {
            ClipboardManager clipboard =
                    (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard == null || !clipboard.hasPrimaryClip()) {
                return "";
            }
            ClipData clip = clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) {
                return "";
            }
            CharSequence text = clip.getItemAt(0).coerceToText(activity);
            if (text == null) {
                return "";
            }
            String candidate = text.toString();
            LocationProfile.parseCoordinates(candidate);
            return candidate;
        } catch (RuntimeException error) {
            return "";
        }
    }

    private void editLocation() {
        LocationProfile current = LocationProfile.read(preferences);
        LinearLayout form = form();
        EditText latitude = addLabeledField(form, "纬度(Latitude)：",
                current == null ? value(FeaturePreferences.KEY_LATITUDE)
                        : Double.toString(current.latitude()), true);
        EditText longitude = addLabeledField(form, "经度(Longitude)：",
                current == null ? value(FeaturePreferences.KEY_LONGITUDE)
                        : Double.toString(current.longitude()), true);
        EditText name = addLabeledField(form, "地点：",
                current == null ? value(FeaturePreferences.KEY_PLACE_NAME) : current.name(),
                false);
        EditText address = addLabeledField(form, "地址：",
                current == null ? value(FeaturePreferences.KEY_PLACE_ADDRESS) : current.address(),
                false);

        AlertDialog editor = new AlertDialog.Builder(activity)
                .setTitle("编辑GPS信息")
                .setView(form)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();
        editor.setOnShowListener(ignored -> editor.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(button -> {
                    try {
                        LocationProfile profile = LocationProfile.parse(
                                latitude.getText().toString(), longitude.getText().toString(),
                                name.getText().toString(), address.getText().toString());
                        RemoteSettingsBridge.UpdateResult result = persistLocation(profile);
                        notifySaved(result, "GPS信息");
                        if (result.persisted()) {
                            editor.dismiss();
                        }
                    } catch (RuntimeException error) {
                        latitude.setError(error.getMessage());
                    }
                }));
        editor.show();
    }

    private void editWifi() {
        WifiProfile current = WifiProfile.read(preferences);
        LinearLayout form = form();
        EditText ssid = addLabeledField(form, "SSID:",
                current == null ? value(FeaturePreferences.KEY_WIFI_SSID) : current.ssid(), false);
        EditText bssid = addLabeledField(form, "BSSID:",
                current == null ? value(FeaturePreferences.KEY_WIFI_BSSID) : current.bssid(), false);
        EditText mac = addLabeledField(form, "MAC:",
                current == null ? value(FeaturePreferences.KEY_WIFI_MAC) : current.mac(), false);

        AlertDialog editor = new AlertDialog.Builder(activity)
                .setTitle("编辑wifi信息")
                .setView(form)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();
        editor.setOnShowListener(ignored -> editor.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(button -> {
                    try {
                        WifiProfile profile = new WifiProfile(
                                ssid.getText().toString(), bssid.getText().toString(),
                                mac.getText().toString());
                        RemoteSettingsBridge.UpdateResult result = persistWifi(profile);
                        notifySaved(result, "wifi信息");
                        if (result.persisted()) {
                            editor.dismiss();
                        }
                    } catch (RuntimeException error) {
                        ssid.setError(error.getMessage());
                    }
                }));
        editor.show();
    }

    private LinearLayout form() {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), 0, dp(20), dp(8));
        return form;
    }

    private EditText addLabeledField(
            LinearLayout form, String label, String initial, boolean decimal) {
        TextView title = text(label, 13, SUMMARY_COLOR);
        title.setPadding(0, dp(7), 0, 0);
        form.addView(title, matchWidth());
        EditText field = new EditText(activity);
        field.setText(initial);
        field.setSingleLine(true);
        field.setTextSize(15);
        if (decimal) {
            field.setInputType(InputType.TYPE_CLASS_NUMBER
                    | InputType.TYPE_NUMBER_FLAG_DECIMAL
                    | InputType.TYPE_NUMBER_FLAG_SIGNED);
        }
        form.addView(field, matchWidth());
        return field;
    }

    private void captureWifi() {
        try {
            WifiProfile profile = WifiIdentityHook.captureActual(activity);
            notifySaved(persistWifi(profile), "wifi信息");
        } catch (RuntimeException error) {
            showMessage("获取当前wifi失败", describe(error));
        }
    }

    private void chooseLocationHistory() {
        List<LocationProfile> values = new ArrayList<>(ProfileHistory.locations(preferences));
        LocationProfile current = LocationProfile.read(preferences);
        if (values.isEmpty() && current != null) {
            values.add(current);
        }
        if (values.isEmpty()) {
            showEmptyHistory("GPS历史记录");
            return;
        }
        Collections.reverse(values);
        CharSequence[] labels = new CharSequence[values.size()];
        for (int index = 0; index < values.size(); index++) {
            labels[index] = values.get(index).summary();
        }
        new AlertDialog.Builder(activity)
                .setTitle("GPS历史记录")
                .setItems(labels, (ignored, which) ->
                        notifySaved(persistLocation(values.get(which)), "GPS信息"))
                .setNegativeButton("关闭", null)
                .show();
    }

    private void chooseWifiHistory() {
        List<WifiProfile> values = new ArrayList<>(ProfileHistory.wifi(preferences));
        WifiProfile current = WifiProfile.read(preferences);
        if (values.isEmpty() && current != null) {
            values.add(current);
        }
        if (values.isEmpty()) {
            showEmptyHistory("Wifi历史记录");
            return;
        }
        Collections.reverse(values);
        CharSequence[] labels = new CharSequence[values.size()];
        for (int index = 0; index < values.size(); index++) {
            labels[index] = values.get(index).summary();
        }
        new AlertDialog.Builder(activity)
                .setTitle("Wifi历史记录")
                .setItems(labels, (ignored, which) ->
                        notifySaved(persistWifi(values.get(which)), "wifi信息"))
                .setNegativeButton("关闭", null)
                .show();
    }

    private void showEmptyHistory(String title) {
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage("无历史记录")
                .setPositiveButton("关闭", null)
                .show();
    }

    private void choosePhoto() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            activity.startActivityForResult(intent, REQUEST_PHOTO_IMPORT);
        } catch (RuntimeException error) {
            showMessage("无法打开系统图片选择器", describe(error));
        }
    }

    /**
     * Renders the diagnostic centre in place.
     *
     * <p>It is shown here rather than written to disk or handed to the module app:
     * both of those left something the host could enumerate — a self-naming
     * preferences entry inside its own private directory, and a cross-application
     * activity start that required the module app to stay visible to the host.
     * Copying to the clipboard keeps both the panel text and the underlying report
     * retrievable without either.</p>
     */
    private void showDiagnostic() {
        String report = RuntimeDiagnosticReport.latest();
        if (report == null || report.isBlank()) {
            showMessage("诊断尚未生成", "解析扫描还没有结束，稍后再试一次。");
            return;
        }
        String rendered = RuntimeDiagnosticReport.withLiveState(
                report, activity, preferences);
        String panel = DiagnosticPanel.render(rendered);
        // The screen gets the same answers as the file, in the module's own visual
        // language; the text above is what 导出日志 writes.
        View content = DiagnosticCenterView.build(
                activity,
                DiagnosticSummary.from(rendered, DIAGNOSTIC_LOG_TAIL));
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.addView(content, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(activity)
                .setView(scroll)
                .setNeutralButton("导出日志", (ignored, which) -> exportDiagnostic(panel, rendered))
                .setNegativeButton("关闭", null)
                .setPositiveButton("重新检测", (ignored, which) -> requestRecheck())
                .show();
    }

    /**
     * Re-runs resolution in the background and reopens the panel when it finishes.
     *
     * <p>Only resolution is repeated. The hooks installed during startup stay exactly
     * as they are, so this verifies that every descriptor still loads and still passes
     * its relationship validation in this process rather than re-attaching anything.</p>
     */
    private void requestRecheck() {
        boolean started = CompatibilityCoordinator.recheck(
                activity,
                preferences,
                () -> {
                    if (!activity.isFinishing()) {
                        showDiagnostic();
                    }
                });
        Toast.makeText(
                activity,
                started ? "正在重新检测…" : "检测正在进行中",
                Toast.LENGTH_SHORT).show();
    }

    /**
     * Writes the log where the user can pick it up, and says where that is.
     *
     * <p>The clipboard survives as a fallback rather than as the primary path: the
     * point of the button is to get the text off the device, and a build that refuses
     * the file write (no Downloads collection, storage permission withheld) can still
     * hand it over through the clipboard.</p>
     */
    private void exportDiagnostic(String panel, String report) {
        DiagnosticExport.Result result = DiagnosticExport.export(activity, panel, report);
        if (result.successful()) {
            Toast.makeText(
                    activity,
                    "日志已导出到 " + result.location(),
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (copyToClipboard(DiagnosticPanel.exportText(panel, report))) {
            Toast.makeText(
                    activity,
                    "文件导出失败，日志已复制到剪贴板",
                    Toast.LENGTH_LONG).show();
            return;
        }
        showMessage("无法导出日志", result.detail());
    }

    private boolean copyToClipboard(String text) {
        try {
            ClipboardManager clipboard =
                    (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard == null) {
                return false;
            }
            clipboard.setPrimaryClip(ClipData.newPlainText("diagnostic", text));
            return true;
        } catch (RuntimeException error) {
            return false;
        }
    }

    private void refreshLocationSummary() {
        if (locationSummary == null) {
            return;
        }
        LocationProfile profile = LocationProfile.read(preferences);
        if (profile == null) {
            locationSummary.setText("未设置位置");
            return;
        }
        locationSummary.setText(
                "纬度：" + profile.latitude() + "   经度：" + profile.longitude()
                        + "\n地点：" + profile.name() + "\n地址：" + profile.address());
    }

    private void refreshPhotoSummary() {
        if (photoSummary == null || photoPreview == null) {
            return;
        }
        File file = HookProcessStorage.photoFile(activity);
        if (!HookProcessStorage.hasPhoto(activity)) {
            photoSummary.setText("照片路径：\n未选择图片");
            photoPreview.setImageDrawable(null);
            photoPreview.setVisibility(View.GONE);
            return;
        }
        photoSummary.setText("照片路径：\n" + file.getAbsolutePath());
        Bitmap bitmap = decodePreview(file);
        if (bitmap == null) {
            photoPreview.setImageDrawable(null);
            photoPreview.setVisibility(View.GONE);
            return;
        }
        photoPreview.setImageBitmap(bitmap);
        photoPreview.setVisibility(View.VISIBLE);
    }

    private Bitmap decodePreview(File file) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        int sample = 1;
        int maximum = Math.max(bounds.outWidth, bounds.outHeight);
        while (maximum / sample > 1024) {
            sample *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
    }

    private void refreshWifiSummary() {
        if (wifiSummary == null) {
            return;
        }
        WifiProfile profile = WifiProfile.read(preferences);
        if (profile == null) {
            wifiSummary.setText("无wifi信息");
            return;
        }
        wifiSummary.setText("SSID: " + profile.ssid()
                + "\nBSSID: " + profile.bssid() + "\nMAC: " + profile.mac());
    }

    private void updateChatHeader() {
        int count = checked(watermark) + checked(antiRevoke) + checked(receipt) + checked(voice);
        String arrow = chatDetails != null && chatDetails.getVisibility() == View.VISIBLE
                ? "⌄" : "›";
        chatHeader.setText("聊天功能增强　" + count + "/4　" + arrow);
    }

    private void updateInterfaceHeader() {
        int count = checked(blur) + checked(tablet);
        String arrow = interfaceDetails != null
                && interfaceDetails.getVisibility() == View.VISIBLE ? "⌄" : "›";
        interfaceHeader.setText("界面兼容设置　" + count + "/2　" + arrow);
    }

    private static int checked(Switch control) {
        return control != null && control.isChecked() ? 1 : 0;
    }

    private static void toggle(View view) {
        view.setVisibility(view.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
    }

    private void notifySaved(RemoteSettingsBridge.UpdateResult result, String label) {
        if (result.persisted()) {
            Toast.makeText(activity, result.message(label), Toast.LENGTH_SHORT).show();
            return;
        }
        showMessage(label + "未持久化", result.message(label));
    }

    /**
     * Applies the background blur through the platform's own cross-window blur.
     *
     * <p>It is requested on this dialog's window — {@code FLAG_BLUR_BEHIND} plus a
     * blur-behind radius — and the system compositor blurs the whole screen behind the
     * window. The module's UI is the only thing being described; the target's activity,
     * its decor view and its view tree are never touched, so switching this on leaves
     * nothing behind in the host once the dialog is dismissed and nothing for a
     * view-tree walk to find while it is open.</p>
     *
     * <p>Blur availability is not a property of this app: the platform switches
     * cross-window blur off on low-end GPUs and temporarily in states such as battery
     * saver, which is why the result is queried instead of assumed. When it is off the
     * dim carries the separation on its own, and the outcome is written to the
     * in-memory log so the diagnostic can say which of the two happened.</p>
     */
    private void applyBlur() {
        if (dialog == null) {
            return;
        }
        Window dialogWindow = dialog.getWindow();
        if (dialogWindow == null) {
            return;
        }
        boolean wanted = blur != null && blur.isChecked();
        boolean blurred = false;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                blurred = BlurBehind.apply(dialogWindow, wanted);
            } catch (RuntimeException | LinkageError ignored) {
                blurred = false;
            }
        }
        dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        dialogWindow.setDimAmount(wanted && !blurred ? 0.42f : 0.30f);
        recordBlurState(wanted, blurred);
    }

    /** One log line per state change, so opening the panel repeatedly cannot flood it. */
    private static void recordBlurState(boolean wanted, boolean blurred) {
        String note;
        if (!wanted) {
            note = "背景模糊：未开启";
        } else if (blurred) {
            note = "背景模糊：已生效（系统跨窗口模糊可用，半径 "
                    + BlurBehind.RADIUS_PX + " 像素）";
        } else if (Build.VERSION.SDK_INT < 31) {
            note = "背景模糊：不可用（系统低于 Android 12）";
        } else {
            note = "背景模糊：不可用（系统当前停用了跨窗口模糊）";
        }
        if (note.equals(lastBlurState)) {
            return;
        }
        lastBlurState = note;
        DiagnosticLog.record("UI", note);
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.S)
    private static final class BlurBehind {
        /**
         * In pixels, not dp: the platform documents a 20 px radius as a good depth of
         * field for blur behind and warns above 150 px. 48 px keeps the strength the
         * previous view-level effect used.
         */
        private static final int RADIUS_PX = 48;

        private BlurBehind() {
        }

        /** @return whether the blur was actually requested, i.e. the system allows it */
        static boolean apply(Window window, boolean wanted) {
            WindowManager manager = (WindowManager) window.getContext()
                    .getSystemService(Context.WINDOW_SERVICE);
            boolean blurred = wanted && manager != null && manager.isCrossWindowBlurEnabled();
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.setBlurBehindRadius(blurred ? RADIUS_PX : 0);
            if (blurred) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            }
            window.setAttributes(attributes);
            return blurred;
        }
    }

    private void showMessage(String title, String message) {
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("知道了", null)
                .show();
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
    }

    private boolean enabled(String key, boolean fallback) {
        try {
            return preferences.getBoolean(key, fallback);
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private String value(String key) {
        try {
            String stored = preferences.getString(key, "");
            return stored == null ? "" : stored;
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams wrapContent() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private static Activity activityFrom(Context context) {
        Context cursor = context;
        while (cursor instanceof ContextWrapper) {
            if (cursor instanceof Activity) {
                return (Activity) cursor;
            }
            Context base = ((ContextWrapper) cursor).getBaseContext();
            if (base == cursor) {
                break;
            }
            cursor = base;
        }
        return cursor instanceof Activity ? (Activity) cursor : null;
    }
}
