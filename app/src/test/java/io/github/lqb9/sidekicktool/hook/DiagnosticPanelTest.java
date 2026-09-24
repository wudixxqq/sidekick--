package io.github.lqb9.sidekicktool.hook;

import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;

/**
 * The panel is what a user actually reads, and it is the only piece of the diagnostic
 * path that is pure enough to test. Every assertion here is a line someone has to be
 * able to read on a phone after a failure, so the tests are written against the
 * rendered text rather than against the report structure.
 */
public final class DiagnosticPanelTest {

    private static final double LATITUDE = 26.538664;
    private static final double LONGITUDE = 106.80582;

    @Test
    public void rendersHeaderTotalsAndFingerprint() throws Exception {
        String panel = DiagnosticPanel.render(report().toString());

        assertTrue(panel, panel.startsWith("诊断中心 V1.0.2"));
        assertTrue(panel, panel.contains("模块：sidekick-tool V1.0.2 (20)"));
        assertTrue(panel, panel.contains("企业微信：5.0.11 (81206)"));
        assertTrue(panel, panel.contains("Hook 安装：45/45"));
        assertTrue(panel, panel.contains("解析：10/10"));
        assertTrue(panel, panel.contains("运行正常"));
        assertTrue(panel, panel.contains("APK 指纹：B062597D6AF8"));
    }

    @Test
    public void featureLinesCarryInstallStateHitCountAndSample() throws Exception {
        String panel = DiagnosticPanel.render(report().toString());

        assertTrue(
                panel,
                panel.contains("系统定位：已安装 3/3 | 命中 12 次 | 已采样 (26.538664, 106.80582)"));
        assertTrue(panel, panel.contains("撤回保留：已安装 3/3 | 命中 0 次"));
        assertTrue(panel, panel.contains("Wi-Fi 身份：已安装 5/5"));
    }

    @Test
    public void coordinatesThatMatchTheConfigurationPass() throws Exception {
        String panel = DiagnosticPanel.render(report().toString());
        assertTrue(panel, panel.contains("坐标一致性：坐标一致"));
    }

    @Test
    public void coordinatesThatDisagreeWithTheConfigurationAreCalledOut() throws Exception {
        JSONObject report = report();
        ((JSONObject) report.optJSONObject("runtimeSamples"))
                .put(FeatureCatalog.TENCENT_LOCATION, "26.5, 106.8");

        String panel = DiagnosticPanel.render(report.toString());
        assertTrue(panel, panel.contains("坐标一致性：坐标不一致"));
        assertTrue(panel, panel.contains("运行状态：运行正常 | 坐标不一致"));
    }

    @Test
    public void withoutASampleThePanelSaysSoInsteadOfClaimingAgreement() throws Exception {
        JSONObject report = report();
        report.put("runtimeSamples", new JSONObject());

        String panel = DiagnosticPanel.render(report.toString());
        assertTrue(panel, panel.contains("坐标一致性：坐标未采样"));
    }

    @Test
    public void withoutAConfiguredLocationThereIsNothingToCompare() throws Exception {
        JSONObject report = report();
        report.optJSONObject("configurationAtRender").remove("configuredLatitude");
        report.optJSONObject("configurationAtRender").remove("configuredLongitude");

        String panel = DiagnosticPanel.render(report.toString());
        assertTrue(panel, panel.contains("坐标一致性：坐标未配置"));
        assertTrue(panel, panel.contains("配置坐标：未设置"));
    }

    @Test
    public void aFailedInstallShowsTheReasonRatherThanAnEmptyState() throws Exception {
        JSONObject report = report();
        JSONObject installation = installation(report, FeatureCatalog.VOICE_FORWARD);
        installation.put("success", false);
        installation.put("actualHookCount", 0);
        installation.put("error", "resolution NOT_FOUND: no verified candidate");

        String panel = DiagnosticPanel.render(report.toString());
        assertTrue(panel, panel.contains("语音转发：未安装（resolution NOT_FOUND"));
    }

    @Test
    public void aStartupFailureIsSurfacedInTheHeader() throws Exception {
        JSONObject report = report();
        report.put("fatalError", "IllegalStateException: dexkit unavailable");
        report.put("allRequestedHooksInstalled", false);

        String panel = DiagnosticPanel.render(report.toString());
        assertTrue(panel, panel.contains("运行状态：启动失败"));
        assertTrue(panel, panel.contains("失败原因：IllegalStateException: dexkit unavailable"));
    }

    @Test
    public void wifiSectionReportsTheConsistencyFindings() throws Exception {
        String panel = DiagnosticPanel.render(report().toString());

        assertTrue(panel, panel.contains("SSID：Office-5G"));
        assertTrue(panel, panel.contains("BSSID：A0:1B:2C:3D:4E:5F"));
        assertTrue(panel, panel.contains("字段保真：已保留 11 项"));
        assertTrue(panel, panel.contains("扫描列表：已补充 Office-5G / A0:1B:2C:3D:4E:5F"));
    }

