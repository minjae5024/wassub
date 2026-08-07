# 워크스페이스 GitLab PAT 발급 · 조회 · rotate

## 개요

대시보드가 GitLab을 읽는 데 쓰는 **워크스페이스 Project Access Token(PAT)** 의 수명주기를 다룬다.
PAT는 워크스페이스당 1개이며 `workspace_tool_connections`에 암호화 보관된다. 사용자 OAuth
토큰은 쓰지 않는다 ([ADR-0007](../adr/0007-gitlab-project-access-token-for-dashboard.md)).

진입점은 둘이다.

| 엔드포인트 | 권한 | 목적 |
|---|---|---|
| `GET /api/workspaces/{workspaceId}/gitlab/access-token` | OWNER · MEMBER | 만료일과 활성 여부 조회 |
| `POST /api/workspaces/{workspaceId}/gitlab/access-token/rotate` | **OWNER 전용** | 새 PAT로 회전 |

발급은 전용 엔드포인트가 없다 — 워크스페이스 생성 트랜잭션 안에서 함께 일어난다
([`workspace-setup.md`](workspace-setup.md) §2).

## 수명주기

```text
발급         워크스페이스 생성 시 (WorkspaceSetupService.create) · 유효기간 21일
  ↓
사용         대시보드 조회마다 복호화 (WorkspaceGitLabContextService)
  ↓
만료 임박     GET .../access-token 의 expiresAt 으로 프론트가 판단
  ↓
rotate       OWNER가 호출 · 만료일이 21일로 재설정
  ↓
만료 초과     self/rotate 인증이 불가 → 해당 워크스페이스 대시보드 복구 불가
```

발급 파라미터는 `WorkspaceSetupService`의 상수다.

| 항목 | 값 |
|---|---|
| 이름 | `wassub-dashboard` |
| scope | `["api", "self_rotate"]` |
| `access_level` | `40` (Maintainer) |
| 만료 | `LocalDate.now(UTC) + 21일` (`GitLabAccessTokenService.TOKEN_VALIDITY_DAYS`) |

## 상태 조회

```mermaid
sequenceDiagram
    participant Client
    participant Controller as GitLabAccessTokenController
    participant Service as GitLabAccessTokenService
    participant WorkspaceRepo as WorkspaceRepository
    participant MemberRepo as WorkspaceMemberRepository
    participant ConnRepo as WorkspaceToolConnectionRepository

    Client->>Controller: GET .../gitlab/access-token (AT 필요)
    Controller->>Service: getStatus(userId, workspaceId)
    Service->>WorkspaceRepo: findById(workspaceId)
    alt 없음
        Service-->>Client: 404 (WORKSPACE_NOT_FOUND)
    else 있음
        Service->>MemberRepo: existsByWorkspaceIdAndUserId
        alt 멤버 아님
            Service-->>Client: 403 (NOT_MEMBER)
        else 멤버
            Service->>ConnRepo: findByWorkspaceIdAndProvider(workspaceId, GITLAB)
            alt 연결 없음 · accessTokenId 또는 암호문 없음
                Service-->>Client: 409 (GITLAB_NOT_CONNECTED)
            else PAT 있음
                Service->>Service: active = !isAccessTokenExpired(now)
                Service-->>Client: 200 {accessTokenId, expiresAt, active}
            end
        end
    end
```

### 단계

1. **워크스페이스·멤버십 확인** — 조회는 OWNER/MEMBER 모두 허용하므로 역할을 보지 않고
   `existsByWorkspaceIdAndUserId`만 쓴다.
2. **PAT 존재 확인** — 연결이 있어도 `accessTokenId`나 `encryptedAccessToken`이 없으면
   `GITLAB_NOT_CONNECTED`로 거부한다. PAT 없이 만들어진 워크스페이스를 정상으로 취급하지 않는다.
3. **활성 여부 계산** — `active`는 `accessTokenExpiresAt`과 현재 시각 비교 결과다.
   **토큰을 복호화하지 않는다** — 상태 조회는 암호문을 건드릴 필요가 없다.

> **만료된 PAT도 200으로 응답한다** (`active: false`). 대시보드 조회는 같은 상황에서
> `ACCESS_TOKEN_EXPIRED`(409)로 거부하므로 두 엔드포인트의 응답이 비대칭이다. 상태 화면은
> 만료를 "오류"가 아니라 "표시할 상태"로 다뤄야 한다.

## rotate

