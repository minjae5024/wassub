package com.sixmen.backend.integration.gitlab.exception;

import java.util.Objects;

public final class GitLabDashboardApiException extends RuntimeException {

    private static final String SAFE_MESSAGE = "GitLab dashboard API request failed.";

    private final Reason reason;

    public GitLabDashboardApiException(Reason reason) {
        super(SAFE_MESSAGE);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public GitLabDashboardApiException(Reason reason, Throwable cause) {
        super(SAFE_MESSAGE, cause);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        FORBIDDEN,
        NOT_FOUND,
        RATE_LIMITED,
        UNAVAILABLE,
        INVALID_RESPONSE
    }
}
