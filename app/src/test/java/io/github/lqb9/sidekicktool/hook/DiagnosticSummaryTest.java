package io.github.lqb9.sidekicktool.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;

/**
 * The panel on screen and the exported text read the same report, so the rules they
 * share are pinned here: which verdict a row carries, and what the log tail keeps.
 */
public final class DiagnosticSummaryTest {

    private static final double LATITUDE = 26.538664;
    private static final double LONGITUDE = 106.80582;

    @Test
    public void headerCarriesTheCountersAndATrimmedFingerprint() throws Exception {
        DiagnosticSummary summary = DiagnosticSummary.from(report().toString(), 40);

        assertTrue(summary.available());
        assertEquals("1.0.2", summary.moduleVersion());
        assertEquals(20, summary.moduleVersionCode());
        assertEquals("5.0.11", summary.targetVersionName());
        assertEquals(81206, summary.targetVersionCode());
        assertEquals(45, summary.actualHooks());
        assertEquals(45, summary.expectedHooks());
        assertEquals("10/10", summary.resolvedFeatures());
        assertEquals(4321, summary.durationMs());
        assertEquals("B062597D6AF8", summary.fingerprint());
    }

    @Test
    public void aHealthyReportSaysSo() throws Exception {
        DiagnosticSummary summary = DiagnosticSummary.from(report().toString(), 40);
        assertEquals("运行正常", summary.status());
        assertEquals(DiagnosticSummary.Level.OK, summary.statusLevel());
    }

    @Test
    public void aStartupFailureOutranksEverything() throws Exception {
        JSONObject report = report();
        put(report, "fatalError", "IllegalStateException: dexkit unavailable");
        put(report, "allRequestedHooksInstalled", false);

        DiagnosticSummary summary = DiagnosticSummary.from(report.toString(), 40);
        assertEquals("启动失败", summary.status());
        assertEquals(DiagnosticSummary.Level.BAD, summary.statusLevel());
        assertEquals("IllegalStateException: dexkit unavailable", summary.fatalError());
    }

    @Test
    public void coordinatesThatDisagreeAreCalledBad() throws Exception {
        JSONObject report = report();
        ((JSONObject) report.optJSONObject("runtimeSamples"))
                .put(FeatureCatalog.TENCENT_LOCATION, "26.5, 106.8");

        DiagnosticSummary summary = DiagnosticSummary.from(report.toString(), 40);
        assertEquals(DiagnosticSummary.Consistency.MISMATCH, summary.consistency());
        assertEquals(DiagnosticSummary.Level.BAD, summary.consistency().level());
        assertEquals("坐标不一致", summary.consistency().label());
    }

    @Test
    public void withoutASampleNothingIsClaimed() throws Exception {
        JSONObject report = report();
        report.put("runtimeSamples", new JSONObject());
        assertEquals(
                DiagnosticSummary.Consistency.NOT_SAMPLED,
                DiagnosticSummary.from(report.toString(), 40).consistency());
    }

    @Test
    public void withoutAProfileThereIsNothingToCompareAgainst() throws Exception {
        JSONObject report = report();
        report.optJSONObject("configurationAtRender").remove("configuredLatitude");
        report.optJSONObject("configurationAtRender").remove("configuredLongitude");
        assertEquals(
                DiagnosticSummary.Consistency.NOT_CONFIGURED,
                DiagnosticSummary.from(report.toString(), 40).consistency());
    }

    @Test
    public void coordinatesOutsideTheEpsilonCountAsDifferent() throws Exception {
        JSONObject report = report();
        ((JSONObject) report.optJSONObject("runtimeSamples"))
                .put(FeatureCatalog.SYSTEM_LOCATION, "26.5386650, 106.80582");
        assertEquals(
                DiagnosticSummary.Consistency.MISMATCH,
                DiagnosticSummary.from(report.toString(), 40).consistency());
    }

    @Test
    public void everySectionIsPresentInAFixedOrder() throws Exception {
        List<String> titles = DiagnosticSummary.from(report().toString(), 40)
                .sections().stream().map(DiagnosticSummary.Section::title).toList();
        assertEquals(List.of("功能状态", "定位", "Wi-Fi", "开关"), titles);
    }

    @Test
    public void featureRowsCarryChipStateAndHitDetail() throws Exception {
        DiagnosticSummary.Row row = row("功能状态", "系统定位");

        assertTrue(row.chip());
        assertEquals("已安装 3/3", row.value());
        assertEquals(DiagnosticSummary.Level.OK, row.level());
        assertTrue(row.detail(), row.detail().contains("命中 12 次"));
        assertTrue(row.detail(), row.detail().contains("已采样 (26.538664, 106.80582)"));
    }

    @Test
    public void aFeatureThatNeverFiredStillReadsAsInstalled() throws Exception {
        DiagnosticSummary.Row row = row("功能状态", "语音转发");
        assertEquals("已安装 1/1", row.value());
        assertTrue(row.detail(), row.detail().startsWith("命中 0 次"));
        assertEquals(DiagnosticSummary.Level.OK, row.level());
    }

    @Test
    public void aFailedInstallCarriesTheReasonAsABadChip() throws Exception {
        JSONObject report = report();
        JSONObject installation = installation(report, FeatureCatalog.VOICE_FORWARD);
        put(installation, "success", false);
        put(installation, "actualHookCount", 0);
        put(installation, "error", "resolution NOT_FOUND: no verified candidate");

        DiagnosticSummary.Row row = row(DiagnosticSummary.from(report.toString(), 40),
                "功能状态", "语音转发");
        assertTrue(row.value(), row.value().startsWith("未安装（resolution NOT_FOUND"));
        assertEquals(DiagnosticSummary.Level.BAD, row.level());
    }

