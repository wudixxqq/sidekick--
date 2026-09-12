package io.github.lqb9.sidekicktool.resolver;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.BatchFindMethodUsingStrings;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.MethodDataList;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class DiscoveryContext {
    private final DexKitBridge bridge;
    private final Map<String, MethodDataList> batchResults;
    private final String batchFailure;
    private final Map<String, List<MethodData>> fallbackResults = new LinkedHashMap<>();

    DiscoveryContext(DexKitBridge bridge) {
        this.bridge = bridge;
        Map<String, MethodDataList> results;
        String failure = null;
        try {
            results = bridge.batchFindMethodUsingStrings(
                    BatchFindMethodUsingStrings.create().groups(
                            FeatureCatalog.semanticGroups(),
                            StringMatchType.Equals,
                            false));
        } catch (RuntimeException | LinkageError error) {
            results = Collections.emptyMap();
            failure = error.getClass().getSimpleName() + ": " + safeMessage(error);
        }
        batchResults = results;
        batchFailure = failure;
    }

    public List<MethodData> anchored(String group) {
        MethodDataList batched = batchResults.get(group);
        if (batched != null && !batched.isEmpty()) {
            return new ArrayList<>(batched);
        }
        List<MethodData> cached = fallbackResults.get(group);
        if (cached != null) {
            return cached;
        }
        Collection<String> strings = FeatureCatalog.semanticGroups().get(group);
        if (strings == null) {
            return List.of();
        }
        MethodMatcher matcher = MethodMatcher.create()
                .usingStrings(strings, StringMatchType.Equals, false);
        List<MethodData> found = new ArrayList<>(
                bridge.findMethod(FindMethod.create().matcher(matcher)));
        fallbackResults.put(group, found);
        return found;
    }

    /** Run a structural DexKit query when string seeds are missing or channel-specific. */
    public List<MethodData> methodsMatching(MethodMatcher matcher) {
        return new ArrayList<>(bridge.findMethod(
                FindMethod.create().matcher(matcher)));
    }

    public List<MethodData> methodsInClass(String className) {
        return new ArrayList<>(bridge.findMethod(
                FindMethod.create().matcher(
                        MethodMatcher.create().declaredClass(className))));
    }

    public List<MethodData> filterUsingNumbers(
            Collection<MethodData> methods,
            Collection<Number> numbers) {
        if (methods.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(bridge.findMethod(
                FindMethod.create()
                        .searchInMethod(methods)
                        .matcher(MethodMatcher.create().usingNumbers(numbers))));
    }

    public String batchFailure() {
        return batchFailure;
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null ? "no detail" : message;
    }
}
