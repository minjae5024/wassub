package com.sixmen.backend.integration.jenkins.client;

/**
 * 연동 setup 실행 결과. {@code jenkins-plugins.groovy}(1단계)와 {@code jenkins-setup.groovy}(2단계)의
 * 결과를 합친 것이다.
 *
 * @param pluginActive      Notification 플러그인이 활성 상태인지. 동적 설치 직후에는 false일 수 있다
 * @param pluginAction      {@code already-installed} | {@code installed}
 * @param credentialAction  {@code created} | {@code updated}
 */
public record JenkinsSetupResult(boolean pluginActive, String pluginAction, String credentialAction) {
}
