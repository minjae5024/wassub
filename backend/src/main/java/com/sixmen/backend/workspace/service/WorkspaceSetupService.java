package com.sixmen.backend.workspace.service;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectAccessToken;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectMember;
import com.sixmen.backend.integration.gitlab.service.GitLabAccessTokenService;
import com.sixmen.backend.integration.gitlab.service.GitLabProjectDiscoveryService;
import com.sixmen.backend.integration.gitlab.service.GitLabSetupAuthorizationService;
import com.sixmen.backend.integration.gitlab.service.dto.VerifiedGitLabProject;
import com.sixmen.backend.integration.gitlab.webhook.GitLabWebhookSetupService;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.global.exception.InvalidTokenException;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceMemberCandidate;
import com.sixmen.backend.workspace.domain.WorkspaceRole;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.dto.CreateWorkspaceRequest;
import com.sixmen.backend.workspace.dto.WorkspaceResponse;
import com.sixmen.backend.workspace.exception.WorkspaceAlreadyConnectedException;
import com.sixmen.backend.workspace.repository.WorkspaceMemberCandidateRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 최초 워크스페이스 생성 및 GitLab 프로젝트 연동, PAT 토큰 발급, 팀원 후보 등록을 담당하는 설정 서비스.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WorkspaceSetupService {

    private static final String INSTANCE_ID = "lab.ssafy.com";
    private static final String ACCESS_TOKEN_NAME = "wassub-dashboard";
    // Why: self_rotate가 있어야 대시보드 설정 화면에서 수동 rotate를 할 수 있다.
    private static final List<String> ACCESS_TOKEN_SCOPES = List.of("api", "self_rotate");
    private static final int ACCESS_TOKEN_ACCESS_LEVEL = 40;

    private final GitLabSetupAuthorizationService ticketService;
    private final GitLabProjectDiscoveryService discovery;
    private final GitLabApiClient apiClient;
    private final OAuthTokenCipher cipher;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final WorkspaceMemberCandidateRepository candidateRepository;
    private final WorkspaceToolConnectionRepository connectionRepository;
    private final UserRepository userRepository;
    private final GitLabWebhookSetupService webhookSetupService;

    /**
     * 선택한 GitLab 프로젝트로 새 워크스페이스를 생성하고, 대표 PAT를 발급받아 연동 정보 및 팀원 후보(Candidate)들을 보관한다.
     *
     * @param userId  생성자(OWNER가 될 사용자) ID
     * @param request 워크스페이스 생성 요청 DTO (setupTicket, projectId 포함)
     * @return 생성된 워크스페이스 응답 정보
     */
    @Transactional
    public WorkspaceResponse create(Long userId, CreateWorkspaceRequest request) {
        String externalProjectId = String.valueOf(request.projectId());
        if (connectionRepository.existsByProviderAndInstanceIdAndExternalProjectId(
                ToolProvider.GITLAB, INSTANCE_ID, externalProjectId)) {
            throw new WorkspaceAlreadyConnectedException(
                    "GitLab project " + externalProjectId + " is already connected to a workspace");
        }

        String accessTokenValue = ticketService.consumeAccessToken(userId, request.setupTicket());
        VerifiedGitLabProject project = discovery.verifyForWorkspaceCreate(accessTokenValue, request.projectId());
        User creator = userRepository.findById(userId).orElseThrow(InvalidTokenException::new);
        Integer classNumber = GitLabProjectDiscoveryService.parseClassNumber(project.projectName()).orElse(null);

        // Why: 대시보드는 사용자 OAuth 토큰이 아니라 워크스페이스 PAT로 GitLab을 읽는다(ADR-0007).
        // 여기서 발급해두면 팀원은 재인증 없이 바로 대시보드를 볼 수 있다.
        // 주의: PAT 생성이 GitLab에서 성공한 뒤 이 트랜잭션이 롤백되면 DB에는 기록이 없고
        // GitLab에는 고아 PAT가 남는다. GitLab 측은 롤백되지 않으므로 수동 정리가 필요하다.
        GitLabProjectAccessToken accessToken = apiClient.createProjectAccessToken(
                accessTokenValue, project.projectId(), ACCESS_TOKEN_NAME,
                ACCESS_TOKEN_SCOPES, ACCESS_TOKEN_ACCESS_LEVEL,
                LocalDate.now(ZoneOffset.UTC).plusDays(GitLabAccessTokenService.TOKEN_VALIDITY_DAYS));

        Workspace workspace = workspaceRepository.save(Workspace.create(project.projectName(), classNumber));
        memberRepository.save(WorkspaceMember.owner(workspace, creator));
        WorkspaceToolConnection connection = WorkspaceToolConnection.gitLab(workspace, INSTANCE_ID, project.projectId(),
                project.namespaceId(), project.namespacePath(), project.projectName(),
                accessToken.id(), cipher.encrypt(accessToken.token()),
                accessToken.expiresAt().atStartOfDay(ZoneOffset.UTC).toInstant());
        try {
            webhookSetupService.register(connection, accessToken.token(), project.projectId());
        } catch (RuntimeException exception) {
            // Why: 훅이 없어도 대시보드는 REST 조회로 동작한다. 실시간 갱신만 없고, 수리 경로
            // (POST /api/workspaces/{id}/gitlab/webhook-secret)로 복구된다. public base URL 미설정도
            // 여기로 떨어진다.
            // 주의: PAT와 마찬가지로 GitLab 쪽은 이 트랜잭션과 함께 롤백되지 않는다. 롤백되면 GitLab에
            // 훅이 남고 DB에는 기록이 없어 해당 프로젝트 이벤트가 계속 인증 실패로 떨어진다.
            log.warn("GitLab webhook registration failed; workspace is created without realtime updates: projectId={}",
                    project.projectId(), exception);
        }
        connectionRepository.save(connection);
        candidateRepository.saveAll(toCandidates(workspace, project.members()));

        return new WorkspaceResponse(workspace.getId(), workspace.getName(),
                workspace.getStatus().name(), WorkspaceRole.OWNER.name());
    }

    private List<WorkspaceMemberCandidate> toCandidates(Workspace workspace, List<GitLabProjectMember> members) {
        return members.stream()
                .map(member -> WorkspaceMemberCandidate.create(workspace, ToolProvider.GITLAB, INSTANCE_ID,
                        String.valueOf(member.id()), member.username(), member.name(), member.avatarUrl(),
                        member.accessLevel()))
                .toList();
    }
}
