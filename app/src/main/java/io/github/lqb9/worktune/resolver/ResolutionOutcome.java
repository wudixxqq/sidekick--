package io.github.lqb9.worktune.resolver;

public final class ResolutionOutcome {
    private final String featureId;
    private final ResolutionStatus status;
    private final ResolvedMethod method;
    private final String detail;

    private ResolutionOutcome(
            String featureId,
            ResolutionStatus status,
            ResolvedMethod method,
            String detail) {
        this.featureId = featureId;
        this.status = status;
        this.method = method;
        this.detail = detail;
    }

    public static ResolutionOutcome resolved(
            String featureId,
            ResolutionStatus source,
            ResolvedMethod method) {
        return new ResolutionOutcome(featureId, source, method, method.descriptor());
    }

    public static ResolutionOutcome failed(
            String featureId,
            ResolutionStatus status,
            String detail) {
        return new ResolutionOutcome(featureId, status, null, detail);
    }

    public boolean isResolved() {
        return method != null;
    }

    public String featureId() {
        return featureId;
    }

    public ResolutionStatus status() {
        return status;
    }

    public ResolvedMethod method() {
        return method;
    }

    public String detail() {
        return detail;
    }
}
