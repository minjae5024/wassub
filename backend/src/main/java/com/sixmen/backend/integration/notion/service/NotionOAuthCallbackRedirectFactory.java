package com.sixmen.backend.integration.notion.service;

import com.sixmen.backend.integration.notion.config.NotionOAuthProperties;
import java.net.URI;
import java.util.Objects;
import java.util.Set;
import org.springframework.web.util.UriComponentsBuilder;

/** 허용된 프런트 내부 경로에 callback 결과만 추가한 redirect URI를 생성한다. */
public final class NotionOAuthCallbackRedirectFactory {

    private final URI frontendBaseUri;
    private final Set<String> allowedReturnPaths;

    public NotionOAuthCallbackRedirectFactory(NotionOAuthProperties properties) {
        Objects.requireNonNull(properties, "properties는 필수입니다.");
        this.frontendBaseUri = properties.frontendBaseUri();
        this.allowedReturnPaths = properties.allowedReturnPaths();
    }

    /** 성공 상태 외에 token이나 provider 응답을 쿼리에 포함하지 않는다. */
    public URI success(String returnPath) {
        return base(returnPath)
                .queryParam("notion", "connected")
                .build(true)
                .toUri();
    }

    /** 외부 오류 원문 대신 고정 enum 값만 실패 사유로 전달한다. */
    public URI failure(String returnPath, NotionOAuthCallbackFailureReason reason) {
        Objects.requireNonNull(reason, "reason은 필수입니다.");
        return base(returnPath)
                .queryParam("notion", "failed")
                .queryParam("reason", reason.name())
                .build(true)
                .toUri();
    }

    /** Attempt가 변조되더라도 설정의 정확한 허용 경로 밖으로 이동하지 못하게 다시 검증한다. */
    private UriComponentsBuilder base(String returnPath) {
        if (!allowedReturnPaths.contains(returnPath)) {
            throw new IllegalArgumentException("허용되지 않은 OAuth returnPath입니다.");
        }
        return UriComponentsBuilder.fromUri(frontendBaseUri).path(returnPath);
    }
}
