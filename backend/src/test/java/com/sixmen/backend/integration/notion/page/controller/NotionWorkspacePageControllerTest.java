package com.sixmen.backend.integration.notion.page.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.notion.page.dto.NotionPagePreferenceRequest;
import com.sixmen.backend.integration.notion.page.dto.NotionPageMarkdownResponse;
import com.sixmen.backend.integration.notion.page.domain.NotionPageCategory;
import com.sixmen.backend.integration.notion.page.dto.NotionPageResponse;
import com.sixmen.backend.integration.notion.page.dto.NotionPageSearchResponse;
import com.sixmen.backend.integration.notion.page.service.NotionWorkspacePageService;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class NotionWorkspacePageControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private ObjectMapper objectMapper;
    @MockitoBean private NotionWorkspacePageService workspacePageService;

    private Long userId;
    private String accessToken;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create(
                "team-page-controller-user", "team-page-controller@example.com"));
        userId = user.getId();
        accessToken = jwtTokenProvider.generateAccessToken(user);
    }

    @Test
    void usesUnversionedPageRoutesAndPassesPrincipalPathVariablesAndQueryToService() throws Exception {
        NotionPageResponse page = new NotionPageResponse(
                "page-1", "Roadmap", "https://www.notion.so/page-1", "🗺️",
                "2026-07-28T00:00:00.000Z", true, false);
        when(workspacePageService.search(userId, 7L, "roadmap", "cursor-0", 20))
                .thenReturn(new NotionPageSearchResponse(List.of(page), "cursor-1"));
        when(workspacePageService.updatePreference(eq(userId), eq(7L), eq("page-1"),
                eq(new NotionPagePreferenceRequest(true, false))))
                .thenReturn(page);

        mockMvc.perform(get("/api/workspaces/7/integrations/notion/pages")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .queryParam("query", "roadmap")
                        .queryParam("cursor", "cursor-0")
                        .queryParam("pageSize", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pages[0].pageId").value("page-1"))
                .andExpect(jsonPath("$.data.pages[0].id").doesNotExist())
                .andExpect(jsonPath("$.data.nextCursor").value("cursor-1"));

        mockMvc.perform(put("/api/workspaces/7/integrations/notion/pages/page-1/preference")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(new NotionPagePreferenceRequest(true, false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.favorite").value(true));

        verify(workspacePageService).search(userId, 7L, "roadmap", "cursor-0", 20);
        verify(workspacePageService).updatePreference(userId, 7L, "page-1",
                new NotionPagePreferenceRequest(true, false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALL", "FAVORITE", "IMPORTANT"})
    void registeredRoute_acceptsEverySupportedCategory(String category) throws Exception {
        when(workspacePageService.listRegistered(eq(userId), eq(7L), any(NotionPageCategory.class)))
                .thenReturn(List.of());

        mockMvc.perform(get("/api/workspaces/7/integrations/notion/pages/registered")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .queryParam("category", category))
                .andExpect(status().isOk());

        verify(workspacePageService).listRegistered(eq(userId), eq(7L),
                argThat(actual -> category.equals(actual.name())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "101"})
    void search_rejectsPageSizeOutsideProviderRange(String pageSize) throws Exception {
        mockMvc.perform(get("/api/workspaces/7/integrations/notion/pages")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .queryParam("pageSize", pageSize))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(workspacePageService);
    }

    /** 공개 응답은 Notion Markdown 원문만 data에 담고 Provider 메타데이터를 노출하지 않는다. */
    @Test
    void retrieveMarkdown_returnsOnlyRawMarkdownInData() throws Exception {
        String markdown = "\n# Agenda\n\n<unknown url=\"https://notion.so/x\"/>  \n";
        when(workspacePageService.retrieveMarkdown(userId, 7L, "page-id"))
                .thenReturn(new NotionPageMarkdownResponse(markdown));

        mockMvc.perform(get("/api/workspaces/7/integrations/notion/pages/page-id/markdown")
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.markdown").value(markdown))
                .andExpect(jsonPath("$.data.truncated").doesNotExist())
                .andExpect(jsonPath("$.data.unknownBlockIds").doesNotExist())
                .andExpect(jsonPath("$.data.requestId").doesNotExist());

        verify(workspacePageService).retrieveMarkdown(userId, 7L, "page-id");
    }

    /** JWT가 없으면 보안 필터에서 차단되어 Markdown Service를 호출하지 않는다. */
    @Test
    void retrieveMarkdown_withoutJwtReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/workspaces/7/integrations/notion/pages/page-id/markdown"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(workspacePageService);
    }

    private String bearer() {
        return "Bearer " + accessToken;
    }
}
