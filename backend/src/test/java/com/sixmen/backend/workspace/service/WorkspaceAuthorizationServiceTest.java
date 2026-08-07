package com.sixmen.backend.workspace.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceRole;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class WorkspaceAuthorizationServiceTest {

    private WorkspaceMemberRepository memberRepository;
    private WorkspaceAuthorizationService service;

    @BeforeEach
    void setUp() {
        memberRepository = mock(WorkspaceMemberRepository.class);
        service = new WorkspaceAuthorizationService(memberRepository);
    }

    @Test
    @DisplayName("OWNER와 MEMBER는 Workspace 멤버 권한을 통과한다")
    void requireMemberReturnsWorkspaceMember() {
        WorkspaceMember member = mock(WorkspaceMember.class);
        when(memberRepository.findByWorkspaceIdAndUserId(10L, 7L))
                .thenReturn(Optional.of(member));

        assertThat(service.requireMember(7L, 10L)).isSameAs(member);
    }

    @Test
    @DisplayName("Workspace에 속하지 않은 사용자는 멤버 권한을 통과하지 못한다")
    void requireMemberRejectsNonMember() {
        when(memberRepository.findByWorkspaceIdAndUserId(10L, 7L))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requireMember(7L, 10L))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    @DisplayName("OWNER는 Workspace 관리 권한을 통과한다")
    void requireOwnerReturnsOwner() {
        WorkspaceMember owner = mock(WorkspaceMember.class);
        when(owner.getRole()).thenReturn(WorkspaceRole.OWNER);
        when(memberRepository.findByWorkspaceIdAndUserId(10L, 7L))
                .thenReturn(Optional.of(owner));

        assertThat(service.requireOwner(7L, 10L)).isSameAs(owner);
    }

    @Test
    @DisplayName("MEMBER는 Workspace 관리 권한을 통과하지 못한다")
    void requireOwnerRejectsMember() {
        WorkspaceMember member = mock(WorkspaceMember.class);
        when(member.getRole()).thenReturn(WorkspaceRole.MEMBER);
        when(memberRepository.findByWorkspaceIdAndUserId(10L, 7L))
                .thenReturn(Optional.of(member));

        assertThatThrownBy(() -> service.requireOwner(7L, 10L))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
