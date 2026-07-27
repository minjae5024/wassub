package com.sixmen.backend.ai.controller;

import com.sixmen.backend.ai.dto.AiNoticeAnalysisRequest;
import com.sixmen.backend.ai.dto.AiNoticeAnalysisResponse;
import com.sixmen.backend.ai.service.AiNoticeAnalysisService;
import com.sixmen.backend.global.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController implements AiApi {

    private final AiNoticeAnalysisService aiNoticeAnalysisService;

    @Override
    @PostMapping("/notices")
    public ApiResponse<AiNoticeAnalysisResponse> analyzeNotice(@Valid @RequestBody AiNoticeAnalysisRequest request) {
        return ApiResponse.success(aiNoticeAnalysisService.analyze(request.text()));
    }
}
