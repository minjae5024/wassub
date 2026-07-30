package com.sixmen.backend.integration.notion.client;

import java.util.Objects;

/** revoke 실패를 민감정보 없는 메시지와 구조화된 분류로 전달한다. */
public final class NotionTokenRevokeException extends RuntimeException {

    private static final String SAFE_MESSAGE = "Notion token revoke에 실패했습니다.";

    private final NotionTokenRevokeFailure failure;

    /** provider 응답과 네트워크 원인은 로그 전파를 막기 위해 보존하지 않는다. */
    public NotionTokenRevokeException(NotionTokenRevokeFailure failure) {
        super(SAFE_MESSAGE);
        this.failure = Objects.requireNonNull(failure, "failure");
    }

    /** 상위 계층이 문자열 파싱 없이 실패 정책을 결정하도록 분류를 반환한다. */
    public NotionTokenRevokeFailure failure() {
        return failure;
    }
}
