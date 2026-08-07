package com.sixmen.backend.integration.notion.client;

import java.util.Objects;

/** Notion token 교환이 실패했음을 민감정보 없는 메시지와 구조화된 원인으로 전달한다. */
public class NotionTokenExchangeException extends RuntimeException {

    private static final String SAFE_MESSAGE = "Notion token 교환에 실패했습니다.";

    private final NotionTokenExchangeFailure failure;

    /** 공급자 code를 메시지에 합치지 않고 실패 분류 정보만 별도 필드로 보존한다. */
    public NotionTokenExchangeException(NotionTokenExchangeFailure failure) {
        super(SAFE_MESSAGE);
        this.failure = Objects.requireNonNull(failure, "failure");
    }

    /** 하위 예외는 디버깅을 위해 보존하되 해당 메시지를 외부 예외 메시지로 복사하지 않는다. */
    public NotionTokenExchangeException(NotionTokenExchangeFailure failure, Throwable cause) {
        super(SAFE_MESSAGE, cause);
        this.failure = Objects.requireNonNull(failure, "failure");
    }

    /** 상위 계층이 HTTP 상태나 공급자 code를 문자열 파싱 없이 분류할 수 있도록 반환한다. */
    public NotionTokenExchangeFailure failure() {
        return failure;
    }
}
