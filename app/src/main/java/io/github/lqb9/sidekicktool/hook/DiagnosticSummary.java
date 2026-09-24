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
 * The diagnostic report as data rather than as text.
 *
 * <p>Two things read the report: the panel on screen, which wants rows it can colour,
 * and the exported file, which wants lines a person can read and diff. They must never
 * disagree about <em>what is true</em> — whether coordinates match, whether a feature
 * installed — so every rule lives here and both renderers only decide how to lay the
 * answer out.</p>
 *
 * <p>Kept free of Android types on purpose: everything up to the drawing is unit
 * testable, which is the only way the panel gets covered at all.</p>
 */
final class DiagnosticSummary {

    /** How a row should read at a glance. */
    enum Level {
        /** Working as intended. */
        OK,
        /** Working, but something is off and worth noticing. */
        WARN,
        /** Not working, or actively disagreeing with the configuration. */
        BAD,
        /** Factual, no judgement either way. */
        INFO,
        /** Nothing to report yet. */
        MUTED
    }

    /**
     * One line of the panel: what it is, what it says, and how to colour it.
     *
     * <p>{@code note} sits next to the label on the same line — it is the "how much"
     * that belongs with the name, such as a hit count. {@code detail} is a second line
     * and is only used when there is genuinely something extra to say, because a panel
     * where every row is two lines tall is a panel nobody scrolls.</p>
     */
    record Row(
            String label,
            String value,
            String note,
            String detail,
            Level level,
            boolean chip) {

        static Row chip(String label, String value, Level level) {
            return new Row(label, value, null, null, level, true);
        }

        static Row chip(String label, String value, String note, String detail, Level level) {
            return new Row(label, value, note, detail, level, true);
        }

        static Row plain(String label, String value, Level level) {
            return new Row(label, value, null, null, level, false);
        }
    }

    record Section(String title, List<Row> rows) {
    }

    /** Whether the substituted coordinates agree with the configured ones. */
    enum Consistency {
        NOT_CONFIGURED("坐标未配置", Level.MUTED),
        NOT_SAMPLED("坐标未采样", Level.INFO),
        MATCH("坐标一致", Level.OK),
        MISMATCH("坐标不一致", Level.BAD);

        private final String label;
        private final Level level;

        Consistency(String label, Level level) {
            this.label = label;
            this.level = level;
        }

        String label() {
            return label;
        }

        Level level() {
            return level;
        }
    }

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

    private final boolean available;
    private final String message;
    private final String moduleVersion;
    private final int moduleVersionCode;
    private final String targetVersionName;
    private final int targetVersionCode;
    private final String status;
    private final Level statusLevel;
    private final Consistency consistency;
    private final int actualHooks;
    private final int expectedHooks;
    private final String resolvedFeatures;
    private final int durationMs;
    private final String fingerprint;
    private final String fatalError;
    private final List<Section> sections;
    private final List<String> logLines;
    private final String logTrimNote;

    private DiagnosticSummary(
            boolean available,
            String message,
            String moduleVersion,
            int moduleVersionCode,
            String targetVersionName,
            int targetVersionCode,
            String status,
            Level statusLevel,
            Consistency consistency,
            int actualHooks,
            int expectedHooks,
            String resolvedFeatures,
            int durationMs,
            String fingerprint,
            String fatalError,
            List<Section> sections,
            List<String> logLines,
            String logTrimNote) {
        this.available = available;
        this.message = message;
        this.moduleVersion = moduleVersion;
        this.moduleVersionCode = moduleVersionCode;
        this.targetVersionName = targetVersionName;
        this.targetVersionCode = targetVersionCode;
        this.status = status;
        this.statusLevel = statusLevel;
        this.consistency = consistency;
        this.actualHooks = actualHooks;
        this.expectedHooks = expectedHooks;
        this.resolvedFeatures = resolvedFeatures;
        this.durationMs = durationMs;
        this.fingerprint = fingerprint;
        this.fatalError = fatalError;
        this.sections = List.copyOf(sections);
        this.logLines = List.copyOf(logLines);
        this.logTrimNote = logTrimNote;
    }

