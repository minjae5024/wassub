# Notion 계정 연동 (OAuth2)

## 개요

SSAGY 워크스페이스의 OWNER가 팀에서 공유할 Notion 워크스페이스를 연동한다. MEMBER는
별도 OAuth 없이 같은 연결을 조회하고 사용한다. GitLab 연동과 달리 **Spring Security
OAuth2 Client를 쓰지 않고** OAuth 흐름을 직접 구현한다. 연동 상태를 `notion_connections`에
보관하며, access/refresh token은 목적별 AAD를 적용한 AES-256-GCM으로 암호화한다.

직접 구현을 택한 이유는 [ADR-0003](../adr/0003-notion-oauth-cookie-based-flow.md),
401 기반 갱신 전략의 근거는 [ADR-0004](../adr/0004-notion-token-refresh-on-401.md) 참조.
GitLab 연동과의 구조 차이는 [`gitlab-integration.md`](gitlab-integration.md),
스키마는 [`../erd.md`](../erd.md), 용어는 [`../CONTEXT.md`](../CONTEXT.md) 참조.

## 엔드포인트

| 메서드 | 경로 | 인증 | 용도 |
|---|---|---|---|
| POST | `/api/workspaces/{workspaceId}/integrations/notion/oauth/authorize` | 서비스 AT + OWNER | 연동 시작 (승인 URL 발급) |
| GET | `/api/notion/oauth/callback` | 없음 (permitAll) | Notion redirect 수신 |
| GET | `/api/workspaces/{workspaceId}/integrations/notion/connection` | 서비스 AT + MEMBER | 저장된 연결 상태 조회 |
| GET | `/api/workspaces/{workspaceId}/integrations/notion/connection/diagnosis` | 서비스 AT + MEMBER | 연결 상태 진단 |
| DELETE | `/api/workspaces/{workspaceId}/integrations/notion/connection` | 서비스 AT + OWNER | 공유 연결 해제 |

## 연동 시작

브라우저를 바로 redirect하지 않고 **승인 URL을 응답으로 반환**한다. 사용자 컨텍스트는
세션이 아니라 **암호화된 HttpOnly 쿠키**로 전달한다.

```mermaid
sequenceDiagram
    participant Client
    participant Controller as NotionOAuthController
    participant StartService as NotionOAuthStartService
    participant Factory as NotionOAuthAttemptFactory
    participant CookieRepo as AttemptCookieRepository

    Client->>Controller: POST /workspaces/{workspaceId}/.../authorize { returnPath }
    Controller->>Controller: JWT 사용자 OWNER 권한 확인
    Controller->>StartService: start(userId, workspaceId, returnPath)
    StartService->>Factory: create(userId, workspaceId, returnPath)
    Factory->>Factory: returnPath 허용 목록 검증
    Factory->>Factory: state 생성 (SecureRandom 32바이트)
    Factory-->>StartService: Attempt (state, userId, workspaceId, returnPath, TTL)
    StartService->>StartService: 승인 URL 생성
    StartService->>CookieRepo: save(attempt) → 암호화 쿠키
    StartService-->>Client: { authorizationUrl, expiresAt }
```

### 단계

1. **returnPath 검증** — 설정된 허용 목록(`NOTION_ALLOWED_RETURN_PATHS`)에 **정확히 일치**해야
   한다. 아니면 `InvalidNotionOAuthReturnPathException` → 400.
2. **state 생성** — `SecureRandom` 32바이트를 URL-safe Base64로 인코딩한다.
3. **Attempt 생성** — state, userId, SSAGY workspaceId, returnPath, 만료 시각(기본 5분)을
   담는다. 사용자·워크스페이스 ID가 0 이하이거나 만료가 생성 시각보다 앞이면 거부된다.
4. **쿠키 저장은 마지막에** — Attempt 생성이나 URL 생성이 실패하면 쿠키가 발급되지 않도록
   저장을 마지막에 실행한다.

### Attempt 쿠키

| 속성 | 값 |
|---|---|
| 이름 | `notion_oauth_attempt` |
| `HttpOnly` | true |
| `Secure` | `NOTION_COOKIE_SECURE` (로컬 HTTP는 false, 운영 HTTPS는 true) |
| `SameSite` | Lax |
| `Path` | callback 경로로 한정 (Domain 미지정) |
| `Max-Age` | Attempt의 남은 유효시간 |

- 쿠키 값은 **토큰 암호화 키와 다른 별도 키**로 암호화한다. 두 키가 같으면 기동 시 거부된다.
- 사용자 ID를 요청 본문이나 헤더에서 받지 않는다. JWT principal과 path의 workspaceId를
  사용하고 시작 시 OWNER인지 확인한다.

## Callback 처리

