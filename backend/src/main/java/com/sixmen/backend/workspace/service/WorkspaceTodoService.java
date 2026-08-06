package com.sixmen.backend.workspace.service;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.workspace.domain.WorkspaceTodo;
import com.sixmen.backend.workspace.dto.WorkspaceTodoRequest;
import com.sixmen.backend.workspace.dto.WorkspaceTodoResponse;
import com.sixmen.backend.workspace.dto.WorkspaceTodoUpdateRequest;
import com.sixmen.backend.workspace.repository.WorkspaceTodoRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 팀 공용 To-Do CRUD. 워크스페이스 <b>멤버 전원</b>이 읽고 쓴다(추가/완료 토글/삭제).
 *
 * <p>외부 도구 연동이 아니라 팀 공용 config이므로 tool 컨텍스트가 아닌
 * {@link WorkspaceAuthorizationService#requireMember}로 접근을 검증한다(`WorkspaceLinkService`와 동일).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkspaceTodoService {

    /** 무제한 저장을 막는 안전 상한. */
    private static final int MAX_TODOS = 50;

    private final WorkspaceAuthorizationService authorizationService;
    private final WorkspaceTodoRepository todoRepository;

    public List<WorkspaceTodoResponse> list(Long userId, Long workspaceId) {
        authorizationService.requireMember(userId, workspaceId);
        return todoRepository.findAllByWorkspaceIdOrderBySortOrderAscIdAsc(workspaceId).stream()
                .map(WorkspaceTodoResponse::from)
                .toList();
    }

    @Transactional
    public WorkspaceTodoResponse create(Long userId, Long workspaceId, WorkspaceTodoRequest request) {
        authorizationService.requireMember(userId, workspaceId);
        long count = todoRepository.countByWorkspaceId(workspaceId);
        if (count >= MAX_TODOS) {
            throw new BusinessException(HttpStatus.CONFLICT,
                    "할 일은 최대 " + MAX_TODOS + "개까지 저장할 수 있습니다.");
        }
        // 새 항목은 맨 뒤 순서(sortOrder = 현재 개수).
        WorkspaceTodo saved = todoRepository.save(
                WorkspaceTodo.create(workspaceId, request.content(), request.dueDate(), (int) count));
        return WorkspaceTodoResponse.from(saved);
    }

    @Transactional
    public WorkspaceTodoResponse update(
            Long userId, Long workspaceId, Long todoId, WorkspaceTodoUpdateRequest request) {
        authorizationService.requireMember(userId, workspaceId);
        WorkspaceTodo todo = requireTodo(workspaceId, todoId);
        todo.edit(request.content(), request.dueDate());
        todo.changeDone(request.done());
        return WorkspaceTodoResponse.from(todo);
    }

    @Transactional
    public void delete(Long userId, Long workspaceId, Long todoId) {
        authorizationService.requireMember(userId, workspaceId);
        todoRepository.delete(requireTodo(workspaceId, todoId));
    }

    private WorkspaceTodo requireTodo(Long workspaceId, Long todoId) {
        WorkspaceTodo todo = todoRepository.findById(todoId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "할 일을 찾을 수 없습니다."));
        // Why: 다른 워크스페이스의 할 일 ID 접근을 차단한다(존재 여부도 숨겨 404로 통일).
        if (!todo.getWorkspaceId().equals(workspaceId)) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "할 일을 찾을 수 없습니다.");
        }
        return todo;
    }
}
