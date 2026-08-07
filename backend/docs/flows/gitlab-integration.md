# GitLab OAuth 콜백 (공유 인프라)

## 개요

GitLab OAuth 인가 흐름의 진입 → Spring Security → 콜백 처리를 다룬다. GitLab은 SSAFY의
로그인 수단 자체이므로 별도의 "계정 연동(링크)" 플로우는 없다 — 용어는
[`../CONTEXT.md`](../CONTEXT.md) 참조.

| 목적(purpose) | 트리거 엔드포인트 | 콜백 이후 다루는 문서 |
|---|---|---|
| `LOGIN` | `GET /api/auth/oauth/gitlab` (공개) | [`service-authentication.md`](service-authentication.md) |

> **OAuth 경로는 `LOGIN` 하나뿐이다.** 종전에는 워크스페이스 생성용 프로젝트 조회를 위한
> `WORKSPACE_CREATE_DISCOVERY` 목적(`GET /api/workspaces/setup/gitlab/authorize`)이 있었으나
> **삭제되었다.** 로그인 콜백에서 이미 같은 scope의 GitLab 토큰을 쥐고 있으므로, 그것을 폐기한 뒤
> 프로젝트 조회를 위해 OAuth를 다시 타는 것은 아무 것도 얻지 못하는 왕복이었다. 지금은 로그인
> 시점에 워크스페이스 미참여 사용자에게만 토큰을 5분 보관해 setup ticket으로 넘긴다
> ([`service-authentication.md`](service-authentication.md) 5단계).

진입 엔드포인트는 세션에 목적과 시작 시각을 저장한 뒤 `/oauth2/authorization/gitlab`으로 302
리다이렉트한다. 이후는 Spring Security OAuth2 Client의 표준 흐름이다 —
`authorization_code` + **PKCE**(`require-proof-key: true`), scope는
`api,read_api`, client 인증은 `client_secret_post`. `/oauth2/authorization/gitlab`과
`/login/oauth2/code/gitlab`은 Spring Security가 제공하며 우리 코드가 매핑하지 않는다.

## 콜백 처리

```mermaid
sequenceDiagram
    participant Client
    participant EntryController as GitLabLoginController
    participant Session
    participant SpringSecurity as Spring Security
    participant GitLab
    participant SuccessHandler as GitLabOAuthSuccessHandler
    participant FailureHandler as GitLabOAuthFailureHandler

    Client->>EntryController: GET /api/auth/oauth/gitlab
    EntryController->>Session: purpose=LOGIN, startedAt 저장
    EntryController-->>Client: 302 → /oauth2/authorization/gitlab
    Client->>SpringSecurity: 인가 요청
    SpringSecurity->>GitLab: authorization_code + PKCE
    GitLab-->>SpringSecurity: /login/oauth2/code/gitlab 콜백
    SpringSecurity->>SuccessHandler: 인증 성공
    alt purpose=LOGIN
        SuccessHandler-->>Client: 302 → /auth/callback?code=...<br/>(워크스페이스 없으면 &setupTicket=...)
    else 분기 실패 (토큰 불완전 · purpose 불명 등)
        SuccessHandler->>FailureHandler: onAuthenticationFailure 위임
        FailureHandler->>Session: 정리
        FailureHandler-->>Client: 302 → 프론트엔드 콜백?error=gitlab_oauth_failed
    end
```

### 목적 분기 (`GitLabOAuthSuccessHandler`)

- **`LOGIN`** — GitLab access token으로 `GET /api/v4/user`를 조회해 사용자를 찾거나 만들고
  (`GitLabUserAccountService`), 로그인 code를 발급해 `/auth/callback?code=...`로 리다이렉트한다.
  이때 `WorkspaceMemberRepository.findAllByUserId`가 비어 있으면(온보딩 필요) GitLab access
  token을 암호화해 setup ticket으로 Redis에 5분간 저장하고 `&setupTicket=...`을 덧붙인다.
  어느 경우든 Spring Security 쪽 토큰은 `finally`에서 `removeAuthorizedClient`로 폐기한다.
- **그 외 (purpose 없음 · 알 수 없는 값)** — 세션 유실 등으로 목적을 알 수 없으면 특정 흐름으로
  추측해 처리하지 않고 `GitLabIntegrationException`으로 거부한다.

