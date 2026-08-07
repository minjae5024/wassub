package com.sixmen.backend.notification.eventbus;

import com.sixmen.backend.notification.event.WorkspaceEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 단일 JVM 내 {@code ApplicationEvent} 기반 이벤트 버스(ADR-0009). 의존성 추가 없이 스프링 내장
 * 메커니즘만 쓴다. {@link WorkspaceEvent}를 그대로 발행하면 {@code @EventListener}가 받는다.
 */
@Component
@RequiredArgsConstructor
public class SpringDashboardEventBus implements DashboardEventBus {

    private final ApplicationEventPublisher publisher;

    @Override
    public void publish(WorkspaceEvent event) {
        publisher.publishEvent(event);
    }
}
