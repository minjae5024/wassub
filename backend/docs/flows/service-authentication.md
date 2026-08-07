# 서비스 인증 (GitLab 로그인 · 재발급 · 로그아웃)

## 개요

우리 서비스 자체의 인증 흐름. `/api/auth/**`에서 AT/RT를 발급·검증·폐기한다.
이메일·비밀번호 로그인·회원가입은 없다 — **GitLab 계정으로만 로그인**하며,
GitLab의 숫자 사용자 ID로 SSAFY 내부 사용자(`users.id`)를 찾거나 새로 만든다.

용어(AT/RT/Rotation)는 [`../CONTEXT.md`](../CONTEXT.md) 참조.
JWT + 세션 조합의 근거는 [ADR-0001](../adr/0001-authentication-and-oauth-state.md),
RT를 Redis에 둔 근거는 [ADR-0002](../adr/0002-refresh-token-redis-storage.md),
이메일·비밀번호 대신 GitLab ID로 로그인하는 근거는 [ADR-0005](../adr/0005-gitlab-id-based-login-no-password.md).
GitLab 계정 연결 방식은 [`../erd.md`](../erd.md)의 `user_tool_accounts` 참조.

## 토큰 발급 (GitLab 로그인)

GitLab OAuth 진입/콜백 자체는 [`gitlab-integration.md`](gitlab-integration.md) 참조 — 이 섹션은
`GitLabOAuthSuccessHandler`가 `LOGIN` 목적으로 분기한 **이후**, 내부 사용자 확보부터 SSAFY
AT/RT 교환까지를 다룬다. `AuthService.issueTokens(User)`는 HTTP 엔드포인트가 아니라
`OAuthExchangeController`가 code 소비 후 호출하는 서버 내부 API다.

```mermaid
sequenceDiagram
    participant GitLab
    participant SuccessHandler as GitLabOAuthSuccessHandler
    participant AccountService as GitLabUserAccountService
    participant AccountWriter as GitLabUserAccountWriter
    participant CodeService as OAuthLoginCodeService
    participant Redis
    participant Client as 프론트엔드
    participant ExchangeController as OAuthExchangeController
    participant AuthService

    GitLab-->>SuccessHandler: OAuth 인증 성공 (purpose=LOGIN)
    SuccessHandler->>AccountService: findOrCreate(GitLabUser)
    AccountService->>AccountService: (GITLAB, instance_id, provider_user_id) 조회
    alt 기존 계정
        AccountService->>AccountWriter: refreshExisting (REQUIRES_NEW)
        AccountWriter-->>AccountService: 기존 User, 프로필 스냅샷 갱신
    else 신규 계정
        AccountService->>AccountWriter: createNew (REQUIRES_NEW)
        AccountWriter-->>AccountService: User + UserToolAccount 저장
        Note over AccountWriter: unique 제약 위반 시 rollback 후<br/>refreshExisting으로 승자 계정을 다시 조회
    end
    AccountService-->>SuccessHandler: User
    SuccessHandler->>CodeService: issue(user.getId())
    CodeService->>Redis: SET auth:oauth-login-code:{hash(code)} = userId (TTL 60초)
    SuccessHandler->>SuccessHandler: findAllByUserId(userId) — 워크스페이스 참여 여부
    alt 워크스페이스 있음
        SuccessHandler-->>Client: 302 → /auth/callback?code=...
    else 워크스페이스 없음 (온보딩 필요)
        SuccessHandler->>Redis: SET auth:gitlab-setup:{hash(ticket)} = userId:암호화된 GitLab AT (TTL 5분)
        SuccessHandler-->>Client: 302 → /auth/callback?code=...&setupTicket=...
    end
    Client->>ExchangeController: POST /api/auth/oauth/exchange {code}
    ExchangeController->>CodeService: consume(code)
    CodeService->>Redis: GET+DEL (Lua script, 원자적)
    alt code 없음·이미 소비·만료
        ExchangeController-->>Client: 401
    else 유효
        ExchangeController->>AuthService: issueTokens(user)
        AuthService->>Redis: SET auth:refresh:{userId} (TTL 14일)
        ExchangeController-->>Client: 200 TokenResponse (AT, RT, expiresIn)
    end
```

