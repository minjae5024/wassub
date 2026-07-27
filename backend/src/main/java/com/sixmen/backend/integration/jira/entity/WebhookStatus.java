package com.sixmen.backend.integration.jira.entity;

/**
 * 동적 웹훅의 등록 상태.
 *
 * <p>웹훅이 죽어도 대시보드는 폴백 폴링으로 계속 동작한다. 이 상태는 "실시간성이 살아 있는가"를
 * 나타낼 뿐 장애가 아니다.
 */
public enum WebhookStatus {

    /** 등록됨. 이벤트를 받는 중. */
    ACTIVE,

    /** 등록 실패. 폴링으로만 동작한다. */
    FAILED,

    /** 30일 만료로 끊김. 갱신 스케줄러가 재등록을 시도한다. */
    EXPIRED
}
