package com.sixmen.backend.ai.review.client.dto;

import java.util.Map;

/**
 * ① FastAPI 작업 접수 요청 본문 ({@code POST /internal/ai/jobs}).
 *
 * <p><b>PAT를 싣지 않는다.</b> 메타데이터만 보내고, FastAPI worker가 작업을 점유한 직후
 * credential API(②)로 따로 받아간다 — 대기 중인 job에 자격증명이 결부되지 않게 하기 위함이다.
 */
public record AiJobDispatchRequest(
        String jobId,
        String jobType,
        Long workspaceId,
        Map<String, Object> target
) {
}
