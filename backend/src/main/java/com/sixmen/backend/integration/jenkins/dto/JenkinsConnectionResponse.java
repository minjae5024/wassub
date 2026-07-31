package com.sixmen.backend.integration.jenkins.dto;

import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnectionStatus;

/**
 * Jenkins 연동 상태 응답.
 *
 * <p><b>API Key와 webhook 수신 URL은 절대 포함하지 않는다.</b> 수신 URL에는 검증 토큰이 경로에
 * 들어 있어(ADR-0010 결정 1) 응답에 담으면 워크스페이스 멤버 전원에게 토큰이 노출된다.
 * 사용자가 Jenkins에서 필요한 값은 {@code jenkinsCredentialId} 하나이며, 그 Credential 안에
 * 토큰이 포함된 URL이 저장돼 있다.
 *
 * @param connected           연동 여부
 * @param connectionStatus    {@link JenkinsConnectionStatus} 문자열. 미연동 시 null
 * @param jenkinsUrl          Jenkins base URL. 미연동 시 null
 * @param jenkinsCredentialId Jenkins에 등록된 Credential ID. job 설정에서 이 ID를 고른다
 */
public record JenkinsConnectionResponse(
        boolean connected,
        String connectionStatus,
        String jenkinsUrl,
        String jenkinsCredentialId
) {

    public static JenkinsConnectionResponse from(JenkinsConnection connection) {
        return new JenkinsConnectionResponse(
                true,
                connection.getConnectionStatus().name(),
                connection.getJenkinsUrl(),
                connection.getJenkinsCredentialId()
        );
    }

    public static JenkinsConnectionResponse disconnected() {
        return new JenkinsConnectionResponse(false, null, null, null);
    }
}
