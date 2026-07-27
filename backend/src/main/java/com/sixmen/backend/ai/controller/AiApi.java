package com.sixmen.backend.ai.controller;

import com.sixmen.backend.ai.dto.AiNoticeAnalysisRequest;
import com.sixmen.backend.ai.dto.AiNoticeAnalysisResponse;
import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.global.response.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "AI", description = "AI 공지사항 분석 API")
public interface AiApi {

    @Operation(summary = "공지사항 AI 분석", description = "공지 원문을 GMS(gpt-4.1-nano)로 분석해 중요도/마감/요약/키워드를 추출하고 저장한다. text는 필수이다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "분석 성공", content = @Content(mediaType = "application/json", schema = @Schema(implementation = AiNoticeAnalysisResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "입력값 검증 실패", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authorization Bearer AT가 없거나 유효하지 않은 요청", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "AI 서비스 연동 실패 또는 응답 파싱 실패", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirement(name = "bearerAuth")
    ApiResponse<AiNoticeAnalysisResponse> analyzeNotice(@RequestBody(description = "분석할 공지 본문", required = true, content = @Content(schema = @Schema(implementation = AiNoticeAnalysisRequest.class))) AiNoticeAnalysisRequest request);
}