    static DiagnosticSummary from(String report, int logTail) {
        if (report == null || report.isBlank()) {
            return unavailable("诊断尚未生成\n\n解析扫描还没有结束，请稍后再打开一次。");
        }
        JSONObject root;
        try {
            root = new JSONObject(report);
        } catch (Exception error) {
            return unavailable("诊断内容无法解析：" + error.getClass().getSimpleName());
        }

        JSONObject configuration = root.optJSONObject("configurationAtRender");
        JSONObject hits = root.optJSONObject("runtimeHits");
        JSONObject samples = root.optJSONObject("runtimeSamples");
        JSONObject notes = root.optJSONObject("runtimeNotes");
        Map<String, JSONObject> installations = index(root.optJSONArray("hookInstallations"));
        Map<String, JSONObject> resolutions = index(root.optJSONArray("resolutions"));
        Consistency consistency = consistency(samples, configuration);
        String fatal = value(root, "fatalError", null);
        boolean healthy = root.optBoolean("allRequestedHooksInstalled", false);

        List<Section> sections = new ArrayList<>();
        sections.add(new Section("功能状态", featureRows(
                hits, samples, installations, resolutions)));
        sections.add(new Section("定位", locationRows(configuration, consistency)));
        sections.add(new Section("Wi-Fi", wifiRows(configuration, notes)));
        sections.add(new Section("开关", switchRows(configuration)));

        JSONArray log = root.optJSONArray("recentLog");
        int total = log == null ? 0 : log.length();
        int from = Math.max(0, total - logTail);
        List<String> logLines = new ArrayList<>();
        for (int index = from; index < total; index++) {
            logLines.add(log.optString(index, ""));
        }
        String trimNote = from > 0 ? "已省略较早的 " + from + " 条" : null;

        String fingerprint = value(root, "apkContentFingerprintSha256", "");
        return new DiagnosticSummary(
                true,
                null,
                value(root, "moduleVersion", "?"),
                root.optInt("moduleVersionCode", 0),
                value(root, "targetVersionName", "?"),
                root.optInt("targetVersionCode", 0),
                fatal != null ? "启动失败" : healthy ? "运行正常" : "已降级",
                fatal != null ? Level.BAD : healthy ? Level.OK : Level.WARN,
                consistency,
                root.optInt("actualHookCount", 0),
                root.optInt("expectedHookCount", 0),
                resolvedCount(root) + "/" + FeatureCatalog.featureIds().size(),
                root.optInt("durationMs", 0),
                fingerprint.length() > 12 ? fingerprint.substring(0, 12) : fingerprint,
                fatal,
                sections,
                logLines,
                trimNote);
    }

    private static DiagnosticSummary unavailable(String message) {
        return new DiagnosticSummary(
                false, message, "?", 0, "?", 0, "未知", Level.MUTED,
                Consistency.NOT_CONFIGURED, 0, 0, "0/0", 0, "", null,
                List.of(), List.of(), null);
    }

    private static List<Row> featureRows(
            JSONObject hits,
            JSONObject samples,
            Map<String, JSONObject> installations,
            Map<String, JSONObject> resolutions) {
        List<Row> rows = new ArrayList<>();
        for (String featureId : FeatureCatalog.featureIds()) {
            JSONObject installation = installations.get(featureId);
            JSONObject resolution = resolutions.get(featureId);
            // The count rides beside the name so a row is one line tall; only a
            // sampled value earns a second line, and only when there is one.
            String note = "命中 "
                    + (hits == null ? 0L : hits.optLong(featureId, 0L)) + " 次";
            String sample = samples == null ? null : value(samples, featureId, null);
            rows.add(Row.chip(
                    featureLabel(featureId),
                    installState(installation, resolution),
                    note,
                    sample == null ? null : "已采样 (" + sample + ")",
                    installLevel(installation, resolution)));
        }
        return rows;
    }