### 단계

1. **GitLab 사용자 조회** — GitLab OAuth 완료 후 얻은 숫자 사용자 ID로
   `(provider=GITLAB, instance_id, provider_user_id)`를 조회한다.
2. **찾거나 만들기** — `GitLabUserAccountService.findOrCreate`는 `@Transactional`이 없는
   facade다. 실제 저장은 `GitLabUserAccountWriter`가 각각 독립 transaction(`REQUIRES_NEW`)으로
   처리한다 — 기존 계정이면 프로필 스냅샷만 갱신, 없으면 `User` + `UserToolAccount`를 새로 만든다.
3. **동시 로그인 대응** — 같은 GitLab ID로 동시에 로그인하면 신규 생성 쪽 하나가
   `uk_tool_account_external` 위반으로 rollback되고, facade가 승자의 계정을 다시 조회해
   반환한다. 두 요청 모두 같은 내부 `User`를 받는다.
4. **로그인 code 발급** — `OAuthLoginCodeService.issue(userId)`가 60초 일회용 code를 Redis에
   저장하고, `GitLabOAuthSuccessHandler`가 프론트엔드를 `/auth/callback?code=...`로
   리다이렉트한다.
5. **워크스페이스 미참여 시 setup ticket 동시 발급** — `WorkspaceMemberRepository.findAllByUserId`가
   비어 있으면(= 온보딩이 필요한 사용자) GitLab OAuth AT를 `OAuthTokenCipher`로 암호화해
   `GitLabSetupAuthorizationService.store`로 5분 TTL 보관하고, 리다이렉트 URL에
   `&setupTicket=...`을 덧붙인다. 프론트엔드는 이 ticket으로
   `GET /api/workspaces/setup/projects`를 호출해 프로젝트 후보를 조회한다.

   > **왜 조건부인가**: 온보딩에는 GitLab 프로젝트 목록 조회가 필요한데, 여기서 토큰을 버리면
   > 같은 scope의 토큰을 얻기 위해 OAuth를 한 번 더 타야 한다. ADR-0005가 금지하는 것은
   > **DB 영속화**이며, 5분 Redis 보관은 그 대상이 아니다. 이미 워크스페이스가 있는 사용자는
   > 종전과 동일하게 즉시 폐기한다.

   워크스페이스가 있는 사용자의 GitLab OAuth 토큰은 이 시점 이후 저장하지 않는다.
   어느 경로든 `finally`에서 `removeAuthorizedClient`로 Spring Security 쪽 토큰은 폐기된다.
6. **code 교환** — 프론트엔드가 `POST /api/auth/oauth/exchange`로 code를 제출하면
   `OAuthLoginCodeService.consume`이 Lua script로 원자적 GET+DEL한다. 이미 소비했거나
   만료된 code는 401.
7. **토큰 발급** — 유효하면 `AuthService.issueTokens(User)`를 호출한다. AT에는
   `email`·`role`·`type=access`, RT에는 `type=refresh` 클레임이 담긴다. 둘 다 issuer는
   `sixmen-backend`, HS256 서명.
8. **RT 저장** — Redis에 `auth:refresh:{userId}`로 저장한다. 사용자당 1개이므로
   같은 사용자가 다시 로그인하면 **이전 RT가 덮어써진다**.

## 토큰 재발급

