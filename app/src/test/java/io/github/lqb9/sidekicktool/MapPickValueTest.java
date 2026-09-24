package io.github.lqb9.sidekicktool;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The picker callback and the request string that crosses into the hooked process.
 *
 * <p>The first case is the callback this feature was written against, copied verbatim from a
 * device session, so a change in the picker's parameter names fails here instead of on a
 * phone.</p>
 */
public final class MapPickValueTest {

    private static final String OBSERVED_CALLBACK =
            "name=%E7%BB%8D%E5%85%B4%E5%B8%82%E6%9F%AF%E6%A1%A5%E5%8C%BA%E4%BA%BA%E6%B0%91%E6%94%BF%E5%BA%9C"
                    + "&latng=30.08189,120.49476"
                    + "&addr=%E6%B5%99%E6%B1%9F%E7%9C%81%E7%BB%8D%E5%85%B4%E5%B8%82%E6%9F%AF%E6%A1%A5%E5%8C%BA"
                    + "%E6%9F%AF%E6%A1%A5%E8%A1%97%E9%81%93%E7%BE%A4%E8%B4%A4%E8%B7%AF1661%E5%8F%B7"
                    + "&city=%E7%BB%8D%E5%85%B4%E5%B8%82&module=locationPicker";

    @Test
    public void readsTheCallbackThePickerActuallySends() {
        LocationProfile profile = MapPickValue.parseCallback(OBSERVED_CALLBACK);
        assertEquals("绍兴市柯桥区人民政府", profile.name());
        assertEquals("浙江省绍兴市柯桥区柯桥街道群贤路1661号", profile.address());
        assertEquals(30.08189d, profile.latitude(), 0.000001d);
        assertEquals(120.49476d, profile.longitude(), 0.000001d);
    }

    @Test
    public void acceptsAQueryThatKeepsItsQuestionMark() {
        LocationProfile profile = MapPickValue.parseCallback("?" + OBSERVED_CALLBACK);
        assertEquals("绍兴市柯桥区人民政府", profile.name());
    }

    @Test
    public void fallsBackToTheDefaultLabelWhenThePointHasNoName() {
        LocationProfile profile = MapPickValue.parseCallback("latng=30.0,120.0");
        assertEquals("自定义位置", profile.name());
        assertEquals("自定义位置", profile.address());
    }

    @Test
    public void rejectsCallbacksWithoutUsableCoordinates() {
        assertThrows(IllegalArgumentException.class, () -> MapPickValue.parseCallback(""));
        assertThrows(
                IllegalArgumentException.class,
                () -> MapPickValue.parseCallback("name=x&addr=y"));
        assertThrows(
                IllegalArgumentException.class,
                () -> MapPickValue.parseCallback("latng=30.0"));
        assertThrows(
                IllegalArgumentException.class,
                () -> MapPickValue.parseCallback("latng=north,120.0"));
        assertThrows(
                IllegalArgumentException.class,
                () -> MapPickValue.parseCallback("latng=91.0,120.0"));
    }

    @Test
    public void requestRoundTripsThroughTheProcessBoundary() {
        LocationProfile profile = new LocationProfile(
                30.08189d, 120.49476d, "甲方 & 乙方 = 会议室", "浙江省 绍兴市 群贤路 1661 号");
        String request = MapPickValue.toRequest(profile, 1757550000000L);
        MapPickValue.Request parsed = MapPickValue.parseRequest(request);
        assertNotNull(parsed);
        assertEquals(1757550000000L, parsed.stamp());
        assertEquals(profile.name(), parsed.profile().name());
        assertEquals(profile.address(), parsed.profile().address());
        assertEquals(profile.latitude(), parsed.profile().latitude(), 0.000001d);
        assertEquals(profile.longitude(), parsed.profile().longitude(), 0.000001d);
    }

    @Test
    public void aStampedRequestStaysWellUnderTheProfileLimit() {
        LocationProfile profile = new LocationProfile(30.0d, 120.0d, "名字", "地址");
        String request = MapPickValue.toRequest(profile, 1L);
        assertTrue("request too long: " + request.length(), request.length() < 200);
    }

    @Test
    public void thePickerIsReadyOnlyWhenTheSwitchIsOnAndAKeyExists() {
        assertTrue(MapPickValue.pickerReady(true, "74GBZ-Y5MET", "key20260829"));
        assertFalse(MapPickValue.pickerReady(false, "74GBZ-Y5MET", "key20260829"));
        assertFalse(MapPickValue.pickerReady(true, "", "key20260829"));
        assertFalse(MapPickValue.pickerReady(true, "   ", "key20260829"));
        assertFalse(MapPickValue.pickerReady(true, null, "key20260829"));
        assertFalse(MapPickValue.pickerReady(true, "74GBZ-Y5MET", ""));
        assertFalse(MapPickValue.pickerReady(true, "74GBZ-Y5MET", null));
    }

    @Test
    public void rejectsRequestsThatCannotBeApplied() {
        assertNull(MapPickValue.parseRequest(null));
        assertNull(MapPickValue.parseRequest(""));
        assertNull(MapPickValue.parseRequest("latng=30.0,120.0"));
        assertNull(MapPickValue.parseRequest("stamp=12"));
        assertNull(MapPickValue.parseRequest("latng=30.0,120.0&stamp=not-a-number"));
        String stamped = MapPickValue.toRequest(
                new LocationProfile(30.0d, 120.0d, "n", "a"), 1L);
        assertNull(MapPickValue.parseRequest(stamped.replace("stamp=", "stemp=")));
    }
}
