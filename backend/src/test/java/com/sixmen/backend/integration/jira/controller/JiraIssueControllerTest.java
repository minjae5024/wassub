package com.sixmen.backend.integration.jira.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.jira.dto.JiraIssueDetailResponse;
import com.sixmen.backend.integration.jira.dto.MyWorkIssueResponse;
import com.sixmen.backend.integration.jira.dto.MyWorkResponse;
import com.sixmen.backend.integration.jira.exception.JiraNotConnectedException;
import com.sixmen.backend.integration.jira.service.JiraIssueDetailService;
import com.sixmen.backend.integration.jira.service.JiraIssueTransitionService;
import com.sixmen.backend.integration.jira.service.JiraMyWorkService;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 내 작업·이슈 상세·상태 변경의 컨트롤러 계약.
 *
 * <p>응답 JSON은 <b>프론트 계약과 필드명이 1:1</b>이어야 한다. 한쪽을 바꾸면 다른 쪽도 고쳐야
 * 하므로 여기서 고정한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class JiraIssueControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JiraMyWorkService myWorkService;
    @MockitoBean
    private JiraIssueDetailService issueDetailService;
    @MockitoBean
    private JiraIssueTransitionService transitionService;

    private static MyWorkIssueResponse card(String statusName, String category) {
        return new MyWorkIssueResponse(
                "SCRUM-24", "대시보드 Jira API 연동", statusName, category,
                "High", "홍길동", "2026-07-29", "ready");
    }

    @Test
    @DisplayName("인증 없이는 모든 신규 API가 401이다")
    void requiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/jira/boards/14357/my-work")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/jira/issues/SCRUM-24/detail")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/jira/boards/14357/issues/SCRUM-24/transition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetStatusCategory\":\"done\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("내 작업은 명세 필드로 내려간다")
    void returnsMyWorkContract() throws Exception {
        when(myWorkService.myWork(eq(1L), anyLong())).thenReturn(new MyWorkResponse(
                new MyWorkResponse.SprintSummary("Sprint 3", "2026-08-02", 4, 12, 8),
                List.of(card("To Do", "new"))));

        mockMvc.perform(get("/api/jira/boards/14357/my-work"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.sprint.name").value("Sprint 3"))
                .andExpect(jsonPath("$.data.sprint.remainingDays").value(4))
                .andExpect(jsonPath("$.data.sprint.totalIssueCount").value(12))
                .andExpect(jsonPath("$.data.sprint.doneIssueCount").value(8))
                .andExpect(jsonPath("$.data.issues[0].key").value("SCRUM-24"))
                .andExpect(jsonPath("$.data.issues[0].statusCategory").value("new"))
                .andExpect(jsonPath("$.data.issues[0].availability").value("ready"));
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("활성 스프린트가 없으면 sprint는 null로 내려간다 (필드는 유지)")
    void keepsNullSprintField() throws Exception {
        when(myWorkService.myWork(eq(1L), anyLong())).thenReturn(MyWorkResponse.withoutSprint());

        mockMvc.perform(get("/api/jira/boards/14357/my-work"))
                .andExpect(status().isOk())
                // 프론트가 null을 구분해야 하므로 필드가 사라지면 안 된다.
                .andExpect(jsonPath("$.data.sprint").value((Object) null))
                .andExpect(jsonPath("$.data.issues").isEmpty());
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("이슈 상세의 dependency는 issueKey·linkId·relationType을 담는다")
    void returnsDetailContract() throws Exception {
        when(issueDetailService.detail(eq(1L), anyString())).thenReturn(new JiraIssueDetailResponse(
                new JiraIssueDetailResponse.IssueSummary(
                        "SCRUM-24", "대시보드 Jira API 연동", "To Do", "new", "High", "홍길동", "2026-07-29"),
                "blocked",
                List.of(new JiraIssueDetailResponse.Dependency(
                        "10234", "SCRUM-21", "Jira OAuth 인증 구현",
                        "In Progress", "indeterminate", "High", "blocking"))));

        mockMvc.perform(get("/api/jira/issues/SCRUM-24/detail"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.issue.key").value("SCRUM-24"))
                .andExpect(jsonPath("$.data.availability").value("blocked"))
                .andExpect(jsonPath("$.data.dependencies[0].linkId").value("10234"))
                .andExpect(jsonPath("$.data.dependencies[0].issueKey").value("SCRUM-21"))
                .andExpect(jsonPath("$.data.dependencies[0].relationType").value("blocking"))
                // dependency에는 담당자·마감일이 없다.
                .andExpect(jsonPath("$.data.dependencies[0].assigneeDisplayName").doesNotExist())
                .andExpect(jsonPath("$.data.dependencies[0].dueDate").doesNotExist());
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("상태 변경은 갱신된 카드를 돌려준다")
    void returnsUpdatedCardAfterTransition() throws Exception {
        when(transitionService.moveToCategory(eq(1L), anyLong(), anyString(), eq("indeterminate")))
                .thenReturn(card("In Progress", "indeterminate"));

        mockMvc.perform(post("/api/jira/boards/14357/issues/SCRUM-24/transition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetStatusCategory\":\"indeterminate\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("SCRUM-24"))
                .andExpect(jsonPath("$.data.statusCategory").value("indeterminate"))
                .andExpect(jsonPath("$.data.statusName").value("In Progress"));
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("★ 허용되지 않은 카테고리 값은 400이고 Jira를 부르지 않는다")
    void rejectsUnknownCategory() throws Exception {
        mockMvc.perform(post("/api/jira/boards/14357/issues/SCRUM-24/transition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetStatusCategory\":\"archived\"}"))
                .andExpect(status().isBadRequest());

        verify(transitionService, never()).moveToCategory(anyLong(), anyLong(), anyString(), anyString());
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("워크플로가 막으면 409로 내려간다")
    void returnsConflictWhenWorkflowBlocks() throws Exception {
        when(transitionService.moveToCategory(anyLong(), anyLong(), anyString(), anyString()))
                .thenThrow(new BusinessException(HttpStatus.CONFLICT, "Jira 워크플로에서 이 상태로 옮길 수 없습니다."));

        mockMvc.perform(post("/api/jira/boards/14357/issues/SCRUM-24/transition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetStatusCategory\":\"done\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("Jira 미연동이면 404다")
    void returnsNotFoundWhenNotConnected() throws Exception {
        when(myWorkService.myWork(anyLong(), anyLong())).thenThrow(new JiraNotConnectedException());

        mockMvc.perform(get("/api/jira/boards/14357/my-work")).andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("★ 요청자는 JWT에서 복원한다 (userId를 밖에서 받지 않는다)")
    void resolvesUserFromToken() throws Exception {
        when(myWorkService.myWork(anyLong(), anyLong())).thenReturn(MyWorkResponse.withoutSprint());

        mockMvc.perform(get("/api/jira/boards/14357/my-work")).andExpect(status().isOk());

        verify(myWorkService).myWork(1L, 14357L);
        verify(myWorkService, never()).myWork(eq(2L), anyLong());
    }
}
