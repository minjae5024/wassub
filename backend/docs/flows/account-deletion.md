# 회원 탈퇴 · 워크스페이스 삭제

## 개요

두 삭제 흐름을 다룬다. **워크스페이스 삭제**(`DELETE /api/workspaces/{workspaceId}`, OWNER)와
**회원 탈퇴**(`DELETE /api/me`)다. 회원 탈퇴는 팀장(OWNER)이면 소유 워크스페이스를 함께 지우고,
팀원(MEMBER)이면 참여만 정리한다. 엔드포인트 명세는 Swagger(`@Operation`)가 진실이다.

용어는 [`../CONTEXT.md`](../CONTEXT.md), 스키마는 [`../ERD.md`](../ERD.md)를 참조한다.

## 핵심 원칙

1. **암호화 자산을 남기지 않는다** — 삭제 대상의 GitLab PAT, Jira/Jenkins/Notion 토큰·시크릿,
   Jira 웹훅 토큰까지 모두 제거한다. DB에 유효한 서드파티 토큰이 잔존하면 안 된다.
2. **외부 회수는 트랜잭션 밖, DB 삭제는 트랜잭션 안** — 외부 API 응답을 기다리는 동안 DB 커넥션을
   잡지 않는다. `WorkspaceDeletionService`(외부 회수 조율) ↔ `WorkspaceDataEraser`(`@Transactional`
   DB 삭제), `UserWithdrawalService` ↔ `UserDataEraser`가 같은 방식으로 나뉜다.
3. **GitLab만 엄격, 나머지 도구는 best-effort** — GitLab PAT는 장수명 `api` scope라 회수 실패 시
   삭제를 중단하고 502로 재시도를 요구한다. Jira 웹훅 해지·Notion 토큰 revoke는 실패해도 로그만
   남기고 삭제를 진행한다(웹훅은 곧 만료되고, 로컬 토큰 행은 어차피 삭제한다).

## 도구별 정리 — `WorkspaceResourceCleaner`

각 도구가 자기 자원 정리를 소유한다. `workspace/`가 도구 리포지토리를 직접 알지 않도록
`WorkspaceResourceCleaner` 인터페이스(`workspace/service/`)를 두고, 도구별 구현체를 등록한다.
**새 도구 추가 = 구현체 하나 추가**이며 삭제 서비스·이레이저는 손대지 않는다.

| 구현체 | `releaseExternal` (외부, best-effort) | `eraseData` (로컬 DB, 이레이저 트랜잭션) |
|---|---|---|
| `JiraWorkspaceCleaner` | Atlassian 동적 웹훅 해제(`JiraWebhookClient.delete`) | `jira_workspace_connections`·`jira_issue_events` 삭제 |
| `NotionWorkspaceCleaner` | 토큰 revoke + 연결 행 삭제(`NotionConnectionDisconnectService`) | 템플릿·DB매핑·페이지 스냅샷·문서 이력 삭제 + 연결 행 재확인 삭제 |
| `JenkinsWorkspaceCleaner` | 없음(MVP — Jenkins Credential 원격 삭제는 유보) | `jenkins_connections` 삭제 |

## 워크스페이스 삭제

```mermaid
sequenceDiagram
    participant C as Client (OWNER)
    participant Ctl as WorkspaceController
    participant Del as WorkspaceDeletionService
    participant GL as GitLab
    participant Cl as WorkspaceResourceCleaner[]
    participant Er as WorkspaceDataEraser (@Transactional)

    C->>Ctl: DELETE /api/workspaces/{id}
    Ctl->>Del: delete(userId, workspaceId)
    Del->>Del: requireOwner (아니면 403)
    Del->>GL: 웹훅 삭제 → PAT 회수 (실패 시 502로 중단)
    loop 각 cleaner
        Del->>Cl: releaseExternal (try/catch, 실패는 로그)
    end
    Del->>Er: erase(workspaceId)
    loop 각 cleaner
        Er->>Er: eraseData (도구 테이블 삭제)
    end
    Er->>Er: 후보·연결·멤버·워크스페이스 삭제
    Ctl-->>C: 200
```

## 회원 탈퇴

```mermaid
sequenceDiagram
    participant C as Client
    participant Ctl as CurrentUserController
    participant W as UserWithdrawalService
    participant Del as WorkspaceDeletionService
    participant Er as UserDataEraser (@Transactional)
    participant R as Redis

    C->>Ctl: DELETE /api/me
    Ctl->>W: withdraw(userId)
    W->>Del: ownedWorkspaceIds(userId)
    loop 소유 워크스페이스마다
        W->>Del: delete(userId, workspaceId)  (위 워크스페이스 삭제 흐름 전체)
    end
    W->>Er: erase(userId)
    Er->>Er: 후보(GitLab id)·멤버십·도구계정·OAuth토큰·사용자 삭제
    W->>R: Refresh Token 삭제
    Ctl-->>C: 200
```

- **팀원(MEMBER)**: 소유 워크스페이스가 없으므로 cascade 없이 사용자 데이터만 정리한다. 참여하던
  워크스페이스는 그대로 유지되고 멤버십만 사라진다.
- **팀장(OWNER)**: 소유 워크스페이스를 통째로(외부 자원 회수 포함) 먼저 삭제한 뒤 사용자 데이터를
  지운다.

## 부분 실패

cascade 도중 한 워크스페이스가 `GITLAB_CLEANUP_FAILED`(502)로 중단되면, 앞서 삭제된 워크스페이스와
아직 남은 사용자 데이터는 각자 트랜잭션 경계다. 사용자가 재시도하면 남은 것부터 이어서 삭제되어
사실상 멱등하게 수렴한다.

## 예외

| 상황 | 응답 |
|---|---|
| 미인증 | 401 |
| 워크스페이스 삭제 요청자가 OWNER 아님 | 403 |
| 삭제 대상 워크스페이스 없음 | 404 |
| GitLab 자원 회수 실패 | 502 (`GITLAB_CLEANUP_FAILED`) — 삭제 중단, 재시도 |
| 도구(Jira/Notion) 외부 회수 실패 | 삭제 계속(로그만) |

## 관련 문서

- [`../architecture/overview.md`](../architecture/overview.md) — 워크스페이스·연동 패키지 경계
- [`../adr/0007-gitlab-project-access-token-for-dashboard.md`](../adr/0007-gitlab-project-access-token-for-dashboard.md) — PAT 회수를 엄격하게 다루는 이유
- [`../decisions-later.md`](../decisions-later.md) — Jenkins Credential 원격 삭제 유보
