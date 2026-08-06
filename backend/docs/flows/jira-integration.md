# Jira 계정 연동과 위젯 조회

## 개요

로그인된 서비스 사용자가 Atlassian OAuth 3LO로 Jira 사이트를 연동하고, 이후 보드 기반 위젯을 조회한다.
진입점은 `GET /api/jira/oauth/authorize`, OAuth 콜백 `GET /api/jira/oauth/callback`, 그리고
`/api/jira/boards/**`다. API 필드와 엔드포인트 명세는 Swagger가 진실이다.

용어는 [`../CONTEXT.md`](../CONTEXT.md), 저장 스키마는 [`../ERD.md`](../ERD.md)를 참조한다.

## OAuth 연동

```mermaid
sequenceDiagram
    participant Client
    participant JiraOAuthController
    participant JiraOAuthService
    participant JiraOAuthStateStore
    participant Atlassian
    participant JiraAuthClient
    participant DB
    participant JiraWebhookRegistry

    Client->>JiraOAuthController: GET /api/jira/oauth/authorize (서비스 AT)
    JiraOAuthController->>JiraOAuthService: buildAuthorizeUrl(userId)
    JiraOAuthService->>JiraOAuthStateStore: issue(userId)
    JiraOAuthService-->>JiraOAuthController: Atlassian 인가 URL
    JiraOAuthController-->>Client: 200 authorizeUrl
    Client->>Atlassian: 인가 URL로 이동·동의
    Atlassian-->>JiraOAuthController: GET /callback?code&state
    JiraOAuthController->>JiraOAuthService: handleCallback(code, state)
    JiraOAuthService->>JiraOAuthStateStore: consume(state)
    JiraOAuthService->>JiraAuthClient: authorization code → 토큰 교환
    JiraOAuthService->>JiraAuthClient: accessible-resources 조회
    JiraOAuthService->>DB: 외부 도구 토큰·Jira 사이트 상세 저장
    JiraOAuthService-->>JiraOAuthController: userId
    JiraOAuthController->>JiraWebhookRegistry: registerFor(userId)
    JiraOAuthController-->>Client: 302 성공 또는 실패 URI
```

### 단계

1. **인가 URL 발급** — `JiraOAuthController`가 현재 서비스 사용자를 확인하고,
   `JiraOAuthStateStore`에 일회성 state를 저장한 뒤 Atlassian 동의 URL을 반환한다. 프론트는 이 URL로
   브라우저를 이동시킨다.
2. **콜백 검증** — 콜백의 state는 한 번만 소비한다. state가 없거나 만료됐으면 연동을 저장하지 않는다.
3. **토큰·사이트 획득** — `JiraAuthClient`가 authorization code를 토큰으로 교환하고
   `accessible-resources`에서 사용할 Jira 사이트를 찾는다. 여러 사이트면 첫 번째 사이트를 사용한다.
4. **저장** — access/refresh token은 `OAuthTokenCipher`로 암호화하여
   `external_oauth_tokens`의 `(user_id, provider=JIRA)` 행에 저장하거나 갱신한다.
   Jira는 Atlassian 계정 ID를 조회하지 않으므로 `provider_id`는 `null`이다. `cloudId`와 사이트 URL,
   동적 웹훅 상태는 `jira_connection_details`에 저장한다.
5. **웹훅 등록** — 저장 성공 뒤 `JiraWebhookRegistry`가 웹훅 등록을 시도한다. 등록 실패는 연동을
   실패시키지 않으며, 위젯은 폴링으로 계속 동작한다.

## 위젯 조회와 토큰 갱신

```mermaid
sequenceDiagram
    participant Client
    participant JiraWidgetController
    participant JiraWidgetService
    participant SingleFlightCache
    participant JiraApiClient
    participant JiraTokenService
    participant DB
    participant Jira

    Client->>JiraWidgetController: GET /api/jira/boards/{boardId}/...
    JiraWidgetController->>JiraWidgetService: 위젯 조회(userId, boardId)
    JiraWidgetService->>JiraApiClient: board(userId, boardId)로 접근 확인
    JiraApiClient->>JiraTokenService: accessContext(userId)
    JiraTokenService->>DB: 외부 도구 토큰·Jira 상세 조회
    alt AT 만료 2분 전 이내
        JiraTokenService->>DB: 토큰 행 PESSIMISTIC_WRITE 잠금
        JiraTokenService->>Jira: refresh token으로 갱신
        JiraTokenService->>DB: 암호화 토큰 rotate
    end
    JiraApiClient->>Jira: Jira REST 호출
    JiraApiClient-->>JiraWidgetService: 보드·스프린트·이슈 응답
    JiraWidgetService->>SingleFlightCache: 위젯 값 조회 또는 적재
    JiraWidgetService-->>JiraWidgetController: 위젯 DTO
    JiraWidgetController-->>Client: 200 ApiResponse
```

