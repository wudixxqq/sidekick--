package io.github.lqb9.sidekicktool;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The picked location, in the two shapes it travels in.
 *
 * <p>The Tencent H5 picker redirects to the module app's backurl with a query carrying
 * {@code name}, {@code latng} ("latitude,longitude"), {@code addr} and {@code city}. The
 * module app then has to hand the value to the hooked process, and the only channel that
 * reaches it is the framework's remote preferences, which store strings. Both directions
 * therefore use the same query format, which keeps one parser and one encoder here instead
 * of a bespoke serialisation on each side.</p>
 *
 * <p>Pure Java on purpose: the parser is the part that decides whether a callback becomes a
 * location at all, so it is covered by unit tests rather than by a device session.</p>
 */
public final class MapPickValue {
    public static final String PARAM_NAME = "name";
    public static final String PARAM_LATNG = "latng";
    public static final String PARAM_ADDR = "addr";
    public static final String PARAM_STAMP = "stamp";

    private MapPickValue() {
    }

    /**
     * Reads the picker callback query.
     *
     * @throws IllegalArgumentException when the query carries no usable coordinate
     */
    public static LocationProfile parseCallback(String query) {
        Map<String, String> params = parseQuery(query);
        String latng = params.get(PARAM_LATNG);
        if (latng == null || latng.isBlank()) {
            throw new IllegalArgumentException("回调里没有坐标");
        }
        int comma = latng.indexOf(',');
        if (comma <= 0 || comma == latng.length() - 1) {
            throw new IllegalArgumentException("坐标格式不对：" + latng);
        }
        return new LocationProfile(
                coordinate(latng.substring(0, comma).trim()),
                coordinate(latng.substring(comma + 1).trim()),
                params.get(PARAM_NAME),
                params.get(PARAM_ADDR));
    }

    /**
     * Whether the hooked process should open the module app's picker.
     *
     * <p>The hooked process cannot read this app's storage, so both halves of the decision —
     * did the user ask for it, and is there a key pair to use — have to be folded into the one
     * flag that travels through the remote preferences.</p>
     */
    public static boolean pickerReady(boolean requested, String key, String referer) {
        return requested
                && key != null && !key.isBlank()
                && referer != null && !referer.isBlank();
    }

    /** The string the module app leaves in the remote preferences for the hooked process. */
    public static String toRequest(LocationProfile profile, long stamp) {
        return PARAM_NAME + '=' + encode(profile.name())
                + '&' + PARAM_LATNG + '=' + profile.latitude() + ',' + profile.longitude()
                + '&' + PARAM_ADDR + '=' + encode(profile.address())
                + '&' + PARAM_STAMP + '=' + stamp;
    }

    /** @return null when the string is empty, truncated or otherwise unusable */
    public static Request parseRequest(String request) {
        if (request == null || request.isBlank()) {
            return null;
        }
        try {
            Map<String, String> params = parseQuery(request);
            String stamp = params.get(PARAM_STAMP);
            if (stamp == null) {
                return null;
            }
            return new Request(parseCallback(request), Long.parseLong(stamp.trim()));
        } catch (RuntimeException error) {
            return null;
        }
    }

    public record Request(LocationProfile profile, long stamp) {
    }

    private static double coordinate(String text) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("坐标不是数字：" + text, error);
        }
    }

    private static Map<String, String> parseQuery(String query) {
        Map<String, String> params = new LinkedHashMap<>();
        if (query == null) {
            return params;
        }
        String text = query.trim();
        if (text.startsWith("?")) {
            text = text.substring(1);
        }
        for (String pair : text.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int equals = pair.indexOf('=');
            String key = equals < 0 ? pair : pair.substring(0, equals);
            String value = equals < 0 ? "" : pair.substring(equals + 1);
            params.put(decode(key), decode(value));
        }
        return params;
    }

    /** Both directions are written and read by this class, so a literal + stays a literal +. */
    private static String encode(String text) {
        try {
            return URLEncoder.encode(text == null ? "" : text, "UTF-8");
        } catch (UnsupportedEncodingException impossible) {
            return "";
        }
    }

    private static String decode(String text) {
        try {
            return URLDecoder.decode(text, "UTF-8");
        } catch (RuntimeException | UnsupportedEncodingException malformed) {
            return text;
        }
    }
}
