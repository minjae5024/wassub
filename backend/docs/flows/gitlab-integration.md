# GitLab 계정 연동 (OAuth2)

## 개요

로그인된 사용자가 자신의 SSAFY GitLab(`https://lab.ssafy.com`) 계정을 연동한다.
로그인 수단이 아니라 **GitLab API 호출 권한을 얻는 것**이다. 연동 결과로 받은 외부 도구
access/refresh token은 암호화해 `external_oauth_tokens`에 보관한다.

용어(외부 도구 토큰 / Provider)는 [`../CONTEXT.md`](../CONTEXT.md) 참조.
스키마는 [`../erd.md`](../erd.md) 참조.

## 연동 시작 → 저장

Spring Security OAuth2 Client의 표준 흐름 위에 **세션 기반 사용자 컨텍스트 전달**을 얹은 구조다.
`/oauth2/authorization/gitlab`과 `/login/oauth2/code/gitlab`은 Spring Security가 제공하며
우리 코드가 매핑하지 않는다.

```mermaid
sequenceDiagram
    participant Client
    participant GitLabOAuthController as Controller
    participant Session
    participant SpringSecurity as Spring Security
    participant GitLab
    participant SuccessHandler as GitLabOAuthSuccessHandler
    participant GitLabApiClient
    participant DB

    Client->>Controller: GET /api/integrations/gitlab/connect (AT 필요)
    Controller->>Session: userId, startedAt 저장
    Controller-->>Client: 302 → /oauth2/authorization/gitlab
    Client->>SpringSecurity: 인가 요청
    SpringSecurity->>GitLab: authorization_code + PKCE
    GitLab-->>SpringSecurity: /login/oauth2/code/gitlab 콜백
    SpringSecurity->>SuccessHandler: 인증 성공
    SuccessHandler->>Session: userId, startedAt 검증 (5분 TTL)
    SuccessHandler->>GitLabApiClient: GET /user (AT)
    GitLabApiClient-->>SuccessHandler: GitLabUser(id, username)
    SuccessHandler->>DB: 기존 연동 조회 + 계정 중복 검사
    SuccessHandler->>DB: 저장 또는 rotate (AT/RT 암호화)
    SuccessHandler->>Session: 컨텍스트 정리
    SuccessHandler-->>Client: 200 ApiResponse
```

### 단계

1. **연동 시작** — `GET /api/integrations/gitlab/connect`. 서비스 AT가 필요하다.
   `@AuthenticationPrincipal`로 얻은 `userId`와 현재 시각을 세션에 저장하고
   `/oauth2/authorization/gitlab`으로 302 리다이렉트한다.
2. **인가** — Spring Security가 `authorization_code` + **PKCE**(`require-proof-key: true`)로
   GitLab 인가를 진행한다. scope는 `api,read_api`,
   client 인증은 `client_secret_post`.
3. **세션 검증** — 콜백 시점에 세션의 `userId`가 있어야 하고, 시작 후 **5분 이내**여야 한다.
   둘 중 하나라도 실패하면 연동을 중단한다.
4. **토큰 완전성 검증** — access token, refresh token, **만료 시각**이 모두 있어야 한다.
   하나라도 없으면 실패로 처리한다.
5. **GitLab 사용자 조회** — `GET /api/v4/user`로 외부 계정 ID를 얻는다.
   응답의 `id`가 0 이하면 무효로 본다.
6. **계정 중복 검사** — `(provider, provider_id)`로 조회해 **다른 서비스 사용자에게 이미
   연결된 GitLab 계정이면 거부**한다.
7. **저장** — 기존 연동이 없으면 신규 저장, 있으면 `rotate()`로 같은 row를 갱신한다.
   AT/RT는 `OAuthTokenCipher`로 암호화한다.
8. **정리** — 세션의 연동 컨텍스트를 제거하고 200 `ApiResponse`를 직접 write한다.

> 세션을 사용하므로 이 흐름은 `SessionCreationPolicy.IF_REQUIRED`에 의존한다
> ([ADR-0001](../adr/0001-authentication-and-oauth-state.md)).
> 다중 인스턴스로 확장하려면 OAuth state·세션의 Redis 이전이 선행되어야 한다.

## Access Token 사용 (자동 갱신)

GitLab API를 호출하려는 코드는 `GitLabTokenService.getValidAccessToken(userId)`를 통해
유효한 AT를 얻는다. 갱신은 이 안에서 처리되므로 호출부가 만료를 신경 쓰지 않는다.

```mermaid
sequenceDiagram
    participant Caller as 호출부
    participant GitLabTokenService as TokenService
    participant DB
    participant GitLab

    Caller->>TokenService: getValidAccessToken(userId)
    TokenService->>DB: findByUserIdAndProvider
    alt 연동 없음
        TokenService-->>Caller: GitLabIntegrationException
    else 만료 5분 이상 남음
        TokenService-->>Caller: 복호화한 AT
    else 만료 임박 또는 만료됨
        TokenService->>GitLab: POST token (grant_type=refresh_token)
        GitLab-->>TokenService: 새 AT/RT
        TokenService->>DB: rotate + saveAndFlush
        TokenService-->>Caller: 새 AT
    end
```

### 단계

1. **조회** — 연동이 없으면 `GitLabIntegrationException`.
2. **만료 판단** — 만료 시각까지 **5분 넘게 남았으면** 저장된 AT를 복호화해 그대로 반환한다.
3. **갱신** — 임박했거나 만료됐으면 RT로 GitLab 토큰 엔드포인트를 호출한다.
   응답의 `expires_in`이 0 이하이거나 AT/RT가 비어 있으면 무효로 본다.
4. **저장** — 같은 row에 `rotate()` 후 `saveAndFlush`. 저장이 실패하면 재연동이 필요하다
   (`"GitLab token persistence failed; re-link required"`).

> **동시 갱신 조율은 의도적으로 미구현이다.** 같은 사용자에 대해 갱신이 동시에 일어나면
> 마지막 쓰기가 이긴다. 실제 필요가 측정될 때까지 미룬다 (코드 주석 명시).

## 예외

| 상황 | 응답 |
|---|---|
| AT 없이 `/connect` 호출 | 401 |
| 세션 컨텍스트 없음 / 5분 초과 | 502 `GitLab OAuth 연동에 실패했습니다.` |
| 토큰 응답 불완전 (AT·RT·만료 누락) | 502 (동일 메시지) |
| GitLab `/user` 조회 실패·무효 응답 | 502 (동일 메시지) |
| 이미 다른 사용자에게 연결된 GitLab 계정 | 502 (동일 메시지) |
| 연동 없이 AT 요구 | `GitLabIntegrationException` |
| RT 갱신 실패·무효 응답 | `GitLabIntegrationException` |
| 암호화·복호화 실패 | `OAuthTokenException` |

> 연동 흐름의 실패는 **원인을 구분하지 않고 502 + 동일 메시지**로 응답한다.
> 원인은 서버 로그(`log.warn`)에만 남는다. 외부에 실패 이유를 노출하지 않는 설계다.
> `GitLabIntegrationException`과 `OAuthTokenException`은 `GlobalExceptionHandler`에
> 전용 핸들러가 없어 500으로 응답된다 ([`../decisions-later.md`](../decisions-later.md)).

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

- [ADR-0001](../adr/0001-authentication-and-oauth-state.md) — 세션 기반 OAuth2 흐름 유지
- [`../erd.md`](../erd.md) — `external_oauth_tokens` 스키마와 unique 제약
- [`service-authentication.md`](service-authentication.md) — 우리 서비스의 AT/RT (별개 개념)
