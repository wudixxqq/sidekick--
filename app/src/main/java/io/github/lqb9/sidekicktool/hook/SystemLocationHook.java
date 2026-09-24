package io.github.lqb9.sidekicktool.hook;

import android.content.SharedPreferences;
import android.location.Location;
import android.os.SystemClock;

import java.util.LinkedHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.lqb9.sidekicktool.FeaturePreferences;
import io.github.lqb9.sidekicktool.LocationProfile;
import io.github.lqb9.sidekicktool.resolver.FeatureCatalog;
import io.github.lqb9.sidekicktool.resolver.ResolvedFeature;

final class SystemLocationHook {
    private SystemLocationHook() {
    }

    static HookInstallResult install(
            XposedModule module,
            ResolvedFeature feature,
            ClassLoader classLoader,
            SharedPreferences preferences) {
        XposedInterface.Hooker lastKnown = chain -> {
            Object original = chain.proceed();
            LocationProfile profile = activeProfile(preferences);
            if (profile == null) {
                return original;
            }
            Object providerArg = chain.getArg(0);
            String provider = providerArg instanceof String && !((String) providerArg).isBlank()
                    ? (String) providerArg : "gps";
            Location replacement = new Location(provider);
            replacement.setLatitude(profile.latitude());
            replacement.setLongitude(profile.longitude());
            replacement.setAccuracy(100.0f);
            replacement.setTime(System.currentTimeMillis());
            replacement.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            RuntimeTally.sample(
                    FeatureCatalog.SYSTEM_LOCATION,
                    DiagnosticPanel.coordinates(profile.latitude(), profile.longitude()));
            return replacement;
        };
        XposedInterface.Hooker latitude = chain -> {
            LocationProfile profile = activeProfile(preferences);
            if (profile == null) {
                return chain.proceed();
            }
            RuntimeTally.hit(FeatureCatalog.SYSTEM_LOCATION);
            return profile.latitude();
        };
        XposedInterface.Hooker longitude = chain -> {
            LocationProfile profile = activeProfile(preferences);
            if (profile == null) {
                return chain.proceed();
            }
            RuntimeTally.hit(FeatureCatalog.SYSTEM_LOCATION);
            return profile.longitude();
        };
        LinkedHashMap<String, XposedInterface.Hooker> hookers = new LinkedHashMap<>();
        hookers.put("last_known", lastKnown);
        hookers.put("latitude", latitude);
        hookers.put("longitude", longitude);
        return HookTransaction.install(module, feature, classLoader, hookers);
    }

    private static LocationProfile activeProfile(SharedPreferences preferences) {
        if (!PreferenceChecks.enabled(
                preferences, FeaturePreferences.KEY_LOCATION_SPOOF)) {
            return null;
        }
        return LocationProfile.read(preferences);
    }
}
