package com.sixmen.backend.workspace.service;

/**
 * 워크스페이스 삭제 시 특정 외부 도구(Jira·Jenkins·Notion 등)에 종속된 자원을 정리한다.
 *
 * <p>각 도구가 자기 테이블·외부 자원 정리를 소유하고, 워크스페이스 삭제 흐름은 등록된 구현체를
 * 모두 호출한다. 새 도구 추가 = 구현체 하나 추가이며 삭제 서비스/이레이저는 손대지 않는다.
 *
 * <p>정리는 두 단계로 나뉜다. <b>외부 호출은 트랜잭션 밖</b>(외부 응답 대기 동안 DB 커넥션을 잡지
 * 않기 위해)에서 best-effort로, <b>로컬 DB 삭제는 이레이저의 트랜잭션 안</b>에서 원자적으로 한다.
 */
public interface WorkspaceResourceCleaner {

    /**
     * 외부 도구에 등록된 자원(웹훅·토큰 등)을 회수한다. best-effort — 호출부가 예외를 잡아 로그만 남기고
     * 삭제를 계속한다. 사용자가 탈퇴/삭제하려는데 외부 API 장애로 막히면 안 되기 때문이다.
     */
    default void releaseExternal(Long workspaceId) {
    }

    /** 이 도구가 워크스페이스 단위로 보관한 로컬 DB 행을 삭제한다. 이레이저 트랜잭션 안에서 실행된다. */
    void eraseData(Long workspaceId);
}
