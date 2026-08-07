package com.sixmen.backend.workspace.exception;

import java.util.Objects;

/**
 * 워크스페이스 도구 호출 컨텍스트를 만들 수 없을 때 발생한다.
 *
 * <p>provider에 중립적이다 — GitLab 전용
 * {@code GitLabDashboardAccessException}과 달리 Jira/Notion/Mattermost도 같은 이유 집합을 쓴다.
 */
public final class ToolContextException extends RuntimeException {

    private static final String SAFE_MESSAGE = "Workspace tool context is unavailable.";

    private final Reason reason;

    public ToolContextException(Reason reason) {
        super(SAFE_MESSAGE);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public ToolContextException(Reason reason, Throwable cause) {
        super(SAFE_MESSAGE, cause);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        WORKSPACE_NOT_FOUND,
        NOT_MEMBER,
        /** 워크스페이스 공용 자격증명을 등록·해제하는 조작은 OWNER만 할 수 있다. */
        NOT_OWNER,
        /** 이 워크스페이스에 해당 도구 연결이 없다. */
        TOOL_NOT_CONNECTED,
        /** 연결에 토큰이 없다 — 팀장이 연동을 마치지 않았다. */
        TOKEN_MISSING,
        /** 저장된 토큰이 만료됐다 — OWNER의 재발급 필요. */
        TOKEN_EXPIRED,
        /** 토큰 복호화 실패 등 — 재연동 필요. */
        REAUTH_REQUIRED
    }
}
