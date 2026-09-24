package io.github.lqb9.sidekicktool.hook;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;

/**
 * Renders the held runtime report as the panel the quick menu shows.
 *
 * <p>Deliberately free of Android types: this is the only part of the diagnostic path
 * that can be unit tested, and it is also the first thing a user reads, so a broken or
 * missing field has to degrade into a readable line rather than into a crash or an
 * empty box. The raw JSON report stays available through the 复制 button for the
 * cases this summary cannot express.</p>
 */
final class DiagnosticPanel {

    /** Feature id to the short label used on the panel. */
    private static final Map<String, String> LABELS = new LinkedHashMap<>();

    static {
        LABELS.put(FeatureCatalog.SYSTEM_LOCATION, "系统定位");
        LABELS.put(FeatureCatalog.TENCENT_LOCATION, "腾讯定位");
        LABELS.put(FeatureCatalog.WIFI_IDENTITY, "Wi-Fi 身份");
        LABELS.put(FeatureCatalog.QUICK_MENU, "快捷菜单");
        LABELS.put(FeatureCatalog.CHAT_WATERMARK, "聊天水印");
        LABELS.put(FeatureCatalog.PHOTO_REPLACEMENT, "打卡照片");
        LABELS.put(FeatureCatalog.READ_RECEIPT_GUARD, "已读回执");
        LABELS.put(FeatureCatalog.ANTI_REVOKE, "撤回保留");
        LABELS.put(FeatureCatalog.TABLET_MODE, "平板模式");
        LABELS.put(FeatureCatalog.VOICE_FORWARD, "语音转发");
    }

    /** Two coordinates closer than this are the same point as far as the panel cares. */
    private static final double COORDINATE_EPSILON = 1e-6;

    private static final int LOG_TAIL = 40;

    private DiagnosticPanel() {
    }

    /**
     * The body of the file written by 导出日志: the readable panel first, then the raw
     * report it was rendered from.
     *
     * <p>Both halves travel together on purpose. The panel is what a person reads on
     * the phone, the JSON is what can be diffed against a later run; a file with only
     * one of them would send someone back to the device to fetch the other.</p>
     */
    static String exportText(String panelText, String rawReport) {
        StringBuilder text = new StringBuilder();
        text.append(panelText == null ? "" : panelText);
        text.append("\n\n===== 原始诊断 JSON =====\n");
        text.append(rawReport == null ? "" : rawReport);
        text.append('\n');
        return text.toString();
    }

    static String render(String report) {
        if (report == null || report.isBlank()) {
            return "诊断尚未生成\n\n解析扫描还没有结束，请稍后再打开一次。";
        }
        JSONObject root;
        try {
            root = new JSONObject(report);
        } catch (Exception error) {
            return "诊断内容无法解析：" + error.getClass().getSimpleName();
        }

        JSONObject configuration = root.optJSONObject("configurationAtRender");
        JSONObject hits = root.optJSONObject("runtimeHits");
        JSONObject samples = root.optJSONObject("runtimeSamples");
        JSONObject notes = root.optJSONObject("runtimeNotes");
        Map<String, JSONObject> installations = index(root.optJSONArray("hookInstallations"));
        Map<String, JSONObject> resolutions = index(root.optJSONArray("resolutions"));

        StringBuilder text = new StringBuilder();
        header(text, root, configuration, samples);
        features(text, hits, samples, installations, resolutions);
        location(text, configuration, samples);
        wifi(text, configuration, notes);
        switches(text, configuration);
        log(text, root.optJSONArray("recentLog"));
        return text.toString();
    }

    private static void header(
            StringBuilder text,
            JSONObject root,
            JSONObject configuration,
            JSONObject samples) {
        String version = value(root, "moduleVersion", "?");
        text.append("诊断中心 V").append(version).append('\n');
        text.append("模块：sidekick-tool V").append(version)
                .append(" (").append(root.optInt("moduleVersionCode", 0)).append(")\n");
        text.append("企业微信：").append(value(root, "targetVersionName", "?"))
                .append(" (").append(root.optInt("targetVersionCode", 0)).append(")\n");

        String fatal = value(root, "fatalError", null);
        boolean healthy = root.optBoolean("allRequestedHooksInstalled", false);
        text.append("运行状态：")
                .append(fatal != null ? "启动失败" : healthy ? "运行正常" : "已降级")
                .append(" | ").append(consistency(samples, configuration)).append('\n');

        text.append("Hook 安装：").append(root.optInt("actualHookCount", 0))
                .append('/').append(root.optInt("expectedHookCount", 0))
                .append("　解析：").append(resolvedCount(root))
                .append('/').append(FeatureCatalog.featureIds().size())
                .append("　耗时：").append(root.optInt("durationMs", 0)).append(" ms\n");

        String fingerprint = value(root, "apkContentFingerprintSha256", "");
        if (!fingerprint.isEmpty()) {
            text.append("APK 指纹：")
                    .append(fingerprint.length() > 12 ? fingerprint.substring(0, 12) : fingerprint)
                    .append("　构建时间：").append(root.optLong("generatedAtEpochMs", 0L))
                    .append('\n');
        }
        if (fatal != null) {
            text.append("失败原因：").append(fatal).append('\n');
        }
        text.append('\n');
    }

