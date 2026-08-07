# GitLab Dashboard Flow

## 목적

워크스페이스에 연결된 GitLab 프로젝트를 읽기 전용 대시보드 API로 조회하는 요청 흐름과 책임 경계를 정리한다.

## 요청 흐름

```text
Client
-> Dashboard Controller
-> WorkspaceGitLabContextService
-> workspace/member/connection repositories + OAuthTokenCipher
-> feature service
-> GitLab dashboard client
-> GitLab API
-> filtered DTO
-> ApiResponse
```

1. 클라이언트는 `/api/workspaces/{workspaceId}/gitlab/**` 경로로 서비스 JWT와 함께 요청한다.
2. Controller는 `workspaceId`, path variable, query record를 검증하고 feature service로 위임한다.
3. `WorkspaceGitLabContextService`는 워크스페이스 존재 여부, 멤버십, GitLab 연결을 확인한 뒤
   `workspace_tool_connections`에 저장된 **워크스페이스 Project Access Token**을
   `OAuthTokenCipher`로 복호화해 반환한다. 사용자 OAuth 토큰은 쓰지 않는다
   ([ADR-0007](../adr/0007-gitlab-project-access-token-for-dashboard.md)).
   PAT가 만료됐으면 `ACCESS_TOKEN_EXPIRED`(409)로 거부한다 —
   발급·rotate는 [`gitlab-access-token.md`](gitlab-access-token.md) 참조.
4. Feature service는 context의 `projectId`와 `accessToken`만 사용해 dashboard client를 호출한다.
5. Dashboard client만 `RestClient`로 GitLab HTTP를 호출하고, provider 오류를 안전한 대시보드 예외로 바꾼다.
6. Mapper는 raw client record를 endpoint별 service DTO로 변환한다.
7. Controller는 DTO를 `ApiResponse.data`에 담아 반환한다.

## Endpoint 그룹

### Project (4)

- `GET /api/workspaces/{workspaceId}/gitlab/project`
- `GET /api/workspaces/{workspaceId}/gitlab/languages`
- `GET /api/workspaces/{workspaceId}/gitlab/members`
- `GET /api/workspaces/{workspaceId}/gitlab/events`

### Repository (7)

- `GET /api/workspaces/{workspaceId}/gitlab/commits`
- `GET /api/workspaces/{workspaceId}/gitlab/commits/{sha}`
- `GET /api/workspaces/{workspaceId}/gitlab/commits/{sha}/diff`
- `GET /api/workspaces/{workspaceId}/gitlab/commits/{sha}/merge-requests`
- `GET /api/workspaces/{workspaceId}/gitlab/commits/{sha}/statuses`
- `GET /api/workspaces/{workspaceId}/gitlab/branches`
- `GET /api/workspaces/{workspaceId}/gitlab/protected-branches`

### Merge Request (3)

- `GET /api/workspaces/{workspaceId}/gitlab/merge-requests`
- `GET /api/workspaces/{workspaceId}/gitlab/merge-requests/{iid}`
- `GET /api/workspaces/{workspaceId}/gitlab/merge-requests/{iid}/changes`

> 같은 `/gitlab` 경로 아래 PAT 상태 조회·rotate 엔드포인트 2개가 더 있다. 읽기 전용 조회가
> 아니라 토큰 수명주기 관리이므로 [`gitlab-access-token.md`](gitlab-access-token.md)에서 다룬다.

## 책임 요약

- `WorkspaceGitLabContextService`: 워크스페이스 접근 권한과 GitLab project context 해석
- `GitLab*DashboardService`: endpoint별 use case 조합과 기본 page/size 적용
- `GitLab*DashboardClient`: GitLab URL 구성, 인증 헤더, pagination header, provider 오류 분류
- `GitLab*DashboardMapper`: raw record를 공개 DTO 계약으로 변환
- `GlobalExceptionHandler`: 대시보드 access/api 예외를 403, 404, 409, 429, 502, 503으로 고정 매핑

## 접근 거부 사유 (`GitLabDashboardAccessException.Reason`)

| 사유 | 의미 | 응답 |
|---|---|---|
| `WORKSPACE_NOT_FOUND` | 워크스페이스가 없음 | 404 |
| `NOT_MEMBER` | 워크스페이스 멤버가 아님 | 403 |
| `NOT_OWNER` | OWNER 전용 작업(PAT rotate)을 MEMBER가 시도 | 403 |
| `GITLAB_NOT_CONNECTED` | GitLab 연결이 없거나 PAT가 저장되지 않음 | 409 |
| `ACCESS_TOKEN_EXPIRED` | 워크스페이스 PAT 만료 — OWNER의 rotate 필요 | 409 |
| `REAUTH_REQUIRED` | PAT 복호화 실패 등 토큰을 사용할 수 없는 그 외 상태 | 409 |

## 관련 문서

- [ADR-0007](../adr/0007-gitlab-project-access-token-for-dashboard.md) — 대시보드가 PAT를 쓰는 근거
- [`gitlab-access-token.md`](gitlab-access-token.md) — PAT 발급·조회·rotate
