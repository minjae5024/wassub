package com.sixmen.backend.ai.notice.controller;

import com.sixmen.backend.ai.notice.dto.NoticeAnalysisResponse;
import com.sixmen.backend.ai.notice.dto.NoticeAnalysisResultRequest;
import com.sixmen.backend.ai.notice.service.NoticeAnalysisService;
import com.sixmen.backend.global.response.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai/notices")
@RequiredArgsConstructor
public class NoticeAnalysisController implements NoticeAnalysisApi {

    private final NoticeAnalysisService noticeAnalysisService;

    @Override
    @PatchMapping("/{id}")
    public ApiResponse<Void> applyResult(@PathVariable Long id, @Valid @RequestBody NoticeAnalysisResultRequest request) {
        noticeAnalysisService.applyResult(id, request);
        return ApiResponse.empty();
    }

    @Override
    @GetMapping("/{id}")
    public ApiResponse<NoticeAnalysisResponse> getById(@PathVariable Long id) {
        return ApiResponse.success(noticeAnalysisService.getById(id));
    }

    @Override
    @GetMapping
    public ApiResponse<List<NoticeAnalysisResponse>> getForCurrentUser(@AuthenticationPrincipal Long userId) {
        return ApiResponse.success(noticeAnalysisService.getForCurrentUser(userId));
    }
}
