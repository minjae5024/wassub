package com.sixmen.backend.integration.jenkins.client;

/**
 * {@code jenkins-setup.groovy} 실행 결과.
 *
 * @param pluginActive      Notification 플러그인이 활성 상태인지. 동적 설치 직후에는 false일 수 있다
 * @param pluginAction      {@code already-installed} | {@code installed}
 * @param credentialAction  {@code created} | {@code updated}
 */
public record JenkinsSetupResult(boolean pluginActive, String pluginAction, String credentialAction) {
}
