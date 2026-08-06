package com.sixmen.backend.workspace.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.workspace.domain.WorkspaceTodo;
import com.sixmen.backend.workspace.dto.WorkspaceTodoRequest;
import com.sixmen.backend.workspace.dto.WorkspaceTodoResponse;
import com.sixmen.backend.workspace.dto.WorkspaceTodoUpdateRequest;
import com.sixmen.backend.workspace.repository.WorkspaceTodoRepository;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class WorkspaceTodoServiceTest {

    private static final Long USER_ID = 7L;
    private static final Long WS = 10L;

    @Mock
    private WorkspaceAuthorizationService authorizationService;
    @Mock
    private WorkspaceTodoRepository todoRepository;

    @InjectMocks
    private WorkspaceTodoService service;

    private WorkspaceTodo todo(Long id, Long workspaceId) {
        WorkspaceTodo t = WorkspaceTodo.create(workspaceId, "content", null, 0);
        ReflectionTestUtils.setField(t, "id", id);
        return t;
    }

    @Test
    @DisplayName("추가: 멤버십 검증 후 맨 뒤 순서로 저장한다")
    void create_appendsAtEnd() {
        when(todoRepository.countByWorkspaceId(WS)).thenReturn(2L);
        when(todoRepository.save(any(WorkspaceTodo.class))).thenAnswer(i -> i.getArgument(0));

        WorkspaceTodoResponse res = service.create(USER_ID, WS,
                new WorkspaceTodoRequest("PR 리뷰", LocalDate.of(2026, 8, 10)));

        verify(authorizationService).requireMember(USER_ID, WS);
        assertThat(res.sortOrder()).isEqualTo(2);
        assertThat(res.content()).isEqualTo("PR 리뷰");
        assertThat(res.dueDate()).isEqualTo(LocalDate.of(2026, 8, 10));
        assertThat(res.done()).isFalse();
    }

    @Test
    @DisplayName("추가: 개수 상한(50)을 초과하면 409")
    void create_overCap_throwsConflict() {
        when(todoRepository.countByWorkspaceId(WS)).thenReturn(50L);

        assertThatThrownBy(() -> service.create(USER_ID, WS, new WorkspaceTodoRequest("x", null)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getStatus())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(todoRepository, never()).save(any());
    }

    @Test
    @DisplayName("수정: 내용·마감일 수정과 완료 토글을 반영한다")
    void update_editsAndTogglesDone() {
        WorkspaceTodo target = todo(5L, WS);
        when(todoRepository.findById(5L)).thenReturn(Optional.of(target));

        WorkspaceTodoResponse res = service.update(USER_ID, WS, 5L,
                new WorkspaceTodoUpdateRequest("정리 완료", null, true));

        assertThat(res.content()).isEqualTo("정리 완료");
        assertThat(res.done()).isTrue();
    }

    @Test
    @DisplayName("수정: 다른 워크스페이스의 할 일이면 404")
    void update_otherWorkspace_throwsNotFound() {
        when(todoRepository.findById(99L)).thenReturn(Optional.of(todo(99L, 999L)));

        assertThatThrownBy(() -> service.update(USER_ID, WS, 99L,
                new WorkspaceTodoUpdateRequest("x", null, false)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getStatus())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("삭제: 소속 할 일을 삭제한다")
    void delete_removesTodo() {
        WorkspaceTodo target = todo(5L, WS);
        when(todoRepository.findById(5L)).thenReturn(Optional.of(target));

        service.delete(USER_ID, WS, 5L);

        verify(authorizationService).requireMember(USER_ID, WS);
        verify(todoRepository).delete(target);
    }
}
