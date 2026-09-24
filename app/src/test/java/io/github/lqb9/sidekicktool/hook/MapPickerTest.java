package io.github.lqb9.sidekicktool.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/**
 * Pins which components the map button is allowed to try.
 *
 * <p>A wrong guess opens an unrelated screen inside the target, so the interesting
 * cases here are the ones that must <em>not</em> match as much as the ones that must.
 */
public final class MapPickerTest {

    private static final String KNOWN =
            "com.tencent.wework.enterprise.attendance.controller.ShareLocationActivity";

    @Test
    public void theKnownComponentComesFirst() {
        List<String> ordered = MapPicker.order(
                List.of("com.tencent.wework.enterprise.attendance.controller.PickLocationActivity"),
                KNOWN);
        assertEquals(KNOWN, ordered.get(0));
        assertEquals(2, ordered.size());
    }

    @Test
    public void declaredActivitiesThatReadLikeAPickerAreOfferedAfterIt() {
        List<String> ordered = MapPicker.order(
                List.of(
                        "com.tencent.wework.attendance.LocationSelectActivity",
                        "com.tencent.wework.chat.ChatActivity",
                        "com.tencent.wework.attendance.LocationReportActivity"),
                KNOWN);

        assertEquals(
                List.of(
                        KNOWN,
                        "com.tencent.wework.attendance.LocationSelectActivity"),
                ordered);
    }

    @Test
    public void aLocationScreenThatIsNotAPickerIsLeftAlone() {
        assertFalse(MapPicker.looksLikePicker(
                "com.tencent.wework.attendance.LocationReportActivity"));
        assertFalse(MapPicker.looksLikePicker(
                "com.tencent.wework.attendance.AttendanceActivity"));
        assertFalse(MapPicker.looksLikePicker(
                "com.tencent.wework.attendance.PickPhotoActivity"));
    }

    @Test
    public void everyPickerFlavouredNameIsRecognised() {
        assertTrue(MapPicker.looksLikePicker(
                "com.tencent.wework.x.ShareLocationActivity"));
        assertTrue(MapPicker.looksLikePicker(
                "com.tencent.wework.x.LocationPickerActivity"));
        assertTrue(MapPicker.looksLikePicker(
                "com.tencent.wework.x.SelectLocationActivity"));
        assertTrue(MapPicker.looksLikePicker(
                "com.tencent.wework.x.ChooseLocationActivity"));
        assertTrue(MapPicker.looksLikePicker(
                "com.tencent.wework.x.picklocationactivity"));
    }

    @Test
    public void candidatesAreDeduplicatedAndStable() {
        List<String> ordered = MapPicker.order(
                List.of(
                        "com.tencent.wework.x.ShareLocationActivity",
                        KNOWN,
                        "com.tencent.wework.a.LocationPickActivity",
                        "com.tencent.wework.b.LocationPickActivity"),
                KNOWN);

        assertEquals(
                List.of(
                        KNOWN,
                        "com.tencent.wework.a.LocationPickActivity",
                        "com.tencent.wework.b.LocationPickActivity",
                        "com.tencent.wework.x.ShareLocationActivity"),
                ordered);
    }

    @Test
    public void anUnavailableManifestStillLeavesTheKnownName() {
        assertEquals(List.of(KNOWN), MapPicker.order(List.of(), KNOWN));
        assertEquals(List.of(KNOWN), MapPicker.order(null, KNOWN));
    }
}
