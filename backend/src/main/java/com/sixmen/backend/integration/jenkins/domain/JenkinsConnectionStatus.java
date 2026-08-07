package com.sixmen.backend.integration.jenkins.domain;

/**
 * Jenkins 연동 상태.
 *
 * <ul>
 *   <li>{@code PENDING_PLUGIN} — 연동은 저장됐으나 Notification 플러그인 설치가 완료되지 않음</li>
 *   <li>{@code ACTIVE} — 플러그인 설치·Credential 등록 완료, Webhook 수신 가능</li>
 * </ul>
 *
 * <p><b>실패 상태를 두지 않는다.</b> 연동 중 어느 단계가 실패하든 {@code JenkinsApiException}이
 * 던져져 트랜잭션이 롤백되므로 레코드 자체가 남지 않는다. 실패를 표현할 행이 존재할 수 없으니,
 * 값을 두면 호출부가 영원히 도달하지 않는 상태를 분기하게 된다.
 */
public enum JenkinsConnectionStatus {
    PENDING_PLUGIN,
    ACTIVE
}