```mermaid
sequenceDiagram
    participant Client
    participant AuthService
    participant Redis
    participant UserRepository

    Client->>AuthService: POST /api/auth/refresh (RT)
    AuthService->>AuthService: 서명·만료·type=refresh 검증
    AuthService->>Redis: GET auth:refresh:{userId}
    Redis-->>AuthService: 저장된 RT
    alt 저장값 없음
        AuthService-->>Client: 401
    else 제출 RT ≠ 저장 RT
        AuthService->>Redis: DEL auth:refresh:{userId}
        AuthService-->>Client: 401
    else 일치
        AuthService->>UserRepository: findById
        AuthService->>Redis: SET 새 RT (TTL 14일 리셋)
        AuthService-->>Client: 새 AT + 새 RT
    end
```

### 단계

1. **RT 파싱** — 서명·만료·issuer를 검증하고 `type=refresh`를 확인한다. 실패 시 401.
2. **저장값 대조** — Redis 값과 비교한다.
3. **불일치 시 즉시 삭제** — 제출된 RT가 저장값과 다르면 **저장된 RT를 삭제**한다.
   탈취된 RT의 재사용으로 간주하고 해당 사용자의 세션을 끊는 동작이다.
   정상 사용자도 재로그인이 필요해진다.
4. **Rotation** — 검증 통과 시 새 AT/RT를 발급하고 TTL을 14일로 리셋한다 (sliding).

## 로그아웃

`Redis DEL auth:refresh:{userId}` 한 번이다. AT는 필수이며, `@AuthenticationPrincipal`로
사용자를 식별한다.

> **로그아웃 후에도 AT는 만료(1시간)까지 유효하다.** 블랙리스트가 없으므로 클라이언트가
> AT를 폐기해야 한다 ([`../decisions-later.md`](../decisions-later.md)).

## 보호 엔드포인트 요청 검증

```mermaid
sequenceDiagram
    participant Client
    participant JwtAuthenticationFilter
    participant Controller

    Client->>JwtAuthenticationFilter: Authorization: Bearer {AT}
    JwtAuthenticationFilter->>JwtAuthenticationFilter: 서명·만료·issuer 검증
    alt 검증 성공 & type=access
        JwtAuthenticationFilter->>JwtAuthenticationFilter: SecurityContext 설정 (userId, ROLE_{role})
        JwtAuthenticationFilter->>Controller: 통과
        Controller-->>Client: 정상 응답
    else 검증 실패
        JwtAuthenticationFilter->>JwtAuthenticationFilter: SecurityContext 비움
        JwtAuthenticationFilter->>Controller: 통과 (차단하지 않음)
        Controller-->>Client: 401 (JsonAuthenticationEntryPoint)
    end
```

- 필터는 **검증 실패 시에도 요청을 통과시킨다.** 인증 여부 판단은 인가 단계가 하고,
  401 응답은 `JsonAuthenticationEntryPoint`가 만든다.
- 필터는 **DB를 재조회하지 않는다.** 클레임만으로 인증 객체를 만든다. 따라서 사용자 삭제나
  권한 회수가 AT 만료 전까지 반영되지 않는다.
- `type=access`가 아닌 토큰(즉 RT)으로는 인증되지 않는다.

## 예외

| 상황 | 응답 |
|---|---|
| 입력값 검증 실패 (RT 요청 등) | 400 (`errors`에 `field`/`rejectedValue`/`reason`) |
| RT 무효 (서명·만료·type 불일치·저장값 없음·저장값 불일치) | 401 |
| AT 누락 또는 무효 (보호 엔드포인트) | 401 |
| Redis 연결 실패·타임아웃 | 503 — 인프라 장애를 애플리케이션 버그(500)와 구분 |
| 그 외 미처리 예외 | 500 |

## 관련 문서

- [ADR-0001](../adr/0001-authentication-and-oauth-state.md) — JWT + 세션 `IF_REQUIRED` 조합
- [ADR-0002](../adr/0002-refresh-token-redis-storage.md) — RT Redis 저장, 단일 RT, sliding TTL
- [`../CONTEXT.md`](../CONTEXT.md) — AT/RT/Rotation 용어
- [`../architecture/overview.md`](../architecture/overview.md) — 컴포넌트 경계