### 단계

1. **접근 확인** — 보드 ID를 받은 위젯 요청은 캐시를 읽기 전에 요청자 토큰으로 해당 보드를 조회한다.
   이 확인 결과는 사용자별로 15분 동안 캐시한다.
2. **토큰 갱신** — access token이 2분 안에 만료되면 토큰 행을 비관 잠금으로 다시 읽고, 여전히
   갱신 대상일 때만 refresh API를 호출한다. refresh 응답에 새 refresh token이 없으면 기존 값을 유지한다.
3. **위젯 적재** — 스프린트·활동·기한 위젯은 `SingleFlightCache`를 통해 동일 키의 동시 외부 호출을
   합친다. 보드 목록은 연동 계정마다 결과가 달라 캐시하지 않는다.
   - **SWR(stale-while-revalidate)** — 메인 대시보드가 쓰는 **my-work·기한(due)** 조회는
     `loadStaleWhileRevalidate`를 탄다. 본 캐시가 만료돼도 마지막 정상값(stale 백업)을 **즉시 반환**하고,
     `JiraCacheRevalidator`가 **백그라운드로 재적재**한다(락으로 single-flight 보장). 첫 페인트를
     블로킹하지 않아 화면이 옛 값을 바로 보여준 뒤 최신으로 수렴한다. TTL이 Jira 호출량을 방어하므로
     "매 요청 무조건 재적재"는 하지 않는다 — 만료됐을 때만 재적재한다. 콜드(백업도 없음)면 첫 로드는
     블로킹이 불가피하다.
4. **Jira 401 재시도** — 저장된 만료 시각과 실제 상태가 어긋난 경우를 위해 `JiraApiClient`는 401을
   받으면 강제 갱신 후 한 번만 재시도한다.
5. **429 보류** — 429 응답의 `Retry-After` 동안 `JiraRateLimitGuard`가 사용자별 호출을 Jira에
   보내기 전에 차단한다.

## 웹훅 수신

```mermaid
sequenceDiagram
    participant Jira
    participant JiraWebhookController
    participant JiraWebhookReceiver
    participant DB
    participant JiraEventLogService
    participant SingleFlightCache

    Jira->>JiraWebhookController: POST /api/jira/webhooks/{token}
    JiraWebhookController->>JiraWebhookReceiver: isKnownToken(token)
    JiraWebhookReceiver->>DB: 웹훅 토큰 존재 확인
    alt 알 수 없는 토큰
        JiraWebhookController-->>Jira: 404
    else 알려진 토큰
        JiraWebhookController->>JiraWebhookReceiver: handle(token, payload) (비동기)
        JiraWebhookController-->>Jira: 200
        JiraWebhookReceiver->>JiraEventLogService: 이벤트 로그 기록 시도
        JiraWebhookReceiver->>SingleFlightCache: 관련 보드 위젯 캐시 무효화
    end
```

동적 웹훅은 기본 비활성이다. 활성화하려면 공인 HTTPS 주소와 `manage:jira-webhook` 동의가 필요하다.
수신 URL의 추측 불가능한 토큰이 발신자 검증 수단이며, Jira는 응답 지연을 전달 실패로 간주하므로
컨트롤러는 검증 뒤 즉시 200을 반환한다. 이벤트 로그 적재나 캐시 무효화가 실패해도 TTL 만료와
폴링으로 복구한다.

**무효화 범위**: 영향받는 보드의 팀 위젯(sprint·activity·due)과 이슈 상세, 그리고 **워크스페이스 멤버
전원의 my-work(칸반) 개인화 캐시**를 비운다. 모두 `evictIncludingStale`로 **stale 백업까지 함께**
지운다 — 웹훅은 "이미 바뀐 걸 아는" 신호라, 뒤이은 SSE 재조회가 stale을 거쳐 두 번 왕복하지 않고
곧바로 fresh를 받게 하기 위해서다. 동시 재조회는 팀 위젯 기준 single-flight로 Jira 호출 1회에 합쳐진다.
직후 발행되는 `jira.board.updated` SSE는 [sse-notification.md](sse-notification.md) 참조.

