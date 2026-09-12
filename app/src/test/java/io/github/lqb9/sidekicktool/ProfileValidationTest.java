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
}
