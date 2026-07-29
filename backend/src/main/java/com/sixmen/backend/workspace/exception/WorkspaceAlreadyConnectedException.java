package com.sixmen.backend.workspace.exception;

public class WorkspaceAlreadyConnectedException extends RuntimeException {
    public WorkspaceAlreadyConnectedException(String message) {
        super(message);
    }
}
