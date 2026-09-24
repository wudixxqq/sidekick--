package io.github.lqb9.sidekicktool.hook;

import android.net.wifi.ScanResult;
import android.net.wifi.WifiInfo;
import android.os.Build;
import android.os.SystemClock;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Locale;

import io.github.lqb9.sidekicktool.WifiProfile;

/**
 * Keeps a substituted {@link WifiInfo} and the scan list around it consistent with
 * what the framework actually reported.
 *
 * <p>{@code WifiInfo.Builder} can only set the SSID, the BSSID, the network id, the
 * RSSI, the security type and the subscription id. Everything else the platform puts
 * into a connected {@code WifiInfo} — the supplicant state, the link speeds, the
 * frequency, the IP address, the WiFi standard — comes back as a default, so a client
 * that looks past the name would see a network that is connected without a supplicant
 * state, without a link speed and with no address. No unmodified device produces that,
 * and it costs less to avoid than to explain.</p>
 *
 * <p>Every step is best-effort on purpose: reflection into platform internals is
 * subject to the hidden-API policy, so each field is copied in its own try/catch and
 * whatever fails is reported to the diagnostic panel rather than being repaired with a
 * guess. A partially copied object is still strictly better than a defaulted one, and
 * a failed step leaves the caller with exactly what it had before.</p>
 */
final class WifiInfoFidelity {

    /** Set by the builder or deliberately replaced, so they must never be copied back. */
    private static final List<String> KEPT_FROM_BUILDER = List.of(
            "mWifiSsid", "mBSSID", "mNetworkId", "mRssi");

    private static volatile List<Field> cachedFields;

    private WifiInfoFidelity() {
    }

    /**
     * Carries every remaining field of {@code original} over to {@code substituted}
     * and reports the outcome through {@link RuntimeTally#note}.
     *
     * @return the number of fields that were carried over
     */
    static int copyRemainingState(WifiInfo original, WifiInfo substituted, String mac) {
        int copied = 0;
        int refused = 0;
        for (Field field : wifiInfoFields()) {
            if (KEPT_FROM_BUILDER.contains(field.getName())
                    || field.getType().getName().endsWith("WifiSsid")) {
                continue;
            }
            int modifiers = field.getModifiers();
            if (Modifier.isStatic(modifiers) || Modifier.isFinal(modifiers)) {
                continue;
            }
            if (copy(field, original, substituted)) {
                copied++;
            } else {
                refused++;
            }
        }
        Field macHolder = macField();
        if (macHolder != null && set(macHolder, substituted, mac)) {
            copied++;
        } else if (mac != null) {
            refused++;
        }
        RuntimeTally.note(
                WifiIdentityHook.NOTE_FIELDS,
                "已保留 " + copied + " 项" + (refused == 0 ? "" : "，受限 " + refused + " 项"));
        return copied;
    }

    /**
     * The platform's own SSID holder inside a {@code WifiInfo}, read reflectively so a
     * synthesized scan entry can share the exact object the connection reports.
     *
     * @return null when the field is absent or unreachable, which disables the
     *     corresponding scan-list repair rather than producing a half-matched entry
     */
    static Object ssidOf(WifiInfo info) {
        if (info == null) {
            return null;
        }
        for (Field field : wifiInfoFields()) {
            if (!field.getType().getName().endsWith("WifiSsid")) {
                continue;
            }
            try {
                field.setAccessible(true);
                return field.get(info);
            } catch (RuntimeException | LinkageError | IllegalAccessException error) {
                return null;
            }
        }
        return null;
    }

    /**
     * Builds the scan entry the substituted connection implies.
     *
     * <p>Copied from an existing result where one is usable, so the fields this module
     * cannot reason about — channel width, centre frequencies, information elements —
     * stay plausible, and then overwritten with the values the connection itself
     * reports, so the scan list and the connection cannot disagree about one network.</p>
     *
     * @return null when no consistent entry can be produced
     */
    static ScanResult synthesizeScanResult(
            List<ScanResult> existing,
            WifiInfo connected,
            WifiProfile profile,
            Object ssid) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // ScanResult only became constructible through public API in Android 11;
            // below that the caller keeps the framework's own list untouched.
            return null;
        }
        if (ssid == null) {
            return null;
        }
        Field ssidHolder = ssidField(ScanResult.class);
        if (ssidHolder == null) {
            return null;
        }
        ScanResult template = template(existing);
        ScanResult entry = template == null ? new ScanResult() : new ScanResult(template);
        if (!set(ssidHolder, entry, ssid)) {
            // An entry whose SSID field and SSID holder disagree would be a worse
            // contradiction than the missing entry this call exists to repair.
            return null;
        }
        entry.SSID = profile.ssid();
        entry.BSSID = profile.bssid();
        entry.capabilities = template != null && template.capabilities != null
                ? template.capabilities
                : "[WPA2-PSK-CCMP][ESS]";
        int frequency = connected == null ? 0 : connected.getFrequency();
        entry.frequency = frequency > 0
                ? frequency
                : template != null && template.frequency > 0 ? template.frequency : 2437;
        int level = connected == null ? 0 : connected.getRssi();
        entry.level = level != 0
                ? level
                : template != null && template.level != 0 ? template.level : -55;
        entry.timestamp = SystemClock.elapsedRealtime() * 1000L;
        return entry;
    }

    private static ScanResult template(List<ScanResult> existing) {
        if (existing == null) {
            return null;
        }
        for (ScanResult candidate : existing) {
            if (candidate != null && candidate.frequency > 0 && candidate.level != 0) {
                return candidate;
            }
        }
        return null;
    }

    private static List<Field> wifiInfoFields() {
        List<Field> cached = cachedFields;
        if (cached == null) {
            cached = List.of(WifiInfo.class.getDeclaredFields());
            cachedFields = cached;
        }
        return cached;
    }

    /**
     * The MAC holder is found by type and name fragment rather than by a hard-coded
     * name: it has appeared as both {@code mMacAddress} and {@code mMacAddresses} on
     * different platform branches. A miss costs only the substituted MAC inside the
     * object, since the getter hook covers the public path either way.
     */
    private static Field macField() {
        for (Field candidate : wifiInfoFields()) {
            if (candidate.getType() == String.class
                    && candidate.getName().toLowerCase(Locale.ROOT).contains("mac")) {
                return candidate;
            }
        }
        return null;
    }

    /** The SSID holder of a scan result, found by type so its name can change. */
    private static Field ssidField(Class<?> type) {
        for (Field candidate : type.getDeclaredFields()) {
            if (candidate.getType().getName().endsWith("WifiSsid")) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean copy(Field field, Object source, Object target) {
        try {
            field.setAccessible(true);
            return set(field, target, field.get(source));
        } catch (RuntimeException | LinkageError | IllegalAccessException error) {
            return false;
        }
    }

    private static boolean set(Field field, Object target, Object value) {
        if (value == null) {
            return false;
        }
        try {
            field.setAccessible(true);
            field.set(target, value);
            return true;
        } catch (RuntimeException | LinkageError | IllegalAccessException error) {
            return false;
        }
    }
}
