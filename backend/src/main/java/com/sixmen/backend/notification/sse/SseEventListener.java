package com.sixmen.backend.notification.sse;

import com.sixmen.backend.notification.event.WorkspaceEvent;
import java.io.IOException;
import java.util.LinkedHashMap;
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

        for (SseEmitter emitter : registry.emitters(event.workspaceId())) {
            try {
                emitter.send(SseEmitter.event()
                        .name(event.type())
                        .data(envelope, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                // 끊긴/완료된 emitter. 이것만 제거하고 다른 구독자에는 계속 보낸다.
                registry.remove(event.workspaceId(), emitter);
            }
        }
    }
}
