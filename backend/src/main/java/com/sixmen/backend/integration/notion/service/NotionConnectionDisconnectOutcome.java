package com.sixmen.backend.integration.notion.service;

/** 연결 해제 요청이 실제 삭제를 수행했는지 멱등적으로 이미 완료됐는지 구분한다. */
public enum NotionConnectionDisconnectOutcome {
    DISCONNECTED,
    ALREADY_DISCONNECTED
}
