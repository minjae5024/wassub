package com.sixmen.backend.workspace.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.ObjectMapper;
import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.workspace.dto.CreateWorkspaceRequest;
import com.sixmen.backend.workspace.dto.JoinWorkspaceResponse;
import com.sixmen.backend.workspace.dto.WorkspaceAccessResponse;
import com.sixmen.backend.workspace.dto.WorkspaceAccessResponse.WorkspaceSummary;
import com.sixmen.backend.workspace.dto.WorkspaceResponse;
import com.sixmen.backend.workspace.exception.WorkspaceAlreadyConnectedException;
import com.sixmen.backend.workspace.exception.WorkspaceMembershipException;
import com.sixmen.backend.workspace.service.WorkspaceAccessService;
import com.sixmen.backend.workspace.service.WorkspaceMembershipService;
import com.sixmen.backend.workspace.service.WorkspaceSetupService;
import java.util.List;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class WorkspaceControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private ObjectMapper objectMapper;

    @MockitoBean private WorkspaceSetupService setupService;
    @MockitoBean private WorkspaceMembershipService membershipService;
    @MockitoBean private WorkspaceAccessService accessService;

    private String accessToken;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create("강기호", "gihoo@example.com"));
        accessToken = tokenProvider.generateAccessToken(user);
    }

    @Test
    @DisplayName("AT 없이 워크스페이스를 생성하면 401을 반환한다")
    void create_requiresServiceJwt() throws Exception {
        mockMvc.perform(post("/api/workspaces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateWorkspaceRequest(502L, "ticket"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("정상 요청이면 생성된 워크스페이스와 OWNER 역할을 반환한다")
    void create_returnsCreatedWorkspaceWithOwnerRole() throws Exception {
        when(setupService.create(any(), eq(new CreateWorkspaceRequest(502L, "ticket"))))
                .thenReturn(new WorkspaceResponse(1L, "S15P11A502", "ACTIVE", "OWNER"));

        mockMvc.perform(post("/api/workspaces")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateWorkspaceRequest(502L, "ticket"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.workspaceId").value(1))
                .andExpect(jsonPath("$.data.role").value("OWNER"));
    }

    @Test
    @DisplayName("이미 연결된 GitLab 프로젝트면 409를 반환한다")
    void create_duplicateProjectConnectionReturns409() throws Exception {
        when(setupService.create(any(), eq(new CreateWorkspaceRequest(502L, "ticket"))))
                .thenThrow(new WorkspaceAlreadyConnectedException("already connected"));

        mockMvc.perform(post("/api/workspaces")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateWorkspaceRequest(502L, "ticket"))))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("AT 없이 워크스페이스에 참여하면 401을 반환한다")
    void join_requiresServiceJwt() throws Exception {
        mockMvc.perform(post("/api/workspaces/3/join"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("후보와 일치하면 MEMBER 역할로 참여시킨다")
    void join_matchesCandidateAndReturnsMemberRole() throws Exception {
        when(membershipService.join(any(), eq(3L)))
                .thenReturn(new JoinWorkspaceResponse(3L, "MEMBER", Instant.parse("2026-07-27T00:00:00Z")));

        mockMvc.perform(post("/api/workspaces/3/join")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("MEMBER"));
    }

    @Test
    @DisplayName("참여 후보가 아니면 403을 반환한다")
    void join_notCandidate_returns403() throws Exception {
        when(membershipService.join(any(), eq(3L)))
                .thenThrow(new WorkspaceMembershipException(
                        WorkspaceMembershipException.Reason.NOT_CANDIDATE, "not a candidate"));

        mockMvc.perform(post("/api/workspaces/3/join")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("이미 참여한 워크스페이스면 409를 반환한다")
    void join_alreadyMember_returns409() throws Exception {
        when(membershipService.join(any(), eq(3L)))
                .thenThrow(new WorkspaceMembershipException(
                        WorkspaceMembershipException.Reason.ALREADY_MEMBER, "already a member"));

        mockMvc.perform(post("/api/workspaces/3/join")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("AT 없이 접근 상태를 조회하면 401을 반환한다")
    void access_requiresServiceJwt() throws Exception {
        mockMvc.perform(get("/api/workspaces/access"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("참여 후보 상태면 JOIN_AVAILABLE과 대상 목록을 반환한다")
    void access_returnsJoinAvailableWithTargetWorkspaces() throws Exception {
        when(accessService.getAccess(any())).thenReturn(new WorkspaceAccessResponse(
                "JOIN_AVAILABLE", List.of(new WorkspaceSummary(3L, "S15P11A502", null, false))));

        mockMvc.perform(get("/api/workspaces/access")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("JOIN_AVAILABLE"))
                .andExpect(jsonPath("$.data.workspaces[0].workspaceId").value(3));
    }
}