    @Test
    public void wifiNotesBecomeChipsAndARejectedInjectionIsWorthNoticing() throws Exception {
        JSONObject report = report();
        ((JSONObject) report.optJSONObject("runtimeNotes"))
                .put(WifiIdentityHook.NOTE_SCAN, "未注入：无法构造一致条目");

        DiagnosticSummary summary = DiagnosticSummary.from(report.toString(), 40);
        DiagnosticSummary.Row fields = row(summary, "Wi-Fi", "字段保真");
        assertEquals("已保留 11 项", fields.value());
        assertEquals(DiagnosticSummary.Level.OK, fields.level());

        DiagnosticSummary.Row scan = row(summary, "Wi-Fi", "扫描列表");
        assertEquals(DiagnosticSummary.Level.WARN, scan.level());
    }

    @Test
    public void wifiWithoutAProfileSaysSoInsteadOfShowingBlankFields() throws Exception {
        JSONObject report = report();
        report.optJSONObject("configurationAtRender").put("wifiProfileComplete", false);

        DiagnosticSummary.Section section = section(
                DiagnosticSummary.from(report.toString(), 40), "Wi-Fi");
        assertEquals(1, section.rows().size());
        assertEquals("未设置", section.rows().get(0).value());
    }

    @Test
    public void theSwitchSectionListsWhatIsOn() throws Exception {
        JSONObject report = report();
        JSONObject configuration = report.optJSONObject("configurationAtRender");
        put(configuration, "locationEnabled", true);
        put(configuration, "wifiEnabled", true);
        put(configuration, "quickMenuEnabled", false);

        DiagnosticSummary.Section section = section(
                DiagnosticSummary.from(report.toString(), 40), "开关");
        assertEquals("定位、Wi-Fi", section.rows().get(0).value());
        assertEquals(DiagnosticSummary.Level.OK, section.rows().get(0).level());
    }

    @Test
    public void everythingOffIsAReadableState() throws Exception {
        JSONObject report = report();
        JSONObject configuration = report.optJSONObject("configurationAtRender");
        for (String key : List.of(
                "locationEnabled", "wifiEnabled", "photoEnabled", "watermarkEnabled",
                "readReceiptEnabled", "antiRevokeEnabled", "tabletModeEnabled",
                "voiceForwardEnabled", "quickMenuEnabled", "backgroundBlurEnabled")) {
            put(configuration, key, false);
        }
        DiagnosticSummary.Section section = section(
                DiagnosticSummary.from(report.toString(), 40), "开关");
        assertEquals("无", section.rows().get(0).value());
        assertEquals(DiagnosticSummary.Level.MUTED, section.rows().get(0).level());
    }

    @Test
    public void theLogTailKeepsTheNewestLinesAndSaysWhatItDropped() throws Exception {
        JSONObject report = report();
        JSONArray log = new JSONArray();
        for (int index = 0; index < 50; index++) {
            log.put("line-" + index);
        }
        put(report, "recentLog", log);

        DiagnosticSummary summary = DiagnosticSummary.from(report.toString(), 40);
        assertEquals(40, summary.logLines().size());
        assertEquals("line-10", summary.logLines().get(0));
        assertEquals("line-49", summary.logLines().get(39));
        assertEquals("已省略较早的 10 条", summary.logTrimNote());
    }

    @Test
    public void aShortLogIsNotTrimmed() throws Exception {
        DiagnosticSummary summary = DiagnosticSummary.from(report().toString(), 40);
        assertEquals(2, summary.logLines().size());
        assertNull(summary.logTrimNote());
    }

    @Test
    public void aBlankOrCorruptReportIsUnavailableWithAnExplanation() throws Exception {
        DiagnosticSummary blank = DiagnosticSummary.from(null, 40);
        assertFalse(blank.available());
        assertTrue(blank.message(), blank.message().contains("诊断尚未生成"));

        DiagnosticSummary corrupt = DiagnosticSummary.from("{not json", 40);
        assertFalse(corrupt.available());
        assertTrue(corrupt.message(), corrupt.message().contains("诊断内容无法解析"));
    }

    /**
     * The screen and the exported file must agree: this pins the one string they both
     * derive, so a change to the rule cannot land in only one of them.
     */
    @Test
    public void theTextPanelAndTheSummaryAgreeAboutConsistency() throws Exception {
        DiagnosticSummary summary = DiagnosticSummary.from(report().toString(), 40);
        String text = DiagnosticPanel.render(report().toString());
        assertTrue(text, text.contains("坐标一致性：" + summary.consistency().label()));
    }

    private static DiagnosticSummary.Row row(String sectionTitle, String label) {
        return row(DiagnosticSummary.from(report().toString(), 40), sectionTitle, label);
    }

    private static DiagnosticSummary.Row row(
            DiagnosticSummary summary, String sectionTitle, String label) {
        List<DiagnosticSummary.Row> rows = section(summary, sectionTitle).rows();
        for (DiagnosticSummary.Row row : rows) {
            if (label.equals(row.label())) {
                return row;
            }
        }
        throw new IllegalStateException("no row '" + label + "' in section " + sectionTitle);
    }

    private static DiagnosticSummary.Section section(
            DiagnosticSummary summary, String title) {
        for (DiagnosticSummary.Section section : summary.sections()) {
            if (title.equals(section.title())) {
                return section;
            }
        }
        throw new IllegalStateException("no section " + title);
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
        put(report, "targetVersionName", "5.0.11");
        put(report, "targetVersionCode", 81206);
        put(report, "apkContentFingerprintSha256",
                "B062597D6AF8E4BA1A8D821DC09E92BB65A0C4CB9073A532D25EE7309852FEF5");
        put(report, "durationMs", 4321);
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