    private static List<Row> locationRows(
            JSONObject configuration, Consistency consistency) {
        List<Row> rows = new ArrayList<>();
        rows.add(Row.chip("坐标一致性", consistency.label(), consistency.level()));
        String latitude = configuration == null
                ? null : value(configuration, "configuredLatitude", null);
        String longitude = configuration == null
                ? null : value(configuration, "configuredLongitude", null);
        if (latitude != null && longitude != null) {
            rows.add(Row.plain("配置坐标", latitude + ", " + longitude, Level.INFO));
            String place = value(configuration, "configuredPlaceName", null);
            if (place != null) {
                rows.add(Row.plain("地点", place, Level.INFO));
            }
        } else {
            rows.add(Row.plain("配置坐标", "未设置", Level.MUTED));
        }
        return rows;
    }

    private static List<Row> wifiRows(JSONObject configuration, JSONObject notes) {
        List<Row> rows = new ArrayList<>();
        if (configuration == null || !configuration.optBoolean("wifiProfileComplete", false)) {
            rows.add(Row.plain("配置", "未设置", Level.MUTED));
            return rows;
        }
        rows.add(Row.plain("SSID", value(configuration, "configuredSsid", "未设置"), Level.INFO));
        rows.add(Row.plain("BSSID", value(configuration, "configuredBssid", "未设置"), Level.INFO));
        rows.add(Row.plain("MAC", value(configuration, "configuredMac", "未设置"), Level.INFO));
        addNote(rows, notes, "wifi.fields", "字段保真");
        addNote(rows, notes, "wifi.scan", "扫描列表");
        addNote(rows, notes, "wifi.detail", "说明");
        return rows;
    }

    private static void addNote(
            List<Row> rows, JSONObject notes, String key, String label) {
        String note = value(notes, key, null);
        if (note != null) {
            // The scan list answers "did the repair apply", so a refusal is worth
            // noticing rather than reading as one more neutral fact.
            Level level = note.startsWith("未注入") || note.startsWith("无法")
                    ? Level.WARN : Level.OK;
            rows.add(Row.chip(label, note, level));
        }
    }

