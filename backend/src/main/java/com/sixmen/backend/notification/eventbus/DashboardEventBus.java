package com.sixmen.backend.notification.eventbus;

import com.sixmen.backend.notification.event.WorkspaceEvent;

/**
 * 웹훅 발행자와 SSE 구독 인프라 사이의 매개. 발행자는 {@link #publish}만 알고 SSE를 모른다.
 *
 * <p>현재 구현은 {@link SpringDashboardEventBus}(단일 JVM 내 {@code ApplicationEvent}). 다중
 * 인스턴스 전환 시 {@code RedisDashboardEventBus}로 구현체만 교체한다(ADR-0009).
 */
public interface DashboardEventBus {

    void publish(WorkspaceEvent event);
}
