package io.github.lqb9.sidekicktool.resolver;

public final class ResolutionOutcome {
    private final String featureId;
    private final ResolutionStatus status;
    private final ResolvedFeature feature;
    private final int candidateCount;
    private final String detail;

    private ResolutionOutcome(
            String featureId,
            ResolutionStatus status,
            ResolvedFeature feature,
            int candidateCount,
            String detail) {
        this.featureId = featureId;
        this.status = status;
        this.feature = feature;
        this.candidateCount = candidateCount;
        this.detail = detail;
    }

    public static ResolutionOutcome resolved(
            String featureId,
            ResolutionStatus source,
            ResolvedFeature feature) {
        return new ResolutionOutcome(
                featureId,
                source,
                feature,
                1,
                String.join("; ", feature.evidence()));
    }

    public static ResolutionOutcome failed(
            String featureId,
            ResolutionStatus status,
            String detail) {
        return failed(featureId, status, 0, detail);
    }

    public static ResolutionOutcome failed(
            String featureId,
            ResolutionStatus status,
            int candidateCount,
            String detail) {
        return new ResolutionOutcome(featureId, status, null, candidateCount, detail);
    }

    public boolean isResolved() {
        return feature != null;
    }

    public String featureId() {
        return featureId;
    }

    public ResolutionStatus status() {
        return status;
    }

    public ResolvedFeature feature() {
        return feature;
    }

    public int candidateCount() {
        return candidateCount;
    }

    public String detail() {
        return detail;
    }
}
