package com.sixmen.backend.notification.sse;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.notification.event.GitLabMergeRequestEvent;
import com.sixmen.backend.notification.event.GitLabNoteEvent;
import com.sixmen.backend.notification.event.JiraBoardUpdated;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 알림 배선을 <b>실제 스프링 컨텍스트</b>에서 검증한다.
 *
 * <p>단위 테스트(mock)와 달리 실제 {@code SpringDashboardEventBus} → {@code @EventListener}
 * ({@code SseEventListener}) → {@code SseEmitterRegistry} 경로가 이어져 동작하는지, 그리고 SSE
 * 엔드포인트가 인증 뒤에 있는지 확인한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SseNotificationWiringTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private DashboardEventBus eventBus;
    @Autowired
    private SseEmitterRegistry registry;

    @Test
    @DisplayName("★ 이벤트 버스로 발행하면 실제 리스너를 거쳐 등록된 emitter로 전달된다")
    void publishedEventReachesRegisteredEmitter() throws Exception {
        long workspaceId = 987654321L; // 다른 테스트와 겹치지 않는 격리용 ID
        SseEmitter emitter = mock(SseEmitter.class);
        registry.register(workspaceId, emitter);
        try {
            // 실제 ApplicationEventPublisher를 통해 발행 → @EventListener가 동기 실행된다.
            eventBus.publish(new JiraBoardUpdated(workspaceId, 14357L, "jira:issue_updated", Instant.now()));

            verify(emitter).send(any(SseEmitter.SseEventBuilder.class));
        } finally {
            registry.remove(workspaceId, emitter);
        }
    }

    @Test
    @DisplayName("★ GitLab MR·Note 이벤트도 실제 리스너를 거쳐 emitter로 전달된다")
    void gitLabEventsReachRegisteredEmitter() throws Exception {
        long workspaceId = 987654322L; // 다른 테스트와 겹치지 않는 격리용 ID
        SseEmitter emitter = mock(SseEmitter.class);
        registry.register(workspaceId, emitter);
        try {
            eventBus.publish(new GitLabMergeRequestEvent(workspaceId, 17L, 42L, "update", Instant.now()));
            eventBus.publish(new GitLabNoteEvent(workspaceId, 17L, 42L, "create", Instant.now()));

            verify(emitter, times(2)).send(any(SseEmitter.SseEventBuilder.class));
        } finally {
            registry.remove(workspaceId, emitter);
        }
    }

    @Test
    @DisplayName("SSE 엔드포인트는 인증 뒤에 있다 (토큰 없으면 401)")
    void sseEndpointRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/workspaces/1/sse/events"))
                .andExpect(status().isUnauthorized());
    }
}