    private static void features(
            StringBuilder text,
            JSONObject hits,
            JSONObject samples,
            Map<String, JSONObject> installations,
            Map<String, JSONObject> resolutions) {
        text.append("功能状态：\n");
        for (String featureId : FeatureCatalog.featureIds()) {
            JSONObject installation = installations.get(featureId);
            JSONObject resolution = resolutions.get(featureId);
            text.append("  ").append(LABELS.getOrDefault(featureId, featureId)).append("：")
                    .append(installationState(installation, resolution));
            long count = hits == null ? 0L : hits.optLong(featureId, 0L);
            text.append(" | 命中 ").append(count).append(" 次");
            String sample = samples == null ? null : value(samples, featureId, null);
            if (sample != null) {
                text.append(" | 已采样 (").append(sample).append(')');
            }
            text.append('\n');
        }
        text.append('\n');
    }

    private static void location(
            StringBuilder text,
            JSONObject configuration,
            JSONObject samples) {
        text.append("定位：\n");
        text.append("  坐标一致性：").append(consistency(samples, configuration)).append('\n');
        String latitude = configuration == null
                ? null : value(configuration, "configuredLatitude", null);
        String longitude = configuration == null
                ? null : value(configuration, "configuredLongitude", null);
        if (latitude != null && longitude != null) {
            text.append("  配置坐标：").append(latitude).append(", ").append(longitude).append('\n');
            String place = value(configuration, "configuredPlaceName", null);
            if (place != null) {
                text.append("  地点：").append(place).append('\n');
            }
        } else {
            text.append("  配置坐标：未设置\n");
        }
        text.append('\n');
    }

    private static void wifi(
            StringBuilder text,
            JSONObject configuration,
            JSONObject notes) {
        text.append("Wi-Fi：\n");
        if (configuration == null || !configuration.optBoolean("wifiProfileComplete", false)) {
            text.append("  配置：未设置\n\n");
            return;
        }
        text.append("  SSID：").append(value(configuration, "configuredSsid", "未设置")).append('\n');
        text.append("  BSSID：").append(value(configuration, "configuredBssid", "未设置")).append('\n');
        text.append("  MAC：").append(value(configuration, "configuredMac", "未设置")).append('\n');
        if (notes != null) {
            appendNote(text, notes, "wifi.fields", "  字段保真：");
            appendNote(text, notes, "wifi.scan", "  扫描列表：");
            appendNote(text, notes, "wifi.detail", "  说明：");
        }
        text.append('\n');
    }

    private static void switches(StringBuilder text, JSONObject configuration) {
        if (configuration == null) {
            return;
        }
        List<String> on = new ArrayList<>();
        collect(on, configuration, "locationEnabled", "定位");
        collect(on, configuration, "wifiEnabled", "Wi-Fi");
        collect(on, configuration, "photoEnabled", "打卡照片");
        collect(on, configuration, "watermarkEnabled", "聊天水印");
        collect(on, configuration, "readReceiptEnabled", "已读回执");
        collect(on, configuration, "antiRevokeEnabled", "撤回保留");
        collect(on, configuration, "tabletModeEnabled", "平板模式");
        collect(on, configuration, "voiceForwardEnabled", "语音转发");
        collect(on, configuration, "quickMenuEnabled", "快捷菜单");
        text.append("已开启：").append(on.isEmpty() ? "无" : String.join("、", on)).append('\n');
        boolean photoSelected = configuration.optBoolean("photoSelected", false);
        text.append("替换图片：").append(photoSelected
                        ? configuration.optLong("photoBytes", 0L) + " 字节"
                        : "未选择")
                .append("　偏好来源：")
                .append(configuration.optBoolean("remotePreferencesAvailable", false)
                        ? "LSPosed 设置服务" : "不可用")
                .append('\n')
                .append("持久化：")
                .append(configuration.optBoolean("targetLocalPreferencesAttached", false)
                        ? "已接管目标私有存储" : "未接管")
                .append("　实时更新：")
                .append(configuration.optBoolean("liveUpdateListenerRegistered", false)
                        ? "已注册" : "未注册")
                .append('\n');
    }

    private static void log(StringBuilder text, JSONArray entries) {
        text.append('\n').append("最近诊断日志：").append('\n');
        if (entries == null || entries.length() == 0) {
            text.append("  （暂无）").append('\n');
            return;
        }
        int from = Math.max(0, entries.length() - LOG_TAIL);
        if (from > 0) {
            text.append("  （已省略较早的 ").append(from).append(" 条）").append('\n');
        }
        for (int index = from; index < entries.length(); index++) {
            text.append("  ").append(entries.optString(index, "")).append('\n');
        }
    }

