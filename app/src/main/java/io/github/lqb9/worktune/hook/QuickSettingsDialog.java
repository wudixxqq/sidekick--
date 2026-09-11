package io.github.lqb9.worktune.hook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import io.github.lqb9.worktune.BuildConfig;
import io.github.lqb9.worktune.FeaturePreferences;
import io.github.lqb9.worktune.LocationProfile;
import io.github.lqb9.worktune.MainActivity;
import io.github.lqb9.worktune.ProfileHistory;
import io.github.lqb9.worktune.WifiProfile;

final class QuickSettingsDialog {
    static final int REQUEST_NATIVE_LOCATION = 0x5754;
    static final int REQUEST_PHOTO_IMPORT = 0x5755;
    private static final String MAP_ACTIVITY =
            "com.tencent.wework.enterprise.attendance.controller.ShareLocationActivity";

    private final Activity activity;
    private final SharedPreferences preferences;
    private final LinearLayout page;

    private Switch quickMenu;
    private Switch location;
    private Switch wifi;
    private Switch watermark;
    private Switch photo;
    private Switch receipt;
    private Switch antiRevoke;
    private Switch tablet;
    private Switch voice;
    private Switch blur;
    private EditText latitude;
    private EditText longitude;
    private EditText placeName;
    private EditText placeAddress;
    private EditText ssid;
    private EditText bssid;
    private EditText mac;

