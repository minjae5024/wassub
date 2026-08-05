package com.sixmen.backend.ai.review.controller;

import com.sixmen.backend.ai.review.dto.AiReviewResponse;
import com.sixmen.backend.ai.review.service.AiReviewQueryService;
import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.global.security.CurrentUserResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 프런트용 AI 리뷰 조회.
 *
 * <p>내부 API({@code /internal/ai-review/**})와 <b>클래스를 분리</b>한다 — 이쪽은 JWT + 멤버십,
 * 저쪽은 내부 키로 인증 체계가 다르다. 인가는 URL 경로로 판단되므로 섞으면 구분이 흐려진다.
 */
@Tag(name = "AI 리뷰")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/ai-reviews")
@RequiredArgsConstructor
public class AiReviewController {

    private final CurrentUserResolver currentUserResolver;
    private final AiReviewQueryService queryService;

    @Operation(summary = "AI 리뷰 결과 조회",
            description = "ai.review.completed SSE를 받은 뒤 jobId로 본문을 가져온다. "
                    + "SSE를 놓치거나 새로 접속해도 같은 결과를 조회할 수 있다.")
    @GetMapping("/{jobId}")
    public ApiResponse<AiReviewResponse> getByJobId(@PathVariable Long workspaceId, @PathVariable String jobId) {
        return ApiResponse.success(
                queryService.getByJobId(currentUserResolver.currentUserId(), workspaceId, jobId));
    }
}