## 연동 해제

팀(workspace)의 Jira 연결을 삭제한다. `DELETE /api/jira/connection`으로 요청하며 **OWNER만** 가능하다
— 팀원 전원의 위젯이 끊기는 파괴적 작업이라 워크스페이스 삭제·Notion 해제와 같은 권한 경계를 둔다.

```mermaid
sequenceDiagram
    participant Client
    participant JiraConnectionController
    participant JiraConnectionDisconnectService
    participant Atlassian
    participant DB

    Client->>JiraConnectionController: DELETE /api/jira/connection (서비스 AT)
    JiraConnectionController->>JiraConnectionDisconnectService: disconnect(userId)
    JiraConnectionDisconnectService->>JiraConnectionDisconnectService: workspace 해석 + requireOwner
    alt 연결 없음
        JiraConnectionDisconnectService-->>JiraConnectionController: 멱등 종료
    else 연결 있음
        JiraConnectionDisconnectService->>Atlassian: releaseExternal — 동적 웹훅 삭제 (best-effort)
        JiraConnectionDisconnectService->>DB: eraseData — 이벤트 로그 + 연결 행 삭제
    end
    JiraConnectionController-->>Client: 204 No Content
```

- **재사용**: 워크스페이스 삭제가 쓰는 `JiraWorkspaceCleaner`의 `releaseExternal`(웹훅 삭제)·`eraseData`
  (이벤트 로그 + 연결 행 삭제)를 그대로 호출한다.
- **순서**: 웹훅을 먼저 삭제한다(토큰이 살아 있어야 Atlassian 삭제가 인증된다). 웹훅 삭제 실패는 삼키고
  (폴백 폴링이 있어 유령 웹훅은 곧 만료·정리) 로컬 삭제를 계속한다.
- **멱등**: 이미 해제된 상태여도 204다.
- **캐시**: 별도 일괄 무효화를 하지 않는다. 연결 행이 사라지면 위젯 요청이 연결 조회 단계에서 막혀
  캐시가 orphan이 되고 TTL로 자연 소멸한다.
- **토큰 revoke 안 함**: 우리 DB의 토큰·웹훅만 지우고 Atlassian grant는 남는다
  ([decisions-later.md](../decisions-later.md) "외부 refresh token 폐기 정책").

## 예외

| 상황 | 처리 |
|---|---|
| OAuth 콜백에 `error`가 있거나 code가 없음 | 실패 리다이렉트 URI로 302 |
| state가 없거나 이미 소비됨 | 콜백 처리 실패로 실패 리다이렉트 URI에 302 |
| 토큰 응답이 불완전하거나 접근 가능한 사이트가 없음 | 콜백 처리 실패로 실패 리다이렉트 URI에 302 |
| Jira 연동 또는 사이트 상세가 없음 | `JiraNotConnectedException`, 404 |
| 요청자가 보드에 접근할 수 없음 | Jira의 403 또는 404를 `JiraApiException`으로 응답 |
| Jira가 401을 두 번째로 반환 | 강제 갱신 후에도 실패했으므로 401 |
| Jira가 429를 반환하거나 보류 중 | 429 |
| 알 수 없는 웹훅 토큰 | 404 |
| 연동 해제를 요청한 사용자가 OWNER가 아님 | `BusinessException`, 403 |

## 배포 주의사항

기존 Jira 토큰은 `service_connections`와 이전 암호문 포맷으로 저장돼 새 코드에서 읽을 수 없다.
운영 데이터가 있다면 배포 전에 재암호화 마이그레이션을 수행하거나 Jira 재연동을 안내해야 한다.
Hibernate `ddl-auto=update`는 기존 `service_connections` 테이블을 삭제하지 않는다.

## 관련 문서

- [`../architecture/overview.md`](../architecture/overview.md) — 연동 패키지 경계와 책임
- [`../ERD.md`](../ERD.md) — 외부 도구 토큰과 Jira 상세 스키마
- [`../CONTEXT.md`](../CONTEXT.md) — 외부 도구 토큰·Provider 용어
