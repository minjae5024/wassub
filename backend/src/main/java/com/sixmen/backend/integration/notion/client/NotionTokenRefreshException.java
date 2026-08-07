package com.sixmen.backend.integration.notion.client;

import java.util.Objects;

/** Notion token 갱신 실패를 민감정보 없는 메시지와 구조화된 분류로 전달한다. */
public class NotionTokenRefreshException extends RuntimeException {

    private static final String SAFE_MESSAGE = "Notion token 갱신에 실패했습니다.";

    private final NotionTokenRefreshFailure failure;

    /** provider 오류 code나 token을 메시지에 합치지 않고 실패 분류만 보존한다. */
    public NotionTokenRefreshException(NotionTokenRefreshFailure failure) {
        super(SAFE_MESSAGE);
        this.failure = Objects.requireNonNull(failure, "failure");
    }

    /** 내부 원인은 진단용으로 보존하되 해당 메시지를 외부 예외 메시지로 복사하지 않는다. */
    public NotionTokenRefreshException(NotionTokenRefreshFailure failure, Throwable cause) {
        super(SAFE_MESSAGE, cause);
        this.failure = Objects.requireNonNull(failure, "failure");
    }

    /** 상위 Service가 문자열 파싱 없이 재인증과 일시 실패를 구분하도록 반환한다. */
    public NotionTokenRefreshFailure failure() {
        return failure;
    }
}
