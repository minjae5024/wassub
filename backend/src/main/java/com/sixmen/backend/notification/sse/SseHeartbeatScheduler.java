package com.sixmen.backend.notification.sse;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 주기적 하트비트로 끊긴 연결을 정리한다.
 *
 * <p>브라우저를 그냥 닫거나 네트워크가 끊기면 {@code onCompletion}/{@code onError}가 항상 오는 건
 * 아니다. 빈 comment를 주기적으로 보내면 끊긴 연결은 send 시 {@code IOException}으로 드러나므로,
 * 좀비 emitter가 레지스트리에 쌓이지 않는다.
 *
 * <p>{@code @EnableScheduling}은 {@code AsyncSchedulingConfig}에서 이미 활성화돼 있다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SseHeartbeatScheduler {

    private final SseEmitterRegistry registry;

    @Scheduled(fixedRateString = "${app.notification.sse.heartbeat-interval-ms:25000}")
    public void heartbeat() {
        for (Map.Entry<Long, List<SseEmitter>> entry : registry.all().entrySet()) {
            Long workspaceId = entry.getKey();
            for (SseEmitter emitter : entry.getValue()) {
                try {
                    emitter.send(SseEmitter.event().comment("hb"));
                } catch (IOException | IllegalStateException e) {
                    registry.remove(workspaceId, emitter);
                }
            }
        }
    }
}
