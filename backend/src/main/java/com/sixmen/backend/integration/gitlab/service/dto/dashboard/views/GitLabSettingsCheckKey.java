package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

/**
 * 설정 점검 항목. 한국어 문구는 클라이언트가 이 key로 매핑한다 — 서버는 판정만 내린다.
 *
 * <p>선언 순서가 화면 표시 순서다. 저장소 설정 → 공개 범위 → 토큰 → MR 설정 순으로, 클라이언트가
 * 다시 정렬할 필요가 없다.
 */
public enum GitLabSettingsCheckKey {

    /** 기본 브랜치가 보호되는가. */
    DEFAULT_BRANCH_PROTECTED,

    /** develop이 있으면 보호되는가. **없으면 통과**로 본다 — 이 팀의 규칙이 아닐 수 있다. */
    DEVELOP_BRANCH_PROTECTED,

    /** 보호 브랜치 규칙이 하나라도 있는가. */
    PROTECTED_BRANCH_RULES,

    /** 비공개 저장소인가. */
    PRIVATE_VISIBILITY,

    /** 아카이브되지 않았는가. */
    NOT_ARCHIVED,

    /** PAT가 활성이고 만료가 7일 넘게 남았는가. */
    ACCESS_TOKEN_HEALTHY,

    /** MR 설명 템플릿이 있는가. */
    MR_TEMPLATE,

    /** 모든 스레드 해결 후 머지 옵션이 켜져 있는가. */
    DISCUSSIONS_MUST_RESOLVE,

    /** 머지 후 source 브랜치 삭제 옵션이 켜져 있는가. */
    REMOVE_SOURCE_BRANCH
}
