package com.sixmen.backend.integration.notion.document.domain;

/** Provider outcomes retained to decide whether a failed request may be retried or needs recovery. */
public enum NotionDocumentFailureCode {
    BAD_REQUEST,
    AUTHENTICATION_REQUIRED,
    ACCESS_DENIED,
    RESOURCE_NOT_FOUND,
    RATE_LIMITED,
    PROVIDER_UNAVAILABLE,
    NETWORK_ERROR,
    INVALID_RESPONSE,
    UNKNOWN_PROVIDER_ERROR
}
