package com.sixmen.backend.integration.notion.database.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.notion.service.NotionApiService;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseBootstrapResponse;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseItemResponse;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseItemStatus;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseOverallStatus;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseParentPageResponse;
import com.sixmen.backend.integration.notion.database.service.NotionDatabaseBootstrapService;
import com.sixmen.backend.integration.notion.database.service.NotionDatabaseQueryService;
import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** JWT principal과 무버전 Database bootstrap HTTP 계약을 검증한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class NotionDatabaseControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private WorkspaceRepository workspaceRepository;
    @Autowired private WorkspaceMemberRepository workspaceMemberRepository;
    @Autowired private NotionDatabaseMappingRepository mappingRepository;
    @MockitoBean private NotionDatabaseBootstrapService bootstrapService;
    @MockitoBean private NotionDatabaseQueryService queryService;
    @MockitoBean private NotionApiService notionApiService;

    private Long userId;
    private String accessToken;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create(
                "database-controller-user", "database-controller@example.com"));
        userId = user.getId();
        accessToken = jwtTokenProvider.generateAccessToken(user);
    }

    /** 경로 버전이나 JSON 필드명이 바뀌면 클라이언트의 bootstrap 계약이 깨진다. */
    @Test
    void bootstrap_usesJwtPrincipalUnversionedPathAndReturnsAggregate() throws Exception {
        NotionDatabaseItemResponse meeting = new NotionDatabaseItemResponse(
                NotionDatabasePurpose.MEETING, 11L, "회의록", "database-id", "data-source-id",
                "https://notion.so/database-id", NotionDatabaseItemStatus.CREATED, null);
        NotionDatabaseBootstrapResponse response = new NotionDatabaseBootstrapResponse(
                NotionDatabaseOverallStatus.COMPLETED,
                new NotionDatabaseParentPageResponse(
                        "parent-page-id", "Project", "https://notion.so/parent-page-id"),
                List.of(meeting), 4, 0, 0);
        when(bootstrapService.bootstrap(userId, 7L, "parent-page-id")).thenReturn(response);

        mockMvc.perform(post("/api/workspaces/7/integrations/notion/databases")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType("application/json")
                        .content("{\"parentPageId\":\"parent-page-id\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overallStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.data.parentPage.notionPageId").value("parent-page-id"))
                .andExpect(jsonPath("$.data.items[0].purpose").value("MEETING"))
                .andExpect(jsonPath("$.data.items[0].notionDataSourceId").value("data-source-id"))
                .andExpect(jsonPath("$.data.createdCount").value(4));

        verify(bootstrapService).bootstrap(userId, 7L, "parent-page-id");
    }

    /** 빈 parent를 서비스까지 넘기면 요청 형식 검증과 OWNER 비즈니스 검증의 경계가 섞인다. */
    @Test
    void bootstrap_rejectsBlankParentPageIdBeforeService() throws Exception {
        mockMvc.perform(post("/api/workspaces/7/integrations/notion/databases")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType("application/json")
                        .content("{\"parentPageId\":\" \"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(bootstrapService);
    }

    /** OWNER는 provider 호출 없이 아직 준비하지 않은 네 목적을 모두 NOT_CONFIGURED로 조회한다. */
    @Test
    void status_ownerSeesFourNotConfiguredItemsWithoutProviderCall() throws Exception {
        Workspace workspace = workspaceRepository.save(Workspace.create("empty-database-status"));
        workspaceMemberRepository.save(WorkspaceMember.owner(workspace, userRepository.findById(userId).orElseThrow()));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/integrations/notion/databases", workspace.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overallStatus").value("PARTIAL"))
                .andExpect(jsonPath("$.data.items.length()").value(4))
                .andExpect(jsonPath("$.data.items[0].purpose").value("MEETING"))
                .andExpect(jsonPath("$.data.items[0].status").value("NOT_CONFIGURED"))
                .andExpect(jsonPath("$.data.items[0].databaseMappingId").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].notionDatabaseId").doesNotExist())
                .andExpect(jsonPath("$.data.items[1].purpose").value("DAILY_SCRUM"))
                .andExpect(jsonPath("$.data.items[2].purpose").value("DECISION"))
                .andExpect(jsonPath("$.data.items[3].purpose").value("TROUBLESHOOTING"));

        verifyNoInteractions(notionApiService);
    }

    /** MEMBER도 별도 OAuth 없이 저장된 네 ACTIVE 매핑을 고정 목적 순서로 조회할 수 있다. */
    @Test
    void status_memberSeesCompletedActiveMappingsWithoutProviderCall() throws Exception {
        Workspace workspace = workspaceRepository.save(Workspace.create("active-database-status"));
        User member = userRepository.save(User.create(
                "database-status-member", "database-status-member@example.com"));
        workspaceMemberRepository.save(WorkspaceMember.member(workspace, member));
        for (NotionDatabasePurpose purpose : NotionDatabasePurpose.values()) {
            mappingRepository.save(activeMapping(workspace.getId(), purpose));
        }

        mockMvc.perform(get("/api/workspaces/{workspaceId}/integrations/notion/databases", workspace.getId())
                        .header(HttpHeaders.AUTHORIZATION,
                                "Bearer " + jwtTokenProvider.generateAccessToken(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overallStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.data.items.length()").value(4))
                .andExpect(jsonPath("$.data.items[0].purpose").value("MEETING"))
                .andExpect(jsonPath("$.data.items[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.items[0].notionDatabaseId").value("database-MEETING"))
                .andExpect(jsonPath("$.data.items[3].purpose").value("TROUBLESHOOTING"));

        verifyNoInteractions(notionApiService);
    }

    /** 경로의 Workspace에 속하지 않은 인증 사용자는 저장 상태도 열람할 수 없다. */
    @Test
    void status_rejectsNonMember() throws Exception {
        Workspace workspace = workspaceRepository.save(Workspace.create("forbidden-database-status"));

        mockMvc.perform(get("/api/workspaces/{workspaceId}/integrations/notion/databases", workspace.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(notionApiService);
    }

    @Test
    void registered_usesWorkspacePathAndReturnsPersistedDatabaseItems() throws Exception {
        NotionDatabaseItemResponse meeting = new NotionDatabaseItemResponse(
                NotionDatabasePurpose.MEETING, 11L, "회의록", "database-id", "data-source-id",
                "https://notion.so/database-id", NotionDatabaseItemStatus.EXISTING, null);
        when(queryService.list(userId, 7L)).thenReturn(List.of(meeting));

        mockMvc.perform(get("/api/workspaces/7/integrations/notion/databases/registered")
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].purpose").value("MEETING"))
                .andExpect(jsonPath("$.data[0].databaseMappingId").value(11))
                .andExpect(jsonPath("$.data[0].notionDatabaseId").value("database-id"))
                .andExpect(jsonPath("$.data[0].status").value("EXISTING"));

        verify(queryService).list(userId, 7L);
    }

    private NotionDatabaseMapping activeMapping(Long workspaceId, NotionDatabasePurpose purpose) {
        Clock clock = Clock.systemUTC();
        NotionDatabaseMapping mapping = NotionDatabaseMapping.create(
                workspaceId, purpose, "parent-page", clock);
        mapping.claim(clock);
        mapping.recordDatabaseId("database-" + purpose.name(), clock);
        mapping.activate("data-source-" + purpose.name(),
                "https://notion.so/database-" + purpose.name(), clock);
        return mapping;
    }

    private String bearer() {
        return "Bearer " + accessToken;
    }
}
