package com.sixmen.backend.workspace.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.user.domain.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class WorkspaceTest {

    private final User user = User.create("gihoo", "gihoo@example.com");

    @Test
    @DisplayName("워크스페이스 생성_새로 만들면_ACTIVE 상태이고 생성자는 OWNER 역할이다")
    void create_newWorkspace_isActiveAndOwnerIsOwner() {
        Workspace workspace = Workspace.create("S15P11A502");
        // Workspace.create()/User.create()는 미영속 상태라 id가 null 이므로, ID 추출 검증을 위해 값 주입.
        ReflectionTestUtils.setField(workspace, "id", 1L);
        ReflectionTestUtils.setField(user, "id", 2L);

        WorkspaceMember owner = WorkspaceMember.owner(workspace, user);

        assertThat(workspace.getStatus()).isEqualTo(WorkspaceStatus.ACTIVE);
        assertThat(owner.getRole()).isEqualTo(WorkspaceRole.OWNER);
        assertThat(owner.getWorkspaceId()).isEqualTo(1L);
        assertThat(owner.getUserId()).isEqualTo(2L);
    }

    @Test
    @DisplayName("워크스페이스 종료_end 호출 시_상태만 ENDED로 바뀐다")
    void end_calledOnActiveWorkspace_changesOnlyStatusToEnded() {
        Workspace workspace = Workspace.create("team");

        workspace.end();

        assertThat(workspace.getStatus()).isEqualTo(WorkspaceStatus.ENDED);
    }

    @Test
    @DisplayName("일반 멤버 생성_member 팩토리로 생성하면_MEMBER 역할이다")
    void member_createdViaMemberFactory_hasMemberRole() {
        Workspace workspace = Workspace.create("team");
        // Workspace.create()/User.create()는 미영속 상태라 id가 null 이므로, ID 추출 검증을 위해 값 주입.
        ReflectionTestUtils.setField(workspace, "id", 1L);
        ReflectionTestUtils.setField(user, "id", 2L);

        WorkspaceMember member = WorkspaceMember.member(workspace, user);

        assertThat(member.getRole()).isEqualTo(WorkspaceRole.MEMBER);
        assertThat(member.getWorkspaceId()).isEqualTo(1L);
        assertThat(member.getUserId()).isEqualTo(2L);
    }
}
