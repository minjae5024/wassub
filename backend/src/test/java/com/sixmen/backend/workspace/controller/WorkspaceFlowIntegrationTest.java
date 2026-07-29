package com.sixmen.backend.workspace.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectAccessToken;
import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabProjectMember;
import com.sixmen.backend.integration.gitlab.service.GitLabProjectDiscoveryService;
import com.sixmen.backend.integration.gitlab.service.GitLabSetupAuthorizationService;
import com.sixmen.backend.integration.gitlab.service.dto.VerifiedGitLabProject;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * GitLab 경계(setup ticket 소비, 프로젝트/멤버 재검증)만 mock으로 대체하고, workspace 도메인
 * 서비스는 실제 빈으로 생성 -> 접근 -> 참여 흐름 전체를 검증한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class WorkspaceFlowIntegrationTest {

    private static final String INSTANCE_ID = "lab.ssafy.com";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private UserToolAccountRepository accountRepository;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private ObjectMapper objectMapper;

    @MockitoBean private GitLabSetupAuthorizationService ticketService;
    @MockitoBean private GitLabProjectDiscoveryService discoveryService;
    @MockitoBean private GitLabApiClient apiClient;

    private String ownerAccessToken;
    private String candidateAccessToken;

    @BeforeEach
    void setUp() {
        User owner = userRepository.save(User.create("강기호", "gihoo@example.com"));
        ownerAccessToken = tokenProvider.generateAccessToken(owner);

        User candidateUser = userRepository.save(User.create("팀원", "member@example.com"));
        candidateAccessToken = tokenProvider.generateAccessToken(candidateUser);
        accountRepository.save(UserToolAccount.create(candidateUser, ToolProvider.GITLAB, INSTANCE_ID, "30128",
                "teammate", "Team Mate", "member@example.com", "https://example.com/avatar.png"));

        when(ticketService.consumeAccessToken(owner.getId(), "ticket")).thenReturn("gitlab-at");
        when(discoveryService.verifyForWorkspaceCreate("gitlab-at", 502L)).thenReturn(new VerifiedGitLabProject(
                502L, "S15P11A502", "44", "s15-webmobile1-sub1",
                List.of(new GitLabProjectMember(30128L, "teammate", "Team Mate",
                        "https://example.com/avatar.png", 30))));
        LocalDate expiresAt = LocalDate.now(ZoneOffset.UTC).plusDays(21);
        when(apiClient.createProjectAccessToken(eq("gitlab-at"), eq(502L), any(), any(), anyInt(), any()))
                .thenReturn(new GitLabProjectAccessToken(77L, "wassub-dashboard",
                        List.of("api", "self_rotate"), 40, expiresAt, "glpat-raw", true, false));
    }

    @Test
    @DisplayName("생성자가 워크스페이스를 만들면 후보 팀원은 JOIN_AVAILABLE을 보고 명시적으로 참여할 수 있다")
    void ownerCreatesThenCandidateExplicitlyJoins() throws Exception {
        String createBody = mockMvc.perform(post("/api/workspaces")
                        .header("Authorization", "Bearer " + ownerAccessToken)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"projectId\":502,\"setupTicket\":\"ticket\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("OWNER"))
                .andReturn().getResponse().getContentAsString();
        JsonNode createdData = objectMapper.readTree(createBody).get("data");
        long workspaceId = createdData.get("workspaceId").asLong();

        mockMvc.perform(get("/api/workspaces/access")
                        .header("Authorization", "Bearer " + candidateAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("JOIN_AVAILABLE"))
                .andExpect(jsonPath("$.data.workspaces[0].workspaceId").value(workspaceId));

        mockMvc.perform(post("/api/workspaces/" + workspaceId + "/join")
                        .header("Authorization", "Bearer " + candidateAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("MEMBER"));

        mockMvc.perform(get("/api/workspaces/access")
                        .header("Authorization", "Bearer " + candidateAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("JOINED"));
    }
}
