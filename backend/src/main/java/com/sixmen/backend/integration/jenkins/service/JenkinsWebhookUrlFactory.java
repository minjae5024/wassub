package com.sixmen.backend.integration.jenkins.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Jenkins가 호출할 빌드 이벤트 수신 URL을 조립한다.
 *
 * <p>연동({@link JenkinsConnectionService#connect})과 주입({@link JenkinsJobInjectionService#inject})
 * 양쪽에서 같은 URL이 필요하다. 두 곳에서 각자 조립하면 경로가 어긋나도 컴파일은 통과하고
 * 웹훅만 조용히 안 오므로 한 곳에 모은다.
 *
 * <p>base URL은 <b>프런트엔드 주소가 아니라 Jenkins가 도달할 수 있는 이 서버의 주소</b>다.
 * 요청에서 유도하지 않고 설정으로 받는 이유는, 관리자가 우리에게 접속한 경로와 Jenkins가
 * 우리에게 도달하는 경로가 다를 수 있기 때문이다. 값이 비면 조용히 넘어가지 않고 즉시 실패한다.
 */
@Component
public class JenkinsWebhookUrlFactory {

    private static final String WEBHOOK_PATH_FORMAT = "/api/workspaces/%d/jenkins/webhook/%s";

    private final String publicBaseUrl;

    public JenkinsWebhookUrlFactory(
            @Value("${app.integration.jenkins.webhook.public-base-url:}") String publicBaseUrl) {
        this.publicBaseUrl = publicBaseUrl;
    }

    /**
     * 수신 URL 전체를 만든다. 이 값이 Jenkins Credential에 담긴다.
     *
     * @param workspaceId   워크스페이스 ID
     * @param webhookSecret <b>평문</b> 검증 토큰. Jenkins가 이 URL로 호출해야 하므로 암호문을 넣으면 안 된다
     * @throws IllegalStateException base URL이 설정되지 않은 경우
     */
    public String create(Long workspaceId, String webhookSecret) {
        if (publicBaseUrl == null || publicBaseUrl.isBlank()) {
            throw new IllegalStateException(
                    "app.integration.jenkins.webhook.public-base-url이 설정되지 않았습니다.");
        }
        return stripTrailingSlash(publicBaseUrl)
                + WEBHOOK_PATH_FORMAT.formatted(workspaceId, webhookSecret);
    }

    /** 우리 서버의 설정값이므로 검증 없이 슬래시만 정리한다. */
    private String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
