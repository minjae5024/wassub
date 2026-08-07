package com.sixmen.backend.notification.sse;

import com.sixmen.backend.global.security.CurrentUserResolver;
import com.sixmen.backend.workspace.exception.ToolContextException;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 워크스페이스 단위 SSE 구독 엔드포인트.
 *
 * <p>인증은 일반 REST와 같다 — {@code /api/**} 기본 규칙(JWT 필터)이 적용되고 멤버십을 확인한다.
 * 네이티브 {@code EventSource}는 헤더를 못 실으므로, 프론트는 <b>fetch 기반 SSE 클라이언트</b>로
 * {@code Authorization: Bearer}를 보낸다(별도 SSE 인증 경로 없음).
 */
@Slf4j
@Tag(name = "SSE 알림")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/sse")
@RequiredArgsConstructor
public class SseController {

    // 무제한 타임아웃. 좀비 연결은 SseHeartbeatScheduler가 정리한다.
    private static final long EMITTER_TIMEOUT = 0L;

    private final CurrentUserResolver currentUserResolver;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final SseEmitterRegistry registry;

    @Operation(summary = "워크스페이스 실시간 이벤트 구독",
            description = "JWT 인증 + 멤버십 확인 후 text/event-stream 연결을 연다. 도구 이벤트가 type으로 구분돼 들어온다.")
    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Transactional(readOnly = true)
    public SseEmitter events(@PathVariable Long workspaceId) {
        Long userId = currentUserResolver.currentUserId();
        if (!workspaceRepository.existsById(workspaceId)) {
            throw new ToolContextException(ToolContextException.Reason.WORKSPACE_NOT_FOUND);
        }
        if (!memberRepository.existsByWorkspaceIdAndUserId(workspaceId, userId)) {
            throw new ToolContextException(ToolContextException.Reason.NOT_MEMBER);
        }

        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT);
        registry.register(workspaceId, emitter);
        // Why: 이벤트가 안 온다는 제보가 "발행이 없었다"인지 "구독이 없었다"인지 가르려면
        // 연결 수립·종료가 남아야 한다. 종료 사유별로 구분해 남긴다.
        log.info("SSE 연결: workspaceId={}, userId={}, 연결수={}",
                workspaceId, userId, registry.emitters(workspaceId).size());
        emitter.onCompletion(() -> {
            registry.remove(workspaceId, emitter);
            log.info("SSE 연결 종료(completion): workspaceId={}, userId={}", workspaceId, userId);
        });
        emitter.onTimeout(() -> {
            registry.remove(workspaceId, emitter);
            log.info("SSE 연결 종료(timeout): workspaceId={}, userId={}", workspaceId, userId);
        });
        emitter.onError(e -> {
            registry.remove(workspaceId, emitter);
            log.info("SSE 연결 종료(error): workspaceId={}, userId={}, 원인={}",
                    workspaceId, userId, e.toString());
        });

        try {
            // 연결이 열렸음을 프론트가 즉시 확인할 수 있게 한 번 보낸다.
            emitter.send(SseEmitter.event().name("connected").data("ok"));
        } catch (IOException e) {
            log.warn("SSE 초기 연결 통지 실패: workspaceId={}, userId={}", workspaceId, userId, e);
            registry.remove(workspaceId, emitter);
            emitter.completeWithError(e);
        }
        return emitter;
    }
}
