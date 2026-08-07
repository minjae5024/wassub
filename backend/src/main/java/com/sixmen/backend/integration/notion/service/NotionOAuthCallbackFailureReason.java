package com.sixmen.backend.integration.notion.service;

/** 프런트엔드에 노출할 수 있도록 사전에 제한한 OAuth callback 실패 분류다. */
public enum NotionOAuthCallbackFailureReason {
    ACCESS_DENIED,
    STATE_INVALID,
    TOKEN_EXCHANGE_FAILED,
    CONNECTION_SAVE_FAILED
}
