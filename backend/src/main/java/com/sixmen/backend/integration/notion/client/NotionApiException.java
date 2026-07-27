package com.sixmen.backend.integration.notion.client;

import java.util.Objects;

/** Notion API 실패를 provider 원문 없이 안전한 고정 메시지와 분류로 전달한다. */
public final class NotionApiException extends RuntimeException {

    private static final String SAFE_MESSAGE = "Notion API 호출에 실패했습니다.";

    private final NotionApiFailure failure;

    /** provider 응답과 분리된 실패 분류만 보관해 상위 계층이 안전하게 처리하도록 한다. */
    public NotionApiException(NotionApiFailure failure) {
        super(SAFE_MESSAGE);
        this.failure = Objects.requireNonNull(failure, "failure");
    }

    /** 원인은 디버깅 체인에만 보존하고 외부 메시지에는 복사하지 않는다. */
    public NotionApiException(NotionApiFailure failure, Throwable cause) {
        super(SAFE_MESSAGE, cause);
        this.failure = Objects.requireNonNull(failure, "failure");
    }

    /** 상위 계층이 문자열 파싱 없이 안전한 실패 정책을 선택하도록 반환한다. */
    public NotionApiFailure failure() {
        return failure;
    }
}
