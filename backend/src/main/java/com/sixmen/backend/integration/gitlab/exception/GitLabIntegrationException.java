package com.sixmen.backend.integration.gitlab.exception;

public class GitLabIntegrationException extends RuntimeException {
    public GitLabIntegrationException(String message) { super(message); }
    public GitLabIntegrationException(String message, Throwable cause) { super(message, cause); }
}