    private static void appendNote(
            StringBuilder text, JSONObject notes, String key, String label) {
        String note = value(notes, key, null);
        if (note != null) {
            text.append(label).append(note).append('\n');
        }
    }

    private static void collect(
            List<String> on, JSONObject configuration, String key, String label) {
        if (configuration.optBoolean(key, false)) {
            on.add(label);
        }
    }

    private static String installationState(JSONObject installation, JSONObject resolution) {
        if (installation == null) {
            return "无记录";
        }
        int actual = installation.optInt("actualHookCount", 0);
        int expected = installation.optInt("expectedHookCount", 0);
        if (installation.optBoolean("success", false)) {
            return "已安装 " + actual + "/" + expected;
        }
        String error = value(installation, "error", null);
        if (error != null) {
            return "未安装（" + shorten(error) + "）";
        }
        String status = resolution == null ? null : value(resolution, "status", null);
        return "未安装 " + actual + "/" + expected
                + (status == null ? "" : "（" + status + "）");
    }

    private static String resolvedCount(JSONObject root) {
        JSONArray resolutions = root.optJSONArray("resolutions");
        if (resolutions == null) {
            return "0";
        }
        int resolved = 0;
        for (int index = 0; index < resolutions.length(); index++) {
            JSONObject item = resolutions.optJSONObject(index);
            if (item == null) {
                continue;
            }
            String status = value(item, "status", "");
            if (status.startsWith("RESOLVED")) {
                resolved++;
            }
        }
        return Integer.toString(resolved);
    }

    /**
     * Compares the substituted coordinates against the configured ones. Only the
     * substituted values can be checked here: the module never learns what the real
     * fix would have been, so "通过" means "the hooks that fired agree with the
     * configuration", not "the configuration is truthful".
     */
    private static String consistency(JSONObject samples, JSONObject configuration) {
        if (configuration == null || !configuration.optBoolean("locationProfileComplete", false)) {
            return "坐标未配置";
        }
        Double latitude = configurationDouble(configuration, "configuredLatitude");
        Double longitude = configurationDouble(configuration, "configuredLongitude");
        if (latitude == null || longitude == null) {
            return "坐标未配置";
        }
        int compared = 0;
        for (String featureId : List.of(
                FeatureCatalog.SYSTEM_LOCATION, FeatureCatalog.TENCENT_LOCATION)) {
            String sample = samples == null ? null : value(samples, featureId, null);
            if (sample == null) {
                continue;
            }
            compared++;
            double[] point = parse(sample);
            if (point == null
                    || Math.abs(point[0] - latitude) > COORDINATE_EPSILON
                    || Math.abs(point[1] - longitude) > COORDINATE_EPSILON) {
                return "坐标不一致";
            }
        }
        return compared == 0 ? "坐标未采样" : "坐标一致";
    }

    private static Double configurationDouble(JSONObject configuration, String key) {
        Object raw = configuration.opt(key);
        if (raw instanceof Number) {
            return ((Number) raw).doubleValue();
        }
        if (raw instanceof String) {
            try {
                return Double.parseDouble(((String) raw).trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static double[] parse(String sample) {
        int comma = sample.indexOf(',');
        if (comma <= 0) {
            return null;
        }
        try {
            return new double[] {
                    Double.parseDouble(sample.substring(0, comma).trim()),
                    Double.parseDouble(sample.substring(comma + 1).trim())
            };
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String shorten(String text) {
        String collapsed = text.replace('\n', ' ').trim();
        return collapsed.length() > 60 ? collapsed.substring(0, 60) + "…" : collapsed;
    }

    private static Map<String, JSONObject> index(JSONArray array) {
        Map<String, JSONObject> index = new LinkedHashMap<>();
        if (array == null) {
            return index;
        }
        for (int position = 0; position < array.length(); position++) {
            JSONObject item = array.optJSONObject(position);
            if (item == null) {
                continue;
            }
            String feature = value(item, "feature", null);
            if (feature != null) {
                index.put(feature, item);
            }
        }
        return index;
    }

    private static String value(JSONObject object, String key, String fallback) {
        if (object == null) {
            return fallback;
        }
        Object raw = object.opt(key);
        if (raw == null || raw == JSONObject.NULL) {
            return fallback;
        }
        String text = raw instanceof String ? (String) raw : String.valueOf(raw);
        return text.isEmpty() ? fallback : text;
    }

    /** Exposed for the panel tests: the coordinate formatter the hooks use. */
    static String coordinates(double latitude, double longitude) {
        return String.format(Locale.ROOT, "%s, %s", latitude, longitude);
    }
}
