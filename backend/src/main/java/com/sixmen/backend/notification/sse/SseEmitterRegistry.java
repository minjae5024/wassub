package com.sixmen.backend.notification.sse;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 워크스페이스별 열린 SSE 연결 저장소. 연결 키는 <b>위젯이 아니라 {@code workspaceId}</b>다 —
 * 한 연결에 그 워크스페이스의 모든 도구 이벤트가 {@code type}으로 구분돼 흐른다(ADR-0009).
 *
 * <p>단일 인스턴스 전제의 인메모리 구현. 다중화 시엔 이 레지스트리도 인스턴스 간 공유가 안 되므로
 * 이벤트 버스와 함께 재설계가 필요하다(decisions-later).
 */
@Component
public class SseEmitterRegistry {

    // 값이 CopyOnWriteArrayList라 순회 중 remove(발행/하트비트 실패 정리)가 안전하다.
    private final Map<Long, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public void register(Long workspaceId, SseEmitter emitter) {
        emitters.computeIfAbsent(workspaceId, key -> new CopyOnWriteArrayList<>()).add(emitter);
    }

    public void remove(Long workspaceId, SseEmitter emitter) {
        List<SseEmitter> list = emitters.get(workspaceId);
        if (list != null) {
            list.remove(emitter);
        }
    }

    /** 특정 워크스페이스로 전달할 emitter들. 없으면 빈 리스트. */
    public List<SseEmitter> emitters(Long workspaceId) {
        return emitters.getOrDefault(workspaceId, List.of());
    }

    /** 하트비트 스케줄러가 전체를 순회할 때 쓴다. */
    public Map<Long, List<SseEmitter>> all() {
        return emitters;
    }
}
