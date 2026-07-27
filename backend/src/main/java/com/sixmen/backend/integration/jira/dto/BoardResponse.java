package com.sixmen.backend.integration.jira.dto;

/**
 * 보드 1건. (프론트엔드-API-명세서 §3.2)
 *
 * @param id          이후 모든 위젯 요청의 {@code boardId}
 * @param name        보드 이름
 * @param projectName 보드가 속한 프로젝트 이름
 */
public record BoardResponse(long id, String name, String projectName) {
}
