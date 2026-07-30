package com.sixmen.backend.workspace.exception;

public class WorkspaceMembershipException extends RuntimeException {

    public enum Reason {
        NOT_CANDIDATE,
        ALREADY_MEMBER,
        WORKSPACE_ENDED
    }

    private final Reason reason;

    public WorkspaceMembershipException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
