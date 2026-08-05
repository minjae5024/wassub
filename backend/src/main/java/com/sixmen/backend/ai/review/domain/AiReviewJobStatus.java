package com.sixmen.backend.ai.review.domain;

/**
 * AI 리뷰 작업의 수명주기.
 *
 * <p>{@code SUPERSEDED}/{@code CANCELLED}는 2단계에서 추가한다 — 전이 트리거(새 headSha 감지,
 * MR close)가 아직 없다.
 */
public enum AiReviewJobStatus {
    /** 생성됨. FastAPI 전달 전. */
    PENDING_DELIVERY,
    /** FastAPI가 202로 접수했다. */
    SUBMITTED,
    /** callback 수신. GitLab note 작성 전. */
    RESULT_RECEIVED,
    /** GitLab note 작성까지 완료. */
    COMPLETED,
    /** 리뷰할 파일이 없었다. note를 쓰지 않고 종료. */
    SKIPPED,
    /** 영구 오류. */
    FAILED
}
