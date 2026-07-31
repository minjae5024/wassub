package com.sixmen.backend.integration.jenkins.domain;

/**
 * Jenkins 연동 상태.
 *
 * <ul>
 *   <li>{@code PENDING_PLUGIN} — 연동은 저장됐으나 Notification 플러그인 설치가 완료되지 않음</li>
 *   <li>{@code ACTIVE} — 플러그인 설치·Credential 등록 완료, Webhook 수신 가능</li>
 *   <li>{@code FAILED} — 플러그인 설치 또는 Credential 등록 실패</li>
 * </ul>
 */
public enum JenkinsConnectionStatus {
    PENDING_PLUGIN,
    ACTIVE,
    FAILED
}
