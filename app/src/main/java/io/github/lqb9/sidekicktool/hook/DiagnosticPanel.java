package io.github.lqb9.sidekicktool.hook;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;

/**
 * Renders the held runtime report as the text that 导出日志 writes.
 *
 * <p>The panel on screen and this text are two layouts of the same answers: every
 * judgement — installed or not, coordinates matching or not — is made in
 * {@link DiagnosticSummary}, and this class only decides how to spell it out as lines.
 * Keeping them apart matters because the on-screen version is free to become a row with
 * a status chip while the exported file has to stay greppable and diffable.</p>
 *
 * <p>Deliberately free of Android types: this is the part of the diagnostic path that
 * can be unit tested, and it is also what someone reads after a failure, so a broken or
 * missing field has to degrade into a readable line rather than into a crash or an
 * empty box.</p>
 */
final class DiagnosticPanel {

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
            text.append("  ").append(DiagnosticSummary.featureLabel(featureId)).append("：")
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

    // The rules below live in DiagnosticSummary, which the on-screen panel reads too.
    // This class only decides how the answers are laid out as text, so the exported
    // file and the screen can never disagree about what is true.

    private static String installationState(JSONObject installation, JSONObject resolution) {
        return DiagnosticSummary.installState(installation, resolution);
    }

    private static String resolvedCount(JSONObject root) {
        return DiagnosticSummary.resolvedCount(root);
    }

    private static String consistency(JSONObject samples, JSONObject configuration) {
        return DiagnosticSummary.consistency(samples, configuration).label();
    }

    private static Double configurationDouble(JSONObject configuration, String key) {
        return DiagnosticSummary.configurationDouble(configuration, key);
    }

    private static double[] parse(String sample) {
        return DiagnosticSummary.parse(sample);
    }

    private static String shorten(String text) {
        return DiagnosticSummary.shorten(text);
    }

    private static Map<String, JSONObject> index(JSONArray array) {
        return DiagnosticSummary.index(array);
    }

    private static String value(JSONObject object, String key, String fallback) {
        return DiagnosticSummary.value(object, key, fallback);
    }

    /** Exposed for the panel tests: the coordinate formatter the hooks use. */
    static String coordinates(double latitude, double longitude) {
        return DiagnosticSummary.coordinates(latitude, longitude);
    }
}
