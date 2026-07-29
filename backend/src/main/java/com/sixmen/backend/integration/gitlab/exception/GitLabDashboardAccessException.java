package com.sixmen.backend.integration.gitlab.exception;

import java.util.Objects;

public final class GitLabDashboardAccessException extends RuntimeException {

    private static final String SAFE_MESSAGE = "GitLab dashboard access failed.";

    private final Reason reason;

    public GitLabDashboardAccessException(Reason reason) {
        super(SAFE_MESSAGE);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public GitLabDashboardAccessException(Reason reason, Throwable cause) {
        super(SAFE_MESSAGE, cause);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        WORKSPACE_NOT_FOUND,
        NOT_MEMBER,
        GITLAB_NOT_CONNECTED,
        REAUTH_REQUIRED,
        /** 워크스페이스 PAT가 만료됨 — OWNER의 rotate 필요. REAUTH_REQUIRED(토큰 복호화·조회 실패)와 구분한다. */
        ACCESS_TOKEN_EXPIRED,
        /** PAT rotate는 OWNER만 가능하다. */
        NOT_OWNER
    }
}
