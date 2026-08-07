package com.sixmen.backend.integration.jira.dto;

/**
 * 보드 1건. (프론트엔드-API-명세서 §3.2)
 *
 * <p>JSON 키는 <b>{@code boardId}</b>다 — 프론트 명세·다운스트림 경로({@code /boards/{boardId}/…})와
 * 이름을 일치시킨다.
 *
 * @param boardId     이후 모든 위젯 요청의 boardId
 * @param name        보드 이름
 * @param projectName 보드가 속한 프로젝트 이름
 */
public record BoardResponse(long boardId, String name, String projectName) {
}
