package com.sixmen.backend.integration.notion.template.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.template.dto.NotionTemplateSettingRequest;
import com.sixmen.backend.integration.notion.template.dto.NotionTemplateSettingResponse;
import com.sixmen.backend.integration.notion.template.service.NotionTemplateSettingService;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class NotionTemplateSettingControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @MockitoBean private NotionTemplateSettingService templateSettingService;

    private Long userId;
    private String accessToken;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create(
                "template-controller-user", "template-controller@example.com"));
        userId = user.getId();
        accessToken = jwtTokenProvider.generateAccessToken(user);
    }

    @Test
    void Workspace_템플릿_경로에서_저장된_템플릿을_반환한다() throws Exception {
        NotionTemplateSettingResponse meeting = new NotionTemplateSettingResponse(
                NotionDatabasePurpose.MEETING, "회의록", "# 회의록");
        when(templateSettingService.list(userId, 7L)).thenReturn(List.of(meeting));

        mockMvc.perform(get("/api/workspaces/7/integrations/notion/templates")
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].purpose").value("MEETING"))
                .andExpect(jsonPath("$.data[0].title").value("회의록"))
                .andExpect(jsonPath("$.data[0].markdown").value("# 회의록"))
                .andExpect(jsonPath("$.data[0].source").doesNotExist())
                .andExpect(jsonPath("$.data[0].usingServiceDefault").doesNotExist());

        verify(templateSettingService).list(userId, 7L);
    }

    @Test
    void 템플릿_저장은_본문_원문과_목적을_서비스에_전달한다() throws Exception {
        NotionTemplateSettingRequest request = new NotionTemplateSettingRequest(
                NotionDatabasePurpose.MEETING, "회의록", "\n# 회의록\n");
        NotionTemplateSettingResponse response = new NotionTemplateSettingResponse(
                NotionDatabasePurpose.MEETING, "회의록", "\n# 회의록\n");
        when(templateSettingService.update(userId, 7L, request)).thenReturn(response);

        mockMvc.perform(put("/api/workspaces/7/integrations/notion/templates")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType("application/json")
                        .content("""
                                {
                                  "purpose":"MEETING",
                                  "title":"회의록",
                                  "markdown":"\\n# 회의록\\n"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.purpose").value("MEETING"))
                .andExpect(jsonPath("$.data.markdown").value("\n# 회의록\n"));

        verify(templateSettingService).update(userId, 7L, request);
    }

    @Test
    void 빈_Markdown은_서비스를_호출하지_않고_거절한다() throws Exception {
        mockMvc.perform(put("/api/workspaces/7/integrations/notion/templates")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType("application/json")
                        .content("""
                                {
                                  "purpose":"MEETING",
                                  "title":"회의록",
                                  "markdown":" "
                                }
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(templateSettingService);
    }

    private String bearer() {
        return "Bearer " + accessToken;
    }
}
