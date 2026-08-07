package com.sixmen.backend.workspace.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 워크스페이스가 저장하는 팀 공용 To-Do 항목 1건. 멤버 전원이 추가/완료/삭제한다.
 *
 * <p>Jira 이슈로 만들 정도가 아닌 가벼운 할 일용이다. {@code workspaceId}는 물리 FK 없이 plain
 * 컬럼으로 보관한다(프로젝트 관례). 마감일은 선택이라 null일 수 있다.
 */
@Entity
@Table(name = "workspace_todos",
        indexes = @Index(name = "idx_workspace_todo_workspace", columnList = "workspace_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkspaceTodo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    @Column(nullable = false, length = 500)
    private String content;

    @Column(nullable = false)
    private boolean done;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    public static WorkspaceTodo create(Long workspaceId, String content, LocalDate dueDate, int sortOrder) {
        WorkspaceTodo todo = new WorkspaceTodo();
        todo.workspaceId = workspaceId;
        todo.content = content;
        todo.dueDate = dueDate;
        todo.done = false;
        todo.sortOrder = sortOrder;
        return todo;
    }

    public void edit(String content, LocalDate dueDate) {
        this.content = content;
        this.dueDate = dueDate;
    }

    public void changeDone(boolean done) {
        this.done = done;
    }
}