    private QuickSettingsDialog(Activity activity, SharedPreferences preferences) {
        this.activity = activity;
        this.preferences = preferences;
        page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(8), dp(20), dp(18));
    }

    static void show(Context context, SharedPreferences preferences) {
        Activity activity = activityFrom(context);
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            Toast.makeText(context, "当前界面无法打开 WorkTune", Toast.LENGTH_SHORT).show();
            return;
        }
        showOnActivity(activity, preferences);
    }

    private static void showOnActivity(Activity activity, SharedPreferences preferences) {
        activity.runOnUiThread(() -> new QuickSettingsDialog(activity, preferences).show());
    }

    private void show() {
        if (preferences == null) {
            Toast.makeText(activity, "LSPosed 设置服务不可用", Toast.LENGTH_SHORT).show();
            return;
        }
        buildContent();
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(page, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("WorkTune 快捷设置")
                .setView(scroll)
                .setNegativeButton("关闭", null)
                .create();
        dialog.setOnShowListener(ignored -> applyBlur(dialog));
        dialog.show();
    }

    private void buildContent() {
        quickMenu = addSwitch("长按右上角按钮打开本菜单", enabled(
                FeaturePreferences.KEY_QUICK_MENU, true));

        addSection("位置模拟");
        location = addSwitch("同时替换系统定位与腾讯定位结果", enabled(
                FeaturePreferences.KEY_LOCATION_SPOOF, false));
        latitude = addField("纬度（-90 到 90）", value(
                FeaturePreferences.KEY_LATITUDE), true);
        longitude = addField("经度（-180 到 180）", value(
                FeaturePreferences.KEY_LONGITUDE), true);
        placeName = addField("地点名称", value(
                FeaturePreferences.KEY_PLACE_NAME), false);
        placeAddress = addField("详细地址", value(
                FeaturePreferences.KEY_PLACE_ADDRESS), false);
        addButton("保存当前位置", ignored -> saveLocation(true));
        addButton("企业微信原生地图选点", ignored -> openNativeMap());
        addButton("位置历史（最多 7 条）", ignored -> chooseLocationHistory());

        addSection("Wi‑Fi 身份");
        wifi = addSwitch("替换 SSID、BSSID 与设备 MAC", enabled(
                FeaturePreferences.KEY_WIFI_SPOOF, false));
        ssid = addField("SSID", value(FeaturePreferences.KEY_WIFI_SSID), false);
        bssid = addField("BSSID（AA:BB:CC:DD:EE:FF）", value(
                FeaturePreferences.KEY_WIFI_BSSID), false);
        mac = addField("MAC（AA:BB:CC:DD:EE:FF）", value(
                FeaturePreferences.KEY_WIFI_MAC), false);
        addButton("读取当前真实 Wi‑Fi", ignored -> captureWifi());
        addButton("保存 Wi‑Fi", ignored -> saveWifi(true));
        addButton("Wi‑Fi 历史（最多 7 条）", ignored -> chooseWifiHistory());

        addSection("聊天与界面增强");
        watermark = addSwitch("关闭聊天水印", enabled(
                FeaturePreferences.KEY_CHAT_WATERMARK, false));
        photo = addSwitch("考勤照片替换", enabled(
                FeaturePreferences.KEY_REPLACE_PHOTO, false));
        receipt = addSwitch("隐藏已读回执/ACK", enabled(
                FeaturePreferences.KEY_HIDE_READ_RECEIPT, false));
        antiRevoke = addSwitch("防撤回并显示“已撤回”标记", enabled(
                FeaturePreferences.KEY_ANTI_REVOKE, false));
        tablet = addSwitch("平板模式", enabled(
                FeaturePreferences.KEY_TABLET_MODE, false));
        voice = addSwitch("允许转发语音消息", enabled(
                FeaturePreferences.KEY_VOICE_FORWARD, false));
        blur = addSwitch("快捷设置背景模糊（Android 12+）", enabled(
                FeaturePreferences.KEY_BACKGROUND_BLUR, false));
        addButton("直接选择替换照片", ignored -> choosePhoto());
        addButton("打开 WorkTune 查看/导出诊断", ignored -> openModule());
        addButton("重新保存全部开关", ignored -> saveSwitches());

        bindSwitch(quickMenu, FeaturePreferences.KEY_QUICK_MENU, "快捷菜单");
        bindSwitch(location, FeaturePreferences.KEY_LOCATION_SPOOF, "位置模拟");
        bindSwitch(wifi, FeaturePreferences.KEY_WIFI_SPOOF, "Wi‑Fi 模拟");
        bindSwitch(watermark, FeaturePreferences.KEY_CHAT_WATERMARK, "聊天水印");
        bindSwitch(photo, FeaturePreferences.KEY_REPLACE_PHOTO, "照片替换");
        bindSwitch(receipt, FeaturePreferences.KEY_HIDE_READ_RECEIPT, "已读回执");
        bindSwitch(antiRevoke, FeaturePreferences.KEY_ANTI_REVOKE, "防撤回");
        bindSwitch(tablet, FeaturePreferences.KEY_TABLET_MODE, "平板模式");
        bindSwitch(voice, FeaturePreferences.KEY_VOICE_FORWARD, "语音转发");
        bindSwitch(blur, FeaturePreferences.KEY_BACKGROUND_BLUR, "背景模糊");

        TextView note = new TextView(activity);
        note.setText("提示：匹配不唯一时只停用对应功能；位置与 Wi‑Fi 数据只保存在本机。"
                + "地图选点使用企业微信自带页面，不内置地图 Key。");
        note.setTextColor(Color.DKGRAY);
        note.setTextSize(12);
        note.setPadding(0, dp(16), 0, 0);
        page.addView(note, matchWidth());
    }

    private void saveSwitches() {
        Bundle values = new Bundle();
        values.putBoolean(FeaturePreferences.KEY_QUICK_MENU, quickMenu.isChecked());
        values.putBoolean(FeaturePreferences.KEY_LOCATION_SPOOF, location.isChecked());
        values.putBoolean(FeaturePreferences.KEY_WIFI_SPOOF, wifi.isChecked());
        values.putBoolean(FeaturePreferences.KEY_CHAT_WATERMARK, watermark.isChecked());
        values.putBoolean(FeaturePreferences.KEY_REPLACE_PHOTO, photo.isChecked());
        values.putBoolean(FeaturePreferences.KEY_HIDE_READ_RECEIPT, receipt.isChecked());
        values.putBoolean(FeaturePreferences.KEY_ANTI_REVOKE, antiRevoke.isChecked());
        values.putBoolean(FeaturePreferences.KEY_TABLET_MODE, tablet.isChecked());
        values.putBoolean(FeaturePreferences.KEY_VOICE_FORWARD, voice.isChecked());
        values.putBoolean(FeaturePreferences.KEY_BACKGROUND_BLUR, blur.isChecked());
        notifySaved(
                RemoteSettingsBridge.update(
                        activity, preferences, values, false, false),
                "开关");
    }

    private void bindSwitch(Switch control, String key, String label) {
        control.setOnCheckedChangeListener((button, checked) -> {
            Bundle values = new Bundle();
            values.putBoolean(key, checked);
            RemoteSettingsBridge.UpdateResult result = RemoteSettingsBridge.update(
                    activity, preferences, values, false, false);
            if (!result.persisted()) {
                notifySaved(result, label);
            }
        });
    }

    private LocationProfile saveLocation(boolean notify) {
        try {
            LocationProfile profile = LocationProfile.parse(
                    latitude.getText().toString(),
                    longitude.getText().toString(),
                    placeName.getText().toString(),
                    placeAddress.getText().toString());
            Bundle values = new Bundle();
            values.putString(FeaturePreferences.KEY_LATITUDE,
                    Double.toString(profile.latitude()));
            values.putString(FeaturePreferences.KEY_LONGITUDE,
                    Double.toString(profile.longitude()));
            values.putString(FeaturePreferences.KEY_PLACE_NAME, profile.name());
            values.putString(FeaturePreferences.KEY_PLACE_ADDRESS, profile.address());
            values.putBoolean(
                    FeaturePreferences.KEY_LOCATION_SPOOF,
                    location.isChecked());
            RemoteSettingsBridge.UpdateResult result = RemoteSettingsBridge.update(
                    activity, preferences, values, true, false);
            if (notify) {
                notifySaved(result, "位置");
            }
            return result.accepted() ? profile : null;
        } catch (RuntimeException error) {
            if (notify) {
                Toast.makeText(activity, error.getMessage(), Toast.LENGTH_LONG).show();
            }
            return null;
        }
    }

    private WifiProfile saveWifi(boolean notify) {
        try {
            WifiProfile profile = new WifiProfile(
                    ssid.getText().toString(),
                    bssid.getText().toString(),
                    mac.getText().toString());
            Bundle values = new Bundle();
            values.putString(FeaturePreferences.KEY_WIFI_SSID, profile.ssid());
            values.putString(FeaturePreferences.KEY_WIFI_BSSID, profile.bssid());
            values.putString(FeaturePreferences.KEY_WIFI_MAC, profile.mac());
            values.putBoolean(FeaturePreferences.KEY_WIFI_SPOOF, wifi.isChecked());
            RemoteSettingsBridge.UpdateResult result = RemoteSettingsBridge.update(
                    activity, preferences, values, false, true);
            if (notify) {
                notifySaved(result, "Wi‑Fi 身份");
            }
            return result.accepted() ? profile : null;
        } catch (RuntimeException error) {
            if (notify) {
                Toast.makeText(activity, error.getMessage(), Toast.LENGTH_LONG).show();
            }
            return null;
        }
    }

    private void openNativeMap() {
        if (saveLocation(false) == null
                && (!latitude.getText().toString().isBlank()
                || !longitude.getText().toString().isBlank())) {
            Toast.makeText(activity, "请先修正经纬度，或清空后直接选点", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Intent intent = new Intent();
            intent.setClassName(activity.getPackageName(), MAP_ACTIVITY);
            intent.putExtra("key_from", 4);
            intent.putExtra("key_title", "选择位置");
            activity.startActivityForResult(intent, REQUEST_NATIVE_LOCATION);
        } catch (RuntimeException error) {
            Toast.makeText(
                    activity,
                    "当前版本无法打开原生地图，请手动填写经纬度",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void captureWifi() {
        try {
            WifiProfile profile = WifiIdentityHook.captureActual(activity);
            apply(profile);
            saveWifi(true);
        } catch (RuntimeException error) {
            Toast.makeText(activity, error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void chooseLocationHistory() {
        List<LocationProfile> values = ProfileHistory.locations(preferences);
        if (values.isEmpty()) {
            Toast.makeText(activity, "暂无位置历史", Toast.LENGTH_SHORT).show();
            return;
        }
        CharSequence[] labels = new CharSequence[values.size()];
        for (int index = 0; index < values.size(); index++) {
            labels[index] = values.get(index).summary();
        }
        new AlertDialog.Builder(activity)
                .setTitle("选择历史位置")
                .setItems(labels, (dialog, which) -> apply(values.get(which)))
                .setNegativeButton("取消", null)
                .show();
    }

    private void chooseWifiHistory() {
        List<WifiProfile> values = ProfileHistory.wifi(preferences);
        if (values.isEmpty()) {
            Toast.makeText(activity, "暂无 Wi‑Fi 历史", Toast.LENGTH_SHORT).show();
            return;
        }
        CharSequence[] labels = new CharSequence[values.size()];
        for (int index = 0; index < values.size(); index++) {
            labels[index] = values.get(index).summary();
        }
        new AlertDialog.Builder(activity)
                .setTitle("选择历史 Wi‑Fi")
                .setItems(labels, (dialog, which) -> apply(values.get(which)))
                .setNegativeButton("取消", null)
                .show();
    }

    private void apply(LocationProfile profile) {
        latitude.setText(Double.toString(profile.latitude()));
        longitude.setText(Double.toString(profile.longitude()));
        placeName.setText(profile.name());
        placeAddress.setText(profile.address());
    }

    private void apply(WifiProfile profile) {
        ssid.setText(profile.ssid());
        bssid.setText(profile.bssid());
        mac.setText(profile.mac());
    }

    private void openModule() {
        try {
            Intent intent = new Intent();
            intent.setClassName(BuildConfig.APPLICATION_ID, MainActivity.class.getName());
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (RuntimeException error) {
            Toast.makeText(activity, "无法打开 WorkTune 应用界面", Toast.LENGTH_LONG).show();
        }
    }

    private void choosePhoto() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            activity.startActivityForResult(intent, REQUEST_PHOTO_IMPORT);
        } catch (RuntimeException error) {
            Toast.makeText(activity, "无法打开系统图片选择器", Toast.LENGTH_LONG).show();
        }
    }

    private void notifySaved(RemoteSettingsBridge.UpdateResult result, String label) {
        Toast.makeText(
                activity,
                result.message(label),
                result.persisted() ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
    }

    private void applyBlur(AlertDialog dialog) {
        if (Build.VERSION.SDK_INT < 31 || !blur.isChecked()) {
            return;
        }
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundBlurRadius(dp(60));
        }
    }

    private void addSection(String title) {
        TextView view = new TextView(activity);
        view.setText(title);
        view.setTextSize(17);
        view.setTextColor(Color.rgb(32, 38, 57));
        view.setPadding(0, dp(20), 0, dp(6));
        page.addView(view, matchWidth());
    }

    @SuppressWarnings("deprecation")
    private Switch addSwitch(String label, boolean checked) {
        Switch control = new Switch(activity);
        control.setText(label);
        control.setTextSize(14);
        control.setChecked(checked);
        control.setPadding(dp(10), dp(10), dp(10), dp(10));
        page.addView(control, matchWidth());
        return control;
    }

    private EditText addField(String hint, String initial, boolean decimal) {
        EditText field = new EditText(activity);
        field.setHint(hint);
        field.setText(initial);
        field.setSingleLine(true);
        field.setTextSize(14);
        if (decimal) {
            field.setInputType(InputType.TYPE_CLASS_NUMBER
                    | InputType.TYPE_NUMBER_FLAG_DECIMAL
                    | InputType.TYPE_NUMBER_FLAG_SIGNED);
        }
        LinearLayout.LayoutParams params = matchWidth();
        params.topMargin = dp(4);
        page.addView(field, params);
        return field;
    }

    private void addButton(String label, View.OnClickListener listener) {
        Button button = new Button(activity);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = matchWidth();
        params.topMargin = dp(5);
        page.addView(button, params);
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
            String value = preferences.getString(key, "");
            return value == null ? "" : value;
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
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
