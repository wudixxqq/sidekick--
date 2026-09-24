package io.github.lqb9.sidekicktool;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

public final class ProfileValidationTest {
    @Test
    public void locationRejectsOutOfRangeCoordinates() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new LocationProfile(90.1d, 120.0d, "name", "address"));
        assertThrows(
                IllegalArgumentException.class,
                () -> new LocationProfile(30.0d, -180.1d, "name", "address"));
    }

    @Test
    public void locationNormalizesEmptyLabels() {
        LocationProfile profile = new LocationProfile(30.0d, 120.0d, "", "");
        assertEquals("自定义位置", profile.name());
        assertEquals("自定义位置", profile.address());
    }

    @Test
    public void wifiNormalizesQuotedSsidAndMacCase() {
        WifiProfile profile = new WifiProfile(
                "\"Office\"", "aa:bb:cc:dd:ee:ff", "11:22:33:44:55:aa");
        assertEquals("Office", profile.ssid());
        assertEquals("\"Office\"", profile.quotedSsid());
        assertEquals("AA:BB:CC:DD:EE:FF", profile.bssid());
        assertEquals("11:22:33:44:55:AA", profile.mac());
    }

    @Test
    public void wifiRejectsInvalidIdentity() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new WifiProfile("Office", "not-a-bssid", "11:22:33:44:55:66"));
    }

    @Test
    public void pastedCoordinatesAreReadAsLatitudeThenLongitude() {
        LocationProfile profile = LocationProfile.parseCoordinates("26.538664, 106.80582");
        assertEquals(26.538664d, profile.latitude(), 1e-9);
        assertEquals(106.80582d, profile.longitude(), 1e-9);
    }

    @Test
    public void pastedCoordinatesAcceptSpacesAndGeoUris() {
        assertEquals(
                26.538664d,
                LocationProfile.parseCoordinates("26.538664 106.80582").latitude(),
                1e-9);
        assertEquals(
                106.80582d,
                LocationProfile.parseCoordinates(
                        "geo:26.538664,106.80582?q=26.538664,106.80582").longitude(),
                1e-9);
    }

    @Test
    public void aShareLinkIsReadPastItsOtherNumbers() {
        // zoom=17 comes first and has no decimal point, so it must not be mistaken for
        // a coordinate.
        LocationProfile profile = LocationProfile.parseCoordinates(
                "https://map.qq.com/?zoom=17&latlng=26.538664,106.80582");
        assertEquals(26.538664d, profile.latitude(), 1e-9);
        assertEquals(106.80582d, profile.longitude(), 1e-9);
    }

    @Test
    public void longitudeFirstIsSwappedBecauseNothingElseCouldBeValid() {
        LocationProfile profile = LocationProfile.parseCoordinates(
                "https://uri.amap.com/marker?position=106.80582,26.538664");
        assertEquals(26.538664d, profile.latitude(), 1e-9);
        assertEquals(106.80582d, profile.longitude(), 1e-9);
    }

    @Test
    public void negativeLongitudesSurviveTheRoundTrip() {
        LocationProfile profile = LocationProfile.parseCoordinates("40.7128, -74.0060");
        assertEquals(40.7128d, profile.latitude(), 1e-9);
        assertEquals(-74.0060d, profile.longitude(), 1e-9);
    }

    @Test
    public void integerPairsAreOnlyAcceptedWhenTheOrderIsUnambiguous() {
        LocationProfile profile = LocationProfile.parseCoordinates("26, 106");
        assertEquals(26.0d, profile.latitude(), 1e-9);
        assertEquals(106.0d, profile.longitude(), 1e-9);

        // 26 and 40 are both plausible latitudes, so guessing would be reckless.
        assertThrows(
                IllegalArgumentException.class,
                () -> LocationProfile.parseCoordinates("26, 40"));
    }

    @Test
    public void unusablePastesAreRejectedWithAReadableReason() {
        assertThrows(
                IllegalArgumentException.class,
                () -> LocationProfile.parseCoordinates("没有数字"));
        assertThrows(
                IllegalArgumentException.class,
                () -> LocationProfile.parseCoordinates(""));
        assertThrows(
                IllegalArgumentException.class,
                () -> LocationProfile.parseCoordinates("200.1, 300.2"));
    }
}