    private static List<Row> switchRows(JSONObject configuration) {
        List<Row> rows = new ArrayList<>();
        if (configuration == null) {
            rows.add(Row.plain("已开启", "无", Level.MUTED));
            return rows;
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
        collect(on, configuration, "backgroundBlurEnabled", "背景模糊");
        rows.add(Row.plain("已开启", on.isEmpty() ? "无" : String.join("、", on),
                on.isEmpty() ? Level.MUTED : Level.OK));
        boolean photoSelected = configuration.optBoolean("photoSelected", false);
        rows.add(Row.plain(
                "替换图片",
                photoSelected
                        ? configuration.optLong("photoBytes", 0L) + " 字节"
                        : "未选择",
                photoSelected ? Level.OK : Level.MUTED));
        rows.add(Row.plain(
                "偏好来源",
                configuration.optBoolean("remotePreferencesAvailable", false)
                        ? "LSPosed 设置服务" : "不可用",
                configuration.optBoolean("remotePreferencesAvailable", false)
                        ? Level.OK : Level.WARN));
        boolean persistent = configuration.optBoolean("targetLocalPreferencesAttached", false);
        boolean live = configuration.optBoolean("liveUpdateListenerRegistered", false);
        // Two rows rather than one long chip: the combined sentence did not fit beside
        // a label on a phone, and a chip that has to wrap stops reading as a verdict.
        rows.add(Row.plain("持久化",
                persistent ? "已接管目标私有存储" : "未接管",
                persistent ? Level.OK : Level.WARN));
        rows.add(Row.plain("实时更新",
                live ? "已注册" : "未注册",
                live ? Level.OK : Level.WARN));
        return rows;
    }

    private static void collect(
            List<String> on, JSONObject configuration, String key, String label) {
        if (configuration.optBoolean(key, false)) {
            on.add(label);
        }
    }

    // ---- rules shared with the text renderer -------------------------------------

    /** The short Chinese name used for a feature everywhere it is shown. */
    static String featureLabel(String featureId) {
        return LABELS.getOrDefault(featureId, featureId);
    }

    /** "已安装 3/3", or why it is not, in the words the panel uses. */
    static String installState(JSONObject installation, JSONObject resolution) {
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

    static Level installLevel(JSONObject installation, JSONObject resolution) {
        if (installation == null) {
            return Level.MUTED;
        }
        if (installation.optBoolean("success", false)) {
            return Level.OK;
        }
        return installation.optString("error", "").isEmpty()
                && (resolution == null || !"NOT_FOUND".equals(resolution.optString("status")))
                ? Level.WARN
                : Level.BAD;
    }

    /**
     * Compares the substituted coordinates against the configured ones. Only the
     * substituted values can be checked here: the module never learns what the real
     * fix would have been, so a match means "the hooks that fired agree with the
     * configuration", not "the configuration is truthful".
     */
    static Consistency consistency(JSONObject samples, JSONObject configuration) {
        if (configuration == null
                || !configuration.optBoolean("locationProfileComplete", false)) {
            return Consistency.NOT_CONFIGURED;
        }
        Double latitude = configurationDouble(configuration, "configuredLatitude");
        Double longitude = configurationDouble(configuration, "configuredLongitude");
        if (latitude == null || longitude == null) {
            return Consistency.NOT_CONFIGURED;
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
                return Consistency.MISMATCH;
            }
        }
        return compared == 0 ? Consistency.NOT_SAMPLED : Consistency.MATCH;
    }

    static String resolvedCount(JSONObject root) {
        JSONArray resolutions = root.optJSONArray("resolutions");
        if (resolutions == null) {
            return "0";
        }
        int resolved = 0;
        for (int index = 0; index < resolutions.length(); index++) {
            JSONObject item = resolutions.optJSONObject(index);
            if (item != null && value(item, "status", "").startsWith("RESOLVED")) {
                resolved++;
            }
        }
        return Integer.toString(resolved);
    }

    static Double configurationDouble(JSONObject configuration, String key) {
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

    static double[] parse(String sample) {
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

    static String shorten(String text) {
        String collapsed = text.replace('\n', ' ').trim();
        return collapsed.length() > 60 ? collapsed.substring(0, 60) + "…" : collapsed;
    }

    static Map<String, JSONObject> index(JSONArray array) {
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

    static String value(JSONObject object, String key, String fallback) {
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

    // ---- accessors ---------------------------------------------------------------

    boolean available() {
        return available;
    }

    String message() {
        return message;
    }

    String moduleVersion() {
        return moduleVersion;
    }

    int moduleVersionCode() {
        return moduleVersionCode;
    }

    String targetVersionName() {
        return targetVersionName;
    }

    int targetVersionCode() {
        return targetVersionCode;
    }

    String status() {
        return status;
    }

    Level statusLevel() {
        return statusLevel;
    }

    Consistency consistency() {
        return consistency;
    }

    int actualHooks() {
        return actualHooks;
    }

    int expectedHooks() {
        return expectedHooks;
    }

    String resolvedFeatures() {
        return resolvedFeatures;
    }

    int durationMs() {
        return durationMs;
    }

    String fingerprint() {
        return fingerprint;
    }

    String fatalError() {
        return fatalError;
    }

    List<Section> sections() {
        return sections;
    }

    List<String> logLines() {
        return logLines;
    }

    String logTrimNote() {
        return logTrimNote;
    }
}
