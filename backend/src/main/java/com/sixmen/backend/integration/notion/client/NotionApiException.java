package com.sixmen.backend.integration.notion.client;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/** Notion API 실패를 provider 원문 없이 안전한 고정 메시지와 분류로 전달한다. */
public final class NotionApiException extends RuntimeException {

    private static final String SAFE_MESSAGE = "Notion API 호출에 실패했습니다.";

    private final NotionApiFailure failure;
    private final Duration retryAfter;

    /** provider 응답과 분리된 실패 분류만 보관해 상위 계층이 안전하게 처리하도록 한다. */
    public NotionApiException(NotionApiFailure failure) {
        this(failure, null, null);
    }

    /** 원인은 디버깅 체인에만 보존하고 외부 메시지에는 복사하지 않는다. */
    public NotionApiException(NotionApiFailure failure, Throwable cause) {
        this(failure, cause, null);
    }

    /** provider rate-limit 응답의 검증된 대기 시간만 복구 경계에 전달한다. */
    public NotionApiException(NotionApiFailure failure, Duration retryAfter) {
        this(failure, null, retryAfter);
    }

    private NotionApiException(NotionApiFailure failure, Throwable cause, Duration retryAfter) {
        super(SAFE_MESSAGE, cause);
        this.failure = Objects.requireNonNull(failure, "failure");
        this.retryAfter = retryAfter;
    }

    /** 상위 계층이 문자열 파싱 없이 안전한 실패 정책을 선택하도록 반환한다. */
    public NotionApiFailure failure() {
        return failure;
    }

    /** provider body를 보존하지 않고 검증된 Retry-After 메타데이터만 선택적으로 제공한다. */
    public Optional<Duration> retryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
