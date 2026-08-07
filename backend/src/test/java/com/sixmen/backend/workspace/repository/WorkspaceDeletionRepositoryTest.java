package com.sixmen.backend.workspace.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceMemberCandidate;
import com.sixmen.backend.workspace.domain.WorkspaceRole;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@ActiveProfiles("test")
class WorkspaceDeletionRepositoryTest {

    private static final String INSTANCE_ID = "lab.ssafy.com";

    @Autowired
    private WorkspaceRepository workspaceRepository;
    @Autowired
    private WorkspaceMemberRepository memberRepository;
    @Autowired
    private WorkspaceMemberCandidateRepository candidateRepository;
    @Autowired
    private WorkspaceToolConnectionRepository connectionRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private EntityManager entityManager;

    private Workspace workspace;
    private User owner;

    @BeforeEach
    void setUp() {
        owner = userRepository.saveAndFlush(User.create("owner", "owner@ssafy.com"));
        workspace = workspaceRepository.saveAndFlush(Workspace.create("S15P11A502"));
    }

    @Nested
    @DisplayName("워크스페이스 종속 데이터 삭제")
    class DeleteByWorkspaceId {

        @Test
        @DisplayName("워크스페이스 멤버십을 workspaceId로 일괄 삭제한다")
        void deleteAllByWorkspaceId_membersExist_removesAll() {
            memberRepository.saveAndFlush(WorkspaceMember.owner(workspace, owner));

            memberRepository.deleteAllByWorkspaceId(workspace.getId());

            assertThat(memberRepository.findAllByWorkspaceId(workspace.getId())).isEmpty();
        }

        @Test
        @DisplayName("참여 후보를 workspaceId로 일괄 삭제한다")
        void deleteAllByWorkspaceId_candidatesExist_removesAll() {
            candidateRepository.saveAndFlush(candidate("9001"));

            candidateRepository.deleteAllByWorkspaceId(workspace.getId());

            assertThat(candidateRepository.findAllByProviderAndInstanceIdAndProviderUserId(
                    ToolProvider.GITLAB, INSTANCE_ID, "9001")).isEmpty();
        }

        @Test
        @DisplayName("암호화된 PAT를 가진 연동 정보를 workspaceId로 삭제한다")
        void deleteAllByWorkspaceId_connectionHasToken_removesRow() {
            connectionRepository.saveAndFlush(connection("1373907"));

            connectionRepository.deleteAllByWorkspaceId(workspace.getId());

            assertThat(connectionRepository.findAllByWorkspaceId(workspace.getId())).isEmpty();
        }

        @Test
        @DisplayName("다른 워크스페이스의 멤버십은 삭제하지 않는다")
        void deleteAllByWorkspaceId_otherWorkspaceExists_keepsOtherRows() {
            Workspace other = workspaceRepository.saveAndFlush(Workspace.create("other"));
            memberRepository.saveAndFlush(WorkspaceMember.owner(workspace, owner));
            memberRepository.saveAndFlush(WorkspaceMember.owner(other, owner));

            memberRepository.deleteAllByWorkspaceId(workspace.getId());

            assertThat(memberRepository.findAllByWorkspaceId(other.getId())).hasSize(1);
        }
    }

    @Nested
    @DisplayName("워크스페이스 삭제")
    class DeleteWorkspace {

        @Test
        @DisplayName("종속 데이터를 먼저 지우면 워크스페이스를 삭제할 수 있다")
        void deleteWorkspace_dependentsRemovedFirst_succeeds() {
            memberRepository.saveAndFlush(WorkspaceMember.owner(workspace, owner));
            candidateRepository.saveAndFlush(candidate("9001"));
            connectionRepository.saveAndFlush(connection("1373907"));

            candidateRepository.deleteAllByWorkspaceId(workspace.getId());
            connectionRepository.deleteAllByWorkspaceId(workspace.getId());
            memberRepository.deleteAllByWorkspaceId(workspace.getId());
            workspaceRepository.deleteById(workspace.getId());
            workspaceRepository.flush();

            assertThat(workspaceRepository.findById(workspace.getId())).isEmpty();
        }
    }

    @Nested
    @DisplayName("사용자 기준 조회 및 삭제")
    class ByUserId {

        @Test
        @DisplayName("userId로 참여 중인 모든 멤버십을 조회한다")
        void findAllByUserId_multipleWorkspaces_returnsAll() {
            Workspace second = workspaceRepository.saveAndFlush(Workspace.create("second"));
            memberRepository.saveAndFlush(WorkspaceMember.owner(workspace, owner));
            memberRepository.saveAndFlush(WorkspaceMember.member(second, owner));

            assertThat(memberRepository.findAllByUserId(owner.getId())).hasSize(2);
        }

