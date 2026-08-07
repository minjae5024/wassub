package com.sixmen.backend.ai.notice.domain;

/** AI 서버의 공지 분석 진행 상태. */
public enum NoticeAnalysisStatus {
    PENDING,
    SUCCESS,
    FAILED,
    /** Spring → FastAPI 호출 자체가 실패(타임아웃/커넥션 에러 등)해 GMS 분석이 시작되지도 못한 상태. */
    DISPATCH_FAILED
}