```mermaid
sequenceDiagram
    participant Client
    participant Controller as GitLabAccessTokenController
    participant Service as GitLabAccessTokenService
    participant MemberRepo as WorkspaceMemberRepository
    participant ConnRepo as WorkspaceToolConnectionRepository
    participant Cipher as OAuthTokenCipher
    participant ApiClient as GitLabApiClient
    participant GitLab

    Client->>Controller: POST .../gitlab/access-token/rotate (AT 필요)
    Controller->>Service: rotate(userId, workspaceId)
    Service->>MemberRepo: findByWorkspaceIdAndUserId
    alt 멤버 아님
        Service-->>Client: 403 (NOT_MEMBER)
    else role != OWNER
        Service-->>Client: 403 (NOT_OWNER)
    else OWNER
        Service->>ConnRepo: findByWorkspaceIdAndProvider(workspaceId, GITLAB)
        alt 암호문 없음
            Service-->>Client: 409 (GITLAB_NOT_CONNECTED)
        else 있음
            Service->>Cipher: decrypt(암호문)
            Cipher-->>Service: 현재 PAT
            Service->>ApiClient: rotateProjectAccessToken(현재 PAT, projectId, 오늘+21일)
            ApiClient->>GitLab: POST /projects/{id}/access_tokens/self/rotate
            Note over ApiClient,GitLab: 인증에 쓰는 토큰이 곧 회전 대상이다.<br/>만료된 PAT면 GitLab이 거절한다.
            GitLab-->>ApiClient: 새 토큰 (원문 포함)
            ApiClient-->>Service: GitLabProjectAccessToken
            Service->>Cipher: encrypt(새 토큰)
            Service->>ConnRepo: rotateAccessToken(새 id, 새 암호문, 새 만료) + save
            Service-->>Client: 200 {accessTokenId, expiresAt, rotated:true}
        end
    end
```

### 단계

1. **OWNER 검증** — 조회와 달리 역할이 필요하므로 `findByWorkspaceIdAndUserId`로 멤버를 가져와
   `role != OWNER`면 `NOT_OWNER`로 거부한다. GitLab 호출 전에 끝난다.
2. **현재 PAT 복호화** — `externalProjectId`를 `long`으로 파싱해 GitLab 호출에 쓴다.
3. **self/rotate 호출** — 요청 인증 헤더에 담는 토큰이 회전 대상 자신이다. 그래서 `token_id`가
   필요 없다.
4. **재암호화 후 갱신** — `rotateAccessToken(id, 암호문, 만료)`으로 세 컬럼을 함께 바꾼다.
   `expiresAt`은 GitLab이 응답한 날짜를 UTC 자정 기준 `Instant`로 변환해 저장한다.
5. **메타데이터만 반환** — 새 토큰 원문은 응답에 담기지 않는다.

> **서비스는 만료를 사전 차단하지 않는다.** 저장된 PAT가 이미 만료됐어도 복호화하고 GitLab을
> 호출한다. 거절은 GitLab이 한다. 이 동작은 `GitLabAccessTokenServiceTest`가 고정하고 있다.

## 부작용: 봇 멤버

PAT를 발급할 때마다 GitLab이 `project_<id>_bot_<hash>` 사용자를 만들어 프로젝트 멤버에 추가한다.
그래서 `GET /api/workspaces/{workspaceId}/gitlab/members` 응답에 사람이 아닌 멤버가 섞인다.
멤버 목록을 사람에게 보여주는 화면은 이 계정을 걸러야 한다
([ADR-0007](../adr/0007-gitlab-project-access-token-for-dashboard.md) 결과 참조).

## 예외

| 상황 | 응답 |
|---|---|
| AT 없이 호출 | 401 |
| 워크스페이스 없음 | 404 (`WORKSPACE_NOT_FOUND`) |
| 워크스페이스 멤버 아님 | 403 (`NOT_MEMBER`) |
| MEMBER가 rotate 시도 | 403 (`NOT_OWNER`) |
| GitLab 연결 없음, 또는 연결은 있으나 PAT 미저장 | 409 (`GITLAB_NOT_CONNECTED`) |
| GitLab rotate 실패·응답 무효 | 500 — `GitLabIntegrationException`에 전용 핸들러가 없다 ([`../decisions-later.md`](../decisions-later.md)) |
| PAT 복호화 실패 | `OAuthTokenException` → 500 |

> 만료된 PAT 자체는 예외가 아니다. 조회는 `active:false`로 200, 대시보드 조회는 409다.

## 관련 문서

- [ADR-0007](../adr/0007-gitlab-project-access-token-for-dashboard.md) — PAT를 쓰는 근거, 검토한 대안, 감수한 제약
- [`workspace-setup.md`](workspace-setup.md) — 발급 시퀀스(워크스페이스 생성 §2)
- [`gitlab-dashboard.md`](gitlab-dashboard.md) — PAT를 사용하는 조회 흐름과 거부 사유 표
- [`../decisions-later.md`](../decisions-later.md) — 만료 후 복구 경로 부재, 고아 PAT 정리
