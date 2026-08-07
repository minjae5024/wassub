package com.sixmen.backend.ai.notice.controller;

import com.sixmen.backend.ai.notice.dto.NoticeAnalysisResponse;
import com.sixmen.backend.ai.notice.dto.NoticeAnalysisResultRequest;
import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.global.response.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@Tag(name = "AI Notice", description = "공지 AI 분석 결과 API")
public interface NoticeAnalysisApi {

    @Operation(summary = "공지 분석 결과 반영", description = "AI 서버가 백그라운드 분석 완료 후 호출한다. status가 FAILED면 나머지 필드는 전부 null이다. X-Internal-Api-Key 헤더가 필요하다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "반영 성공", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "요청값 검증 실패", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "X-Internal-Api-Key 불일치", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "대상 분석 이력 없음", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirements({})
    ApiResponse<Void> applyResult(
            @Parameter(description = "공지 분석 id") Long id,
            @RequestBody(description = "분석 결과", required = true, content = @Content(schema = @Schema(implementation = NoticeAnalysisResultRequest.class))) NoticeAnalysisResultRequest request
    );

    @Operation(summary = "공지 분석 단건 조회", description = "프론트가 폴링한다. status가 PENDING이면 계속 폴링하고, SUCCESS/FAILED면 멈춘다. Authorization Bearer AT가 필요하다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(mediaType = "application/json", schema = @Schema(implementation = NoticeAnalysisResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "인증 실패", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "대상 분석 이력 없음", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    ApiResponse<NoticeAnalysisResponse> getById(@Parameter(description = "공지 분석 id") Long id);

    @Operation(summary = "공지 분석 이력 목록 조회", description = "로그인 사용자가 속한 워크스페이스의 반(classNumber) 기준으로 전체공지 + 반공지를 시간순으로 함께 반환한다. 워크스페이스에 참여하지 않았거나 워크스페이스의 반이 설정되지 않은 사용자는 전체공지만 조회된다. 페이징 없이 단순 리스트로 반환한다. Authorization Bearer AT가 필요하다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "인증 실패", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    ApiResponse<List<NoticeAnalysisResponse>> getForCurrentUser(@AuthenticationPrincipal Long userId);
}
