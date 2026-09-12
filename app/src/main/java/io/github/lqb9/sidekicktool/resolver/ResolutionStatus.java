package io.github.lqb9.sidekicktool.resolver;

public enum ResolutionStatus {
    RESOLVED_FROM_PLATFORM,
    RESOLVED_FROM_CACHE,
    RESOLVED_FROM_SCAN,
    NOT_FOUND,
    AMBIGUOUS,
    ERROR
}
