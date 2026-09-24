package io.github.lqb9.sidekicktool.hook;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Decides which component opens the target's own location picker.
 *
 * <p>The picker used to be a single hard-coded name. That is the fragile half of the
 * feature: the coordinates behind it keep working even if the screen is renamed, but a
 * renamed screen means the button stops opening anything, with no way for the user to
 * tell why.</p>
 *
 * <p>So the name is treated as a candidate list instead. The manifest of the process we
 * already live in is free to enumerate — it is our own package — and one of its
 * activities has to be the picker, so anything declared that also <em>reads</em> like a
 * picker is worth trying. Candidates are tried in order until one of them starts, which
 * also covers the case where the old name survives but stops being exported.</p>
 *
 * <p>The filter is deliberately narrow. A wrong guess opens an unrelated screen inside
 * the target, so a name only qualifies when it says both "location" and one of
 * share/pick/select/choose; anything looser would match half of the attendance module.</p>
 */
final class MapPicker {

    /**
     * The name the module was written against, and the one observed in the field. Kept
     * first because it costs nothing to try and is right far more often than not.
     */
    private static final String KNOWN =
            "com.tencent.wework.enterprise.attendance.controller.ShareLocationActivity";

    private static final List<String> PICKER_WORDS =
            List.of("share", "pick", "select", "choose");

    private MapPicker() {
    }

    /** Every component worth trying, best first. */
    static List<String> candidates(Context context) {
        return order(declaredActivities(context), KNOWN);
    }

    /**
     * The known name first, then the declared activities that look like a picker, in a
     * stable order so the attempts are reproducible.
     */
    static List<String> order(List<String> declared, String known) {
        List<String> ordered = new ArrayList<>();
        if (known != null && !known.isEmpty()) {
            ordered.add(known);
        }
        List<String> matched = new ArrayList<>();
        if (declared != null) {
            for (String name : declared) {
                if (name == null || name.isEmpty()
                        || ordered.contains(name) || matched.contains(name)) {
                    continue;
                }
                if (looksLikePicker(name)) {
                    matched.add(name);
                }
            }
        }
        Collections.sort(matched);
        ordered.addAll(matched);
        return List.copyOf(ordered);
    }

    /** Whether a fully qualified activity name reads like a location picker. */
    static boolean looksLikePicker(String className) {
        String simple = className.substring(className.lastIndexOf('.') + 1)
                .toLowerCase(Locale.ROOT);
        if (!simple.endsWith("activity") || !simple.contains("location")) {
            return false;
        }
        for (String word : PICKER_WORDS) {
            if (simple.contains(word)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    private static List<String> declaredActivities(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(
                    context.getPackageName(), PackageManager.GET_ACTIVITIES);
            if (info.activities == null) {
                return List.of();
            }
            List<String> names = new ArrayList<>(info.activities.length);
            for (android.content.pm.ActivityInfo activity : info.activities) {
                if (activity != null && activity.name != null) {
                    names.add(activity.name);
                }
            }
            return names;
        } catch (PackageManager.NameNotFoundException | RuntimeException | LinkageError error) {
            // Without the manifest listing the known name is all we have, which is
            // exactly what the module used before.
            return List.of();
        }
    }
}
