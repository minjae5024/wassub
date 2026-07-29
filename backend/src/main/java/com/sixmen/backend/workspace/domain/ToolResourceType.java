package com.sixmen.backend.workspace.domain;

/**
 * 워크스페이스가 연결한 외부 도구 리소스의 종류.
 *
 * <p>도구마다 "워크스페이스와 짝지어지는 대상"의 단위가 다르다. provider와 함께 봐야
 * {@code external_project_id}가 무엇의 ID인지 정해진다.
 */
public enum ToolResourceType {
    /** GitLab 프로젝트 */
    PROJECT,
    /** Jira 보드 */
    BOARD,
    /** Notion 데이터베이스 */
    DATABASE,
    /** Mattermost 채널 */
    CHANNEL
}
