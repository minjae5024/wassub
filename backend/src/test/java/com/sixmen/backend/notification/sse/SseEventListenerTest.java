package com.sixmen.backend.notification.sse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.sixmen.backend.notification.event.JiraBoardUpdated;
import java.io.IOException;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 발행된 이벤트가 해당 워크스페이스의 emitter로만 전달되고, send 실패한 emitter만 정리되는지 고정한다.
 */
class SseEventListenerTest {

    private SseEmitterRegistry registry;
    private SseEventListener listener;

    @BeforeEach
    void setUp() {
        registry = new SseEmitterRegistry();
        listener = new SseEventListener(registry);
    }

    private static JiraBoardUpdated event(long workspaceId) {
        return new JiraBoardUpdated(workspaceId, 10L, "jira:issue_updated", Instant.ofEpochSecond(1));
    }

    @Test
    @DisplayName("이벤트는 해당 워크스페이스의 emitter로 전달된다")
    void sendsToWorkspaceEmitters() throws IOException {
        SseEmitter emitter = mock(SseEmitter.class);
        registry.register(5L, emitter);

        listener.on(event(5L));

        verify(emitter).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    @DisplayName("다른 워크스페이스의 emitter에는 전달하지 않는다")
    void doesNotSendToOtherWorkspace() throws IOException {
        SseEmitter emitter = mock(SseEmitter.class);
        registry.register(5L, emitter);

        listener.on(event(6L));

        verify(emitter, never()).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    @DisplayName("send가 실패한 emitter만 레지스트리에서 제거한다")
    void removesEmitterWhenSendFails() throws IOException {
        SseEmitter failing = mock(SseEmitter.class);
        SseEmitter healthy = mock(SseEmitter.class);
        doThrow(new IOException("broken pipe")).when(failing).send(any(SseEmitter.SseEventBuilder.class));
        registry.register(5L, failing);
        registry.register(5L, healthy);

        listener.on(event(5L));

        assertThat(registry.emitters(5L)).containsExactly(healthy);
    }
}
