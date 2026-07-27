package com.sixmen.backend.integration.notion.service;

/** 9단계 Client가 원래 요청 재시도 또는 사용자 재연결을 선택할 수 있는 갱신 결과다. */
public enum NotionTokenRefreshOutcome {
    REFRESHED,
    ALREADY_REFRESHED,
    REAUTH_REQUIRED
}
