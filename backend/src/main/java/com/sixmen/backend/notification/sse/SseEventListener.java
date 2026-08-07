package com.sixmen.backend.notification.sse;

import com.sixmen.backend.notification.event.WorkspaceEvent;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 이벤트 버스로 발행된 {@link WorkspaceEvent}를 해당 워크스페이스의 열린 SSE 연결로 전달한다.
 *
 * <p>구체 이벤트 타입을 모른다 — 공통 봉투 {@code { type, workspaceId, occurredAt, data }}로 감싸
 * 그대로 보낸다. 특정 emitter로 send가 실패하면 <b>그 emitter만</b> 제거하고 나머지에는 계속 전달한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SseEventListener {

    private final SseEmitterRegistry registry;

    @EventListener
    public void on(WorkspaceEvent event) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("type", event.type());
        envelope.put("workspaceId", event.workspaceId());
        envelope.put("occurredAt", event.occurredAt().toString());
        envelope.put("data", event.data());

        List<SseEmitter> targets = registry.emitters(event.workspaceId());
        // Why: 구독자가 0명이면 아래 루프가 그냥 안 돌고 끝난다. 그 경우와 "발행 자체가
        // 안 됐다"를 로그로 구분할 수 없어, 알림이 안 온다는 제보를 추적하지 못했다.
        log.info("SSE 발행: type={}, workspaceId={}, 구독자={}",
                event.type(), event.workspaceId(), targets.size());

        int failed = 0;
        for (SseEmitter emitter : targets) {
            try {
                emitter.send(SseEmitter.event()
                        .name(event.type())
                        .data(envelope, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                // 끊긴/완료된 emitter. 이것만 제거하고 다른 구독자에는 계속 보낸다.
                failed++;
                registry.remove(event.workspaceId(), emitter);
            }
        }
        if (failed > 0) {
            log.info("SSE 전송 실패로 연결 제거: type={}, workspaceId={}, 제거={}/{}",
                    event.type(), event.workspaceId(), failed, targets.size());
        }
    }
}