    @Test
    public void wifiSectionStaysHonestWhenNothingIsConfigured() throws Exception {
        JSONObject report = report();
        report.optJSONObject("configurationAtRender").put("wifiProfileComplete", false);

        String panel = DiagnosticPanel.render(report.toString());
        assertTrue(panel, panel.contains("Wi-Fi：\n  配置：未设置"));
    }

    @Test
    public void enabledSwitchesAreListedAndNoneIsSpelledOut() throws Exception {
        JSONObject report = report();
        JSONObject configuration = report.optJSONObject("configurationAtRender");
        configuration.put("locationEnabled", true);
        configuration.put("wifiEnabled", true);

        String panel = DiagnosticPanel.render(report.toString());
        assertTrue(panel, panel.contains("已开启：定位、Wi-Fi"));
        assertTrue(panel, panel.contains("替换图片：20480 字节"));
    }

    @Test
    public void everySwitchOffIsAReadableState() throws Exception {
        JSONObject report = report();
        JSONObject configuration = report.optJSONObject("configurationAtRender");
        configuration.put("locationEnabled", false);
        configuration.put("wifiEnabled", false);
        configuration.put("quickMenuEnabled", false);
        configuration.put("targetLocalPreferencesAttached", false);

        String panel = DiagnosticPanel.render(report.toString());
        assertTrue(panel, panel.contains("已开启：无"));
        assertTrue(panel, panel.contains("持久化：未接管"));
    }

    @Test
    public void theLogTailIsTrimmedWithAnExplicitNote() throws Exception {
        JSONObject report = report();
        JSONArray log = new JSONArray();
        for (int index = 0; index < 50; index++) {
            log.put("1788184395" + index + "  (Resolver) line-" + index);
        }
        report.put("recentLog", log);

        String panel = DiagnosticPanel.render(report.toString());
        assertTrue(panel, panel.contains("（已省略较早的 10 条）"));
        assertTrue(panel, panel.contains("line-10"));
        assertTrue(panel, panel.contains("line-49"));
        assertTrue(panel, !panel.contains("line-9\n"));
    }

    @Test
    public void anEmptyLogSaysSo() throws Exception {
        JSONObject report = report();
        report.put("recentLog", new JSONArray());
        String panel = DiagnosticPanel.render(report.toString());
        assertTrue(panel, panel.contains("（暂无）"));
    }

    @Test
    public void exportedFileCarriesThePanelAndTheRawReport() {
        String panel = DiagnosticPanel.render(report().toString());
        String text = DiagnosticPanel.exportText(panel, "{\n  \"schema\": 6\n}");

        assertTrue(text, text.startsWith("诊断中心 V1.0.2"));
        assertTrue(text, text.contains("最近诊断日志："));
        assertTrue(text, text.contains("===== 原始诊断 JSON ====="));
        assertTrue(text, text.contains("\"schema\": 6"));
    }

    @Test
    public void exportTextToleratesMissingHalves() {
        String text = DiagnosticPanel.exportText(null, null);
        assertTrue(text, text.contains("===== 原始诊断 JSON ====="));
        assertTrue(text, text.endsWith("\n"));
    }

    @Test
    public void aBlankReportExplainsItselfInsteadOfRenderingNothing() throws Exception {
        assertTrue(DiagnosticPanel.render(null).contains("诊断尚未生成"));
        assertTrue(DiagnosticPanel.render("  ").contains("诊断尚未生成"));
    }

    @Test
    public void aCorruptReportIsReportedRatherThanThrown() throws Exception {
        String panel = DiagnosticPanel.render("{not json");
        assertTrue(panel, panel.contains("诊断内容无法解析："));
    }

    @Test
    public void aReportMissingEverythingStillRendersEverySection() throws Exception {
        String panel = DiagnosticPanel.render(new JSONObject().toString());

        assertTrue(panel, panel.contains("诊断中心 V?"));
        assertTrue(panel, panel.contains("Hook 安装：0/0"));
        assertTrue(panel, panel.contains("运行状态：已降级"));
        assertTrue(panel, panel.contains("坐标一致性：坐标未配置"));
        assertTrue(panel, panel.contains("最近诊断日志："));
    }

    private static JSONObject installation(JSONObject report, String featureId) {
        JSONArray installations = report.optJSONArray("hookInstallations");
        for (int index = 0; index < installations.length(); index++) {
            JSONObject item = installations.optJSONObject(index);
            if (item != null && featureId.equals(item.optString("feature"))) {
                return item;
            }
        }
        throw new IllegalStateException("missing installation for " + featureId);
    }