```mermaid
sequenceDiagram
    participant Notion
    participant Controller as NotionOAuthController
    participant CallbackService as NotionOAuthCallbackService
    participant AuthService as WorkspaceAuthorizationService
    participant CookieRepo as AttemptCookieRepository
    participant TokenClient as NotionTokenClient
    participant ConnService as NotionConnectionService

    Notion->>Controller: GET /callback?code&state (또는 error)
    Controller->>CallbackService: handle(code, state, error)
    CallbackService->>CookieRepo: consume(request, response)
    CookieRepo->>CookieRepo: 삭제 쿠키 먼저 발급 → 복호화 → 만료 확인
    CookieRepo-->>CallbackService: Attempt
    CallbackService->>CallbackService: state 상수 시간 비교
    alt provider error
        CallbackService-->>Controller: 302 실패 (reason=ACCESS_DENIED)
    else code 없음
        CallbackService-->>Controller: InvalidNotionOAuthCallbackException → 400
    else 정상
        CallbackService->>AuthService: requireOwner(userId, workspaceId)
        CallbackService->>TokenClient: exchangeAuthorizationCode(code)
        TokenClient-->>CallbackService: TokenExchangeResult
        CallbackService->>ConnService: saveOrUpdate(workspaceId, result)
        CallbackService-->>Controller: 302 성공 (notion=connected)
    end
```

### 단계

1. **쿠키를 먼저 소비** — 쿠키가 없으면 즉시 실패다. 쿠키가 있으면 **검증 성공 여부와
   무관하게 삭제 응답을 먼저 추가**한다. 재사용을 원천 차단하는 일회성 처리다.
2. **state 비교** — `MessageDigest.isEqual`로 **상수 시간 비교**한다. 비교 시간으로 일치
   접두사 길이가 드러나지 않게 한다.
3. **순서가 중요하다** — 쿠키 소비와 state 검증을 통과한 뒤에야 `code`나 provider 오류를
   신뢰한다. 검증 전의 파라미터는 신뢰하지 않는다.
4. **OWNER 재검증** — OAuth 시작 후 callback 전 권한이 바뀔 수 있으므로 Attempt의 사용자와
   SSAGY 워크스페이스를 기준으로 OWNER인지 다시 확인한다. 실패하면 토큰을 교환하지 않는다.
5. **토큰 교환** — `token_type`이 `bearer`가 아니면 응답 자체를 거부한다.
   `refresh_token`은 **없을 수 있다** (`supportsRefresh()`).
6. **연결 저장** — 암호화와 upsert를 한 트랜잭션에 묶어 메타데이터와 토큰이 어긋난 상태로
   남지 않게 한다. SSAGY 워크스페이스당 1개이므로 기존 연결은 같은 row를 갱신한다.

### 실패 응답

callback은 예외를 던지지 않고 **프런트로 302 redirect**한다. 실패 사유는 사전에 정의된
enum 값만 쿼리로 전달하며, provider 원문 오류는 노출하지 않는다.

| 사유 | 쿼리 |
|---|---|
| 성공 | `?notion=connected` |
| 사용자가 승인 거부 | `?notion=failed&reason=ACCESS_DENIED` |
| 토큰 교환 실패 | `?notion=failed&reason=TOKEN_EXCHANGE_FAILED` |
| 연결 저장 실패 | `?notion=failed&reason=CONNECTION_SAVE_FAILED` |

- redirect 대상은 `FRONTEND_BASE_URI` + returnPath이며, **Attempt가 변조되어도**
  허용 목록을 다시 검증한다.
- 쿠키 없음·state 불일치·code 누락은 redirect가 아니라
  `InvalidNotionOAuthCallbackException` → 400이다.

## API 호출과 401 재시도

`/api/workspaces/{workspaceId}/integrations/notion/connection/diagnosis`가 이 경로를
사용한다. 401을 만나면 **정확히 한 번만** 갱신 후
재시도한다.

```mermaid
sequenceDiagram
    participant ApiService as NotionApiService
    participant TokenService as AccessTokenService
    participant Notion
    participant RefreshService as TokenRefreshService

    ApiService->>TokenService: load(workspaceId) → snapshot(평문, 암호문)
    ApiService->>Notion: GET /users/me
    alt 401 아님
        Notion-->>ApiService: 결과 또는 예외 그대로 전파
    else 401
        ApiService->>RefreshService: refreshIfUnchanged(workspaceId, 실패한 암호문)
        RefreshService->>RefreshService: 행 잠금 후 암호문 일치 확인
        alt 암호문이 이미 바뀜
            RefreshService-->>ApiService: ALREADY_REFRESHED
        else 갱신 수행
            RefreshService-->>ApiService: REFRESHED
        else 복구 불가
            RefreshService-->>ApiService: REAUTH_REQUIRED
        end
        ApiService->>Notion: 최신 토큰으로 1회 재시도
        Note over ApiService: 두 번째 401은 재인증 필요로만 변환 (추가 갱신 없음)
    end
```

### 동시 갱신 제어

- `findByServiceWorkspaceIdForUpdate`가 **행에 쓰기 잠금**(`PESSIMISTIC_WRITE`)을 건다.
  같은 SSAGY 워크스페이스의 갱신이 여러 인스턴스에서 동시에 실행되지 않는다.
