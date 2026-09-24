package io.github.lqb9.sidekicktool.resolver;

import android.location.Location;
import android.location.LocationManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PlatformFeatureCatalog {
    private PlatformFeatureCatalog() {
    }

    public static Map<String, ResolutionOutcome> resolve() {
        Map<String, ResolutionOutcome> outcomes = new LinkedHashMap<>();
        outcomes.put(FeatureCatalog.SYSTEM_LOCATION, systemLocation());
        outcomes.put(FeatureCatalog.WIFI_IDENTITY, wifiIdentity());
        return outcomes;
    }

    private static ResolutionOutcome systemLocation() {
        try {
            Map<String, ResolvedMethod> methods = new LinkedHashMap<>();
            methods.put("last_known", ResolvedMethod.from(
                    LocationManager.class.getDeclaredMethod(
                            "getLastKnownLocation", String.class)));
            methods.put("latitude", ResolvedMethod.from(
                    Location.class.getDeclaredMethod("getLatitude")));
            methods.put("longitude", ResolvedMethod.from(
                    Location.class.getDeclaredMethod("getLongitude")));
            return resolved(
                    FeatureCatalog.SYSTEM_LOCATION,
                    methods,
                    "Android framework API signatures; target-process scope only");
        } catch (ReflectiveOperationException | RuntimeException error) {
            return error(FeatureCatalog.SYSTEM_LOCATION, error);
        }
    }

    private static ResolutionOutcome wifiIdentity() {
        try {
            Map<String, ResolvedMethod> methods = new LinkedHashMap<>();
            methods.put("getConnectionInfo", ResolvedMethod.from(
                    WifiManager.class.getDeclaredMethod("getConnectionInfo")));
            // The scan list has to agree with the connection, otherwise the substituted
            // identity is contradicted by the device's own surroundings: a client that
            // is connected to an access point that appears in no scan result is
            // impossible on an unmodified framework.
            methods.put("getScanResults", ResolvedMethod.from(
                    WifiManager.class.getDeclaredMethod("getScanResults")));
            for (String name : List.of("getSSID", "getBSSID", "getMacAddress")) {
                Method method = WifiInfo.class.getDeclaredMethod(name);
                methods.put(name, ResolvedMethod.from(method));
            }
            return resolved(
                    FeatureCatalog.WIFI_IDENTITY,
                    methods,
                    "Android WifiManager/WifiInfo public APIs; avoids private ROM fields");
        } catch (ReflectiveOperationException | RuntimeException error) {
            return error(FeatureCatalog.WIFI_IDENTITY, error);
        }
    }

    private static ResolutionOutcome resolved(
            String featureId,
            Map<String, ResolvedMethod> methods,
            String evidence) {
        return ResolutionOutcome.resolved(
                featureId,
                ResolutionStatus.RESOLVED_FROM_PLATFORM,
                new ResolvedFeature(featureId, methods, List.of(evidence)));
    }

    private static ResolutionOutcome error(String featureId, Throwable error) {
        String message = error.getMessage();
        return ResolutionOutcome.failed(
                featureId,
                ResolutionStatus.ERROR,
                error.getClass().getSimpleName()
                        + (message == null ? "" : ": " + message));
    }
}