        @Test
        @DisplayName("탈퇴 시 userId로 멤버십을 일괄 삭제한다")
        void deleteAllByUserId_membershipsExist_removesAll() {
            memberRepository.saveAndFlush(WorkspaceMember.owner(workspace, owner));

            memberRepository.deleteAllByUserId(owner.getId());

            assertThat(memberRepository.findAllByUserId(owner.getId())).isEmpty();
        }

        @Test
        @DisplayName("다른 사용자의 멤버십은 삭제하지 않는다")
        void deleteAllByUserId_otherUserExists_keepsOtherRows() {
            User other = userRepository.saveAndFlush(User.create("other", "other@ssafy.com"));
            memberRepository.saveAndFlush(WorkspaceMember.owner(workspace, owner));
            memberRepository.saveAndFlush(WorkspaceMember.member(workspace, other));

            memberRepository.deleteAllByUserId(owner.getId());

            assertThat(memberRepository.findAllByUserId(other.getId())).hasSize(1);
        }

        @Test
        @DisplayName("탈퇴 시 GitLab 식별자로 참여 후보를 삭제한다")
        void deleteAllByProviderAndProviderUserId_candidateExists_removesRow() {
            candidateRepository.saveAndFlush(candidate("9001"));

            candidateRepository.deleteAllByProviderAndProviderUserId(ToolProvider.GITLAB, "9001");

            assertThat(candidateRepository.findAllByProviderAndInstanceIdAndProviderUserId(
                    ToolProvider.GITLAB, INSTANCE_ID, "9001")).isEmpty();
        }
    }

    @Nested
    @DisplayName("조회 인덱스")
    class QueryIndexes {

        @Test
        @DisplayName("멤버십 테이블에 user_id 단독 인덱스가 생성된다")
        void schema_workspaceMembers_hasUserIdIndex() {
            assertThat(indexNames("WORKSPACE_MEMBERS")).contains("IDX_WORKSPACE_MEMBER_USER");
        }

        @Test
        @DisplayName("연동 정보 테이블에 workspace_id + provider 인덱스가 생성된다")
        void schema_workspaceToolConnections_hasWorkspaceProviderIndex() {
            assertThat(indexNames("WORKSPACE_TOOL_CONNECTIONS"))
                    .contains("IDX_WORKSPACE_TOOL_CONNECTION_WORKSPACE_PROVIDER");
        }

        @SuppressWarnings("unchecked")
        private java.util.List<String> indexNames(String table) {
            return entityManager.createNativeQuery("""
                            select upper(index_name) from information_schema.indexes
                            where upper(table_name) = :table
                            """)
                    .setParameter("table", table)
                    .getResultList();
        }
    }

    @Nested
    @DisplayName("역할 판별")
    class RoleLookup {

        @Test
        @DisplayName("OWNER 멤버십은 role이 OWNER로 조회된다")
        void findByWorkspaceIdAndUserId_ownerMembership_returnsOwnerRole() {
            memberRepository.saveAndFlush(WorkspaceMember.owner(workspace, owner));

            assertThat(memberRepository.findByWorkspaceIdAndUserId(workspace.getId(), owner.getId()))
                    .get()
                    .extracting(WorkspaceMember::getRole)
                    .isEqualTo(WorkspaceRole.OWNER);
        }

        @Test
        @DisplayName("MEMBER 멤버십은 role이 MEMBER로 조회된다")
        void findByWorkspaceIdAndUserId_memberMembership_returnsMemberRole() {
            memberRepository.saveAndFlush(WorkspaceMember.member(workspace, owner));

            assertThat(memberRepository.findByWorkspaceIdAndUserId(workspace.getId(), owner.getId()))
                    .get()
                    .extracting(WorkspaceMember::getRole)
                    .isEqualTo(WorkspaceRole.MEMBER);
        }

        @Test
        @DisplayName("멤버십이 없으면 조회 결과가 비어 있다")
        void findByWorkspaceIdAndUserId_noMembership_returnsEmpty() {
            assertThat(memberRepository.findByWorkspaceIdAndUserId(workspace.getId(), owner.getId()))
                    .isEmpty();
        }
    }

    private WorkspaceMemberCandidate candidate(String providerUserId) {
        return WorkspaceMemberCandidate.create(workspace, ToolProvider.GITLAB, INSTANCE_ID,
                providerUserId, "user" + providerUserId, "User " + providerUserId, null, 40);
    }

    private WorkspaceToolConnection connection(String projectId) {
        return WorkspaceToolConnection.gitLab(workspace, INSTANCE_ID, Long.parseLong(projectId),
                "1396257", "s15-webmobile1-sub1", "S15P11A502",
                4242L, "encrypted-pat", Instant.now().plusSeconds(3600));
    }
}
