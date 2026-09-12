package io.github.lqb9.sidekicktool.resolver;

import java.util.List;

public interface FeatureResolver {
    String id();

    List<ResolvedFeature> discover(DiscoveryContext context);

    boolean validate(ResolvedFeature feature, ClassLoader classLoader);
}