    private static JSONObject report() {
        JSONObject report = new JSONObject();
        put(report, "schema", 6);
        put(report, "moduleVersion", "1.0.2");
        put(report, "moduleVersionCode", 20);
        put(report, "targetPackage", "com.tencent.wework");
        put(report, "targetVersionName", "5.0.11");
        put(report, "targetVersionCode", 81206);
        put(report, "apkContentFingerprintSha256",
                "B062597D6AF8E4BA1A8D821DC09E92BB65A0C4CB9073A532D25EE7309852FEF5");
        put(report, "durationMs", 4321);
        put(report, "generatedAtEpochMs", 1788184395994L);
        put(report, "expectedHookCount", 45);
        put(report, "actualHookCount", 45);
        put(report, "allRequestedHooksInstalled", true);

        JSONObject configuration = new JSONObject();
        put(configuration, "remotePreferencesAvailable", true);
        put(configuration, "liveUpdateListenerRegistered", true);
        put(configuration, "targetLocalPreferencesAttached", true);
        put(configuration, "locationProfileComplete", true);
        put(configuration, "configuredLatitude", Double.toString(LATITUDE));
        put(configuration, "configuredLongitude", Double.toString(LONGITUDE));
        put(configuration, "configuredPlaceName", "公司");
        put(configuration, "wifiProfileComplete", true);
        put(configuration, "configuredSsid", "Office-5G");
        put(configuration, "configuredBssid", "A0:1B:2C:3D:4E:5F");
        put(configuration, "configuredMac", "A0:1B:2C:3D:4E:60");
        put(configuration, "locationEnabled", false);
        put(configuration, "wifiEnabled", false);
        put(configuration, "photoEnabled", false);
        put(configuration, "watermarkEnabled", false);
        put(configuration, "readReceiptEnabled", false);
        put(configuration, "antiRevokeEnabled", false);
        put(configuration, "tabletModeEnabled", false);
        put(configuration, "voiceForwardEnabled", false);
        put(configuration, "quickMenuEnabled", true);
        put(configuration, "photoSelected", true);
        put(configuration, "photoBytes", 20480L);
        put(report, "configurationAtRender", configuration);

        JSONObject hits = new JSONObject();
        JSONObject samples = new JSONObject();
        for (String featureId : FeatureCatalog.featureIds()) {
            put(hits, featureId, 0L);
        }
        put(hits, FeatureCatalog.SYSTEM_LOCATION, 12L);
        put(samples, FeatureCatalog.SYSTEM_LOCATION, LATITUDE + ", " + LONGITUDE);
        put(samples, FeatureCatalog.TENCENT_LOCATION, LATITUDE + ", " + LONGITUDE);
        put(report, "runtimeHits", hits);
        put(report, "runtimeSamples", samples);

        JSONObject notes = new JSONObject();
        put(notes, WifiIdentityHook.NOTE_FIELDS, "已保留 11 项");
        put(notes, WifiIdentityHook.NOTE_SCAN, "已补充 Office-5G / A0:1B:2C:3D:4E:5F");
        put(report, "runtimeNotes", notes);

        JSONArray log = new JSONArray();
        log.put("1788184395994  (Module) Module loaded in com.tencent.wework");
        log.put("1788184396061  (Resolver) Resolver scan starting: versionCode=81206");
        put(report, "recentLog", log);

        JSONArray resolutions = new JSONArray();
        JSONArray installations = new JSONArray();
        for (String featureId : FeatureCatalog.featureIds()) {
            JSONObject resolution = new JSONObject();
            put(resolution, "feature", featureId);
            put(resolution, "status", "RESOLVED_FROM_SCAN");
            put(resolution, "candidateCount", 1);
            put(resolution, "detail", "unique verified candidate");
            resolutions.put(resolution);

            JSONObject item = new JSONObject();
            put(item, "feature", featureId);
            put(item, "success", true);
            put(item, "expectedHookCount", expectedHooks(featureId));
            put(item, "actualHookCount", expectedHooks(featureId));
            installations.put(item);
        }
        put(report, "resolutions", resolutions);
        put(report, "hookInstallations", installations);
        return report;
    }

    private static int expectedHooks(String featureId) {
        // Literal on purpose: the point of this test is the rendered text, and the hook
        // budget itself is pinned where it belongs, in HookContractTest.
        if (FeatureCatalog.SYSTEM_LOCATION.equals(featureId)) {
            return 3;
        }
        if (FeatureCatalog.ANTI_REVOKE.equals(featureId)) {
            return 3;
        }
        if (FeatureCatalog.WIFI_IDENTITY.equals(featureId)) {
            return 5;
        }
        return 1;
    }

    /** Keeps the builder readable; org.json's put throws on checked exceptions. */
    private static void put(JSONObject target, String key, Object value) {
        try {
            target.put(key, value);
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
    }
}
