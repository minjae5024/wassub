package com.sixmen.backend.global.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.ai.notice.service.NoticeAnalysisService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InternalApiKeyFilterTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private NoticeAnalysisService noticeAnalysisService;

    @Test
    @DisplayName("doFilterInternal_공지 결과 반영 요청의 내부 API 키가 불일치_401을 반환한다")
    void doFilterInternal_mismatchedInternalApiKeyOnApplyResult_returnsUnauthorized() throws Exception {
        mockMvc.perform(patch("/api/ai/notices/{id}", 1L)
                        .header("X-Internal-Api-Key", "wrong-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"FAILED\"}"))
                .andExpect(status().isUnauthorized());
    }
}
