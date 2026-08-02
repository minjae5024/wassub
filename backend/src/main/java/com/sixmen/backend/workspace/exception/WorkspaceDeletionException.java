package com.sixmen.backend.workspace.exception;

import java.util.Objects;

/**
 * 워크스페이스 삭제 및 회원 탈퇴 과정에서 발생하는 실패를 사유와 함께 전달한다.
 */
public final class WorkspaceDeletionException extends RuntimeException {

    private static final String SAFE_MESSAGE = "Workspace deletion failed.";

    private final Reason reason;

    public WorkspaceDeletionException(Reason reason) {
        super(SAFE_MESSAGE);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public WorkspaceDeletionException(Reason reason, Throwable cause) {
        super(SAFE_MESSAGE, cause);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        /** 삭제 대상 워크스페이스가 없다. */
        WORKSPACE_NOT_FOUND,
        /** 삭제는 OWNER만 가능하다. */
        NOT_OWNER,
        /**
         * GitLab 자원(PAT/웹훅) 정리에 실패했다.
         * Why: DB만 지우면 GitLab에 유효한 PAT가 방치되므로 삭제를 중단하고 재시도를 요구한다.
         */
        GITLAB_CLEANUP_FAILED,
        /** OWNER인 워크스페이스가 남아 있어 탈퇴할 수 없다. */
        OWNED_WORKSPACE_EXISTS
    }
}
