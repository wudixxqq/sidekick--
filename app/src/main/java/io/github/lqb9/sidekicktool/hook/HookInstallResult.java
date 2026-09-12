package io.github.lqb9.sidekicktool.hook;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class HookInstallResult {
    private final String featureId;
    private final int expectedHookCount;
    private final List<String> installedDescriptors;
    private final String error;

    HookInstallResult(
            String featureId,
            int expectedHookCount,
            List<String> installedDescriptors,
            String error) {
        this.featureId = featureId;
        this.expectedHookCount = expectedHookCount;
        this.installedDescriptors = Collections.unmodifiableList(
                new ArrayList<>(installedDescriptors));
        this.error = error;
    }

    boolean successful() {
        return error == null && installedDescriptors.size() == expectedHookCount;
    }

    String featureId() {
        return featureId;
    }

    int expectedHookCount() {
        return expectedHookCount;
    }

    int actualHookCount() {
        return installedDescriptors.size();
    }

    List<String> installedDescriptors() {
        return installedDescriptors;
    }

    String error() {
        return error;
    }
}
