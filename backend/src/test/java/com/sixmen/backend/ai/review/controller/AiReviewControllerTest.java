package com.sixmen.backend.ai.review.controller;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.ai.review.domain.AiReviewJobStatus;
import com.sixmen.backend.ai.review.dto.AiReviewResponse;
import com.sixmen.backend.ai.review.service.AiReviewQueryService;
import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.global.security.CurrentUserResolver;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * ④ 조회 API의 <b>응답 봉투 형태</b>를 고정한다.
 *
 * <p>서비스 단위 테스트({@code AiReviewQueryServiceTest})는 권한·조회 로직만 보고 JSON 모양은
 * 검증하지 않는다. 프런트는 리뷰 본문이 {@code $.review}인지 {@code $.data.review}인지 알아야
 * 하므로 여기서 못 박는다 — 내부 API(②)와 달리 이 경로는 {@code ApiResponse}로 감싸진다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AiReviewControllerTest {

    private static final String PATH = "/api/workspaces/{workspaceId}/ai-reviews/{jobId}";

    @Autowired private MockMvc mockMvc;
    @MockitoBean private AiReviewQueryService queryService;
    @MockitoBean private CurrentUserResolver currentUserResolver;

    @Test
    @WithMockUser(username = "1")
    @DisplayName("getByJobId_조회 성공_ApiResponse 봉투의 data에 리뷰를 담아 반환한다")
    void getByJobId_found_wrapsReviewInApiResponseData() throws Exception {
        when(currentUserResolver.currentUserId()).thenReturn(1L);
        when(queryService.getByJobId(1L, 5L, "job-1")).thenReturn(new AiReviewResponse(
                "job-1", "MR_REVIEW", 112L, "e66e4e0e", AiReviewJobStatus.COMPLETED,
                Map.of("markdown", "## 리뷰", "data", Map.of()), 921L, null, null));

        mockMvc.perform(get(PATH, 5L, "job-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                // 프런트 계약: 본문은 루트가 아니라 data 아래에 있다.
                .andExpect(jsonPath("$.data.jobId").value("job-1"))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.mrIid").value(112))
                .andExpect(jsonPath("$.data.gitlabNoteId").value(921))
                .andExpect(jsonPath("$.data.review.markdown").value("## 리뷰"));
    }

    @Test
    @WithMockUser(username = "1")
    @DisplayName("getByJobId_존재하지 않는 리뷰_404를 반환한다")
    void getByJobId_notFound_returns404() throws Exception {
        when(currentUserResolver.currentUserId()).thenReturn(1L);
        when(queryService.getByJobId(anyLong(), anyLong(), anyString()))
                .thenThrow(new BusinessException(HttpStatus.NOT_FOUND, "AI 리뷰를 찾을 수 없습니다."));

        mockMvc.perform(get(PATH, 5L, "nope"))
                .andExpect(status().isNotFound());
    }
}