- `refreshIfUnchanged`는 **401을 받은 그 암호문이 잠금 후에도 현재 값과 같을 때만** 갱신한다.
  다르면 다른 요청이 이미 갱신한 것으로 보고 `ALREADY_REFRESHED`를 반환한다.
- GitLab 연동은 이 조율이 없다 (마지막 쓰기가 이김). Notion 쪽이 더 엄격하다.

### 재인증 필요 상태

아래 경우 연결을 `REAUTH_REQUIRED`로 전환한다. 이후 호출은 즉시
`NotionConnectionUnavailableException` → **409 "Notion 연결을 다시 연결해 주세요."** 다.

- refresh token이 애초에 없음 (Notion이 주지 않은 경우)
- refresh token 복호화 실패 (키 교체·암호문 손상)
- Notion이 재인증 필요를 응답
- 갱신 후 재시도에서 또 401

## 토큰 암호화

`AesGcmNotionTokenCipher` — AES-256-GCM. GitLab의 `OAuthTokenCipher`와 별개 구현이다.

| 항목 | 값 |
|---|---|
| 저장 형식 | `v1.{URL-safe Base64 IV}.{URL-safe Base64 암호문+태그}` |
| IV | 12바이트, 매 암호화마다 새로 생성 |
| 태그 | 128비트 |
| AAD | `notion-token:v1:access-token` 또는 `notion-token:v1:refresh-token` |

- **목적별 AAD가 핵심이다.** access token 암호문을 refresh token 컬럼에 옮겨 넣으면
  인증 실패한다. 컬럼 간 암호문 교체 공격을 막는다.
- 토큰 키와 쿠키 키는 **서로 달라야 한다**. 같으면 애플리케이션이 기동하지 않는다.
- 복호화 실패는 원인을 구분하지 않고 **동일한 메시지**로 변환한다.
- 버전 접두사(`v1`)가 있어 형식 변경 시 구분할 수 있다.

## 예외 매핑

`GlobalExceptionHandler`가 Notion 예외를 상태 코드로 매핑한다. GitLab 연동 예외와 달리
전용 핸들러가 있다.

| 예외 / 실패 | 상태 | 메시지 |
|---|---|---|
| `InvalidNotionOAuthReturnPathException` | 400 | — |
| `InvalidNotionOAuthCallbackException` | 400 | — |
| `ExpiredNotionOAuthAttemptException` | 400 | — |
| `NotionConnectionUnavailableException` | 409 | Notion 연결을 다시 연결해 주세요. |
| `UNAUTHORIZED` (API) | 409 | Notion 연결을 다시 연결해 주세요. |
| `FORBIDDEN` | 403 | Notion 연결의 권한이 부족합니다. |
| `NOT_FOUND` | 404 | Notion에서 요청한 대상을 찾을 수 없습니다. |
| `RATE_LIMITED` | 429 | — |
| `PROVIDER_UNAVAILABLE` / `NETWORK_ERROR` | 503 | — |
| `INVALID_RESPONSE` / `UNKNOWN_PROVIDER_ERROR` | 502 | — |

## 설정

| 키 | 환경변수 | 비고 |
|---|---|---|
| `integration.notion.api.base-uri` | `NOTION_API_BASE_URI` | 기본 `https://api.notion.com` |
| `integration.notion.oauth.redirect-uri` | `NOTION_REDIRECT_URI` | Notion 포털 등록값과 일치해야 함 |
| `integration.notion.token-encryption.key-base64` | `NOTION_TOKEN_ENCRYPTION_KEY_BASE64` | Base64 32바이트 |
| 쿠키 암호화 키 | `NOTION_COOKIE_ENCRYPTION_KEY_BASE64` | 토큰 키와 **달라야 함** |
| 쿠키 Secure | `NOTION_COOKIE_SECURE` | 운영 HTTPS에서 반드시 true |
| Attempt TTL | `NOTION_OAUTH_ATTEMPT_TTL` | 0초 초과 5분 이하 |
| 프런트 base | `FRONTEND_BASE_URI` | redirect 대상 |
| 허용 복귀 경로 | `NOTION_ALLOWED_RETURN_PATHS` | 정확히 일치 검증 |
| API 버전 | `NOTION_API_VERSION` | `Notion-Version` 헤더로 전송 |

## 관련 문서

- [ADR-0003](../adr/0003-notion-oauth-cookie-based-flow.md) — 직접 구현·암호화 쿠키를 택한 이유
- [ADR-0004](../adr/0004-notion-token-refresh-on-401.md) — 401 기반 갱신, 1회 재시도, 조건 갱신
- [ADR-0009](../adr/0009-notion-workspace-owned-shared-connection.md) — 워크스페이스 공유 연결과 권한 정책
- [`gitlab-integration.md`](gitlab-integration.md) — 다른 방식의 연동 구현 (비교용)
- [`../erd.md`](../erd.md) — `notion_connections` 스키마
- [`../decisions-later.md`](../decisions-later.md) — 저장 구조 이원화