### 실패 처리 (`GitLabOAuthFailureHandler`)

실패 원인을 구분하지 않고 **항상 `/auth/callback?error=gitlab_oauth_failed`로 302 리다이렉트**한다
— 유일한 목적(`LOGIN`)이 브라우저 내비게이션 흐름이라, 콜백 실패에 JSON을 쓰면 사용자가 원시
응답 문서를 보게 되기 때문이다.

## GitLab API 호출

`GitLabApiClient`가 GitLab REST API(`/user`, `/projects`, 토큰 갱신 등)를 호출하는 유일한 통로다
(connect timeout 10초, read timeout 30초).

## 저장된 GitLab AT/RT 사전 갱신 — 현재 비활성

GitLab이 로그인 수단이 되면서 장기 access/refresh token을 저장하지 않는다
([ADR-0005](../adr/0005-gitlab-id-based-login-no-password.md)) — `external_oauth_tokens`에
`GITLAB` 행이 더 이상 생기지 않는다. `GitLabTokenService.getValidAccessToken`(만료 5분 전
사전 갱신)은 **현재 호출부가 없다.** Jira·Notion처럼 장기 토큰을 저장하는 provider가 추가될 때
쓸 참조 구현으로 코드에 남겨져 있다(클래스 Javadoc 참조).

대시보드는 사용자 OAuth 토큰이 아니라 **워크스페이스 Project Access Token**을 쓴다
([ADR-0007](../adr/0007-gitlab-project-access-token-for-dashboard.md),
[`gitlab-access-token.md`](gitlab-access-token.md)).

## 예외

| 상황 | 응답 |
|---|---|
| 세션 purpose 없음/알 수 없음 (세션 유실 등) | 302 리다이렉트(`?error=gitlab_oauth_failed`) |
| OAuth 토큰 응답 불완전, GitLab `/user` 조회 실패·무효 응답 | 302 리다이렉트(동일) |
| RT 갱신 실패·무효 응답 (`GitLabTokenService`, 현재 비활성) | `GitLabIntegrationException` |
| 암호화·복호화 실패 | `OAuthTokenException` |

> `GitLabIntegrationException`과 `OAuthTokenException`은 `GlobalExceptionHandler`에 전용
> 핸들러가 없어 500으로 응답된다 ([`../decisions-later.md`](../decisions-later.md)). 콜백 흐름
> 안에서 발생한 것은 `GitLabOAuthSuccessHandler`가 잡아 실패 리다이렉트로 바꾸므로 이 500은
> 콜백 바깥(예: `GitLabTokenService`가 호출되는 미래 시점)에서만 노출된다.

## 설정

| 키 | 값 |
|---|---|
| `integration.gitlab.base-url` | `https://lab.ssafy.com` |
| `integration.gitlab.api-base-url` | `https://lab.ssafy.com/api/v4` |
| `integration.gitlab.token-uri` | `https://lab.ssafy.com/oauth/token` |
| `integration.oauth-token.encryption-key` | `OAUTH_TOKEN_ENCRYPTION_KEY` (Base64 32바이트) |

- Self-hosted GitLab이므로 provider URI가 `gitlab.com`이 아니다.
- OAuth2 Client 등록(`spring.security.oauth2.client`)과 `integration.gitlab`이
  **client-id/secret을 각각 참조**한다. 같은 환경변수를 쓰지만 설정 경로가 둘이다.

## 관련 문서

- [ADR-0005](../adr/0005-gitlab-id-based-login-no-password.md) — GitLab이 로그인 수단이 된 결정, 장기 토큰 미저장
- [`../erd.md`](../erd.md) — `external_oauth_tokens` 스키마(현재 GitLab 행 없음), `auth:gitlab-setup`/`auth:oauth-login-code` Redis 키
- [`service-authentication.md`](service-authentication.md) — `LOGIN` 목적 콜백 이후: 계정 확보 → code 발급 → SSAFY AT/RT 교환, setup ticket 조건부 발급
- [`workspace-setup.md`](workspace-setup.md) — setup ticket → 프로젝트 발견 → 워크스페이스 생성(PAT 발급 포함)
- [`gitlab-access-token.md`](gitlab-access-token.md) — 워크스페이스 PAT 발급·조회·rotate
