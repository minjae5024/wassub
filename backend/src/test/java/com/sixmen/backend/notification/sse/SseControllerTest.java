package com.sixmen.backend.notification.sse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.sixmen.backend.global.security.CurrentUserResolver;
import com.sixmen.backend.workspace.exception.ToolContextException;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 구독 시 멤버십 검증 — 비회원/없는 워크스페이스는 열지 않고, 회원만 emitter가 등록된다.
 * (401 미인증은 SecurityFilterChain이 처리하므로 컨트롤러 단위 테스트 범위 밖이다.)
 */
@ExtendWith(MockitoExtension.class)
class SseControllerTest {

    private static final Long USER_ID = 1L;
    private static final Long WORKSPACE_ID = 5L;

    @Mock
    private CurrentUserResolver currentUserResolver;
    @Mock
    private WorkspaceRepository workspaceRepository;
    @Mock
    private WorkspaceMemberRepository memberRepository;

    private SseEmitterRegistry registry;
    private SseController controller;

    @BeforeEach
    void setUp() {
        registry = new SseEmitterRegistry();
        controller = new SseController(currentUserResolver, workspaceRepository, memberRepository, registry);
        when(currentUserResolver.currentUserId()).thenReturn(USER_ID);
    }

    @Test
    @DisplayName("워크스페이스가 없으면 404(WORKSPACE_NOT_FOUND)")
    void rejectsWhenWorkspaceMissing() {
        when(workspaceRepository.existsById(WORKSPACE_ID)).thenReturn(false);

        assertThatThrownBy(() -> controller.events(WORKSPACE_ID))
                .isInstanceOf(ToolContextException.class)
                .satisfies(e -> assertThat(((ToolContextException) e).reason())
                        .isEqualTo(ToolContextException.Reason.WORKSPACE_NOT_FOUND));
    }

    @Test
    @DisplayName("멤버가 아니면 403(NOT_MEMBER)")
    void rejectsWhenNotMember() {
        when(workspaceRepository.existsById(WORKSPACE_ID)).thenReturn(true);
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(false);

        assertThatThrownBy(() -> controller.events(WORKSPACE_ID))
                .isInstanceOf(ToolContextException.class)
                .satisfies(e -> assertThat(((ToolContextException) e).reason())
                        .isEqualTo(ToolContextException.Reason.NOT_MEMBER));
    }

    @Test
    @DisplayName("멤버는 emitter가 열리고 레지스트리에 등록된다")
    void registersEmitterForMember() {
        when(workspaceRepository.existsById(WORKSPACE_ID)).thenReturn(true);
        when(memberRepository.existsByWorkspaceIdAndUserId(WORKSPACE_ID, USER_ID)).thenReturn(true);

        SseEmitter emitter = controller.events(WORKSPACE_ID);

        assertThat(emitter).isNotNull();
        assertThat(registry.emitters(WORKSPACE_ID)).containsExactly(emitter);
    }
}
