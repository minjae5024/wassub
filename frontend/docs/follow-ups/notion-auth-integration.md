# Notion Workspace 인증 프론트 연동 가이드

## 1. 문서 목적

이 문서는 프론트엔드에서 **WASSUB Workspace 공용 Notion 인증**을 연동하기 위한 구현 가이드다.

대상 독자는 다음과 같다.

- 프론트엔드 구현 담당자
- 후속 작업을 수행하는 AI Agent
- OAuth 흐름과 권한 정책을 검토하는 리뷰어

이 문서의 범위는 연결 상태 조회, OAuth 연결·재연결, callback 결과 처리, 연결 진단과 연결 해제다. Notion 페이지 검색, 즐겨찾기·중요문서, Database, Template, 문서 생성 기능은 포함하지 않는다.

---

## 2. 핵심 정책

### Workspace 공용 연결

- Notion 연결은 사용자 개인에게 귀속되지 않는다.
- WASSUB Workspace 하나에 공용 Notion 연결 하나를 둔다.
- `OWNER`가 한 번 연결하면 같은 WASSUB Workspace의 `MEMBER`도 해당 연결을 사용한다.
- MEMBER 개인 OAuth는 수행하지 않는다.

### 권한

| 기능 | OWNER | MEMBER |
|---|---:|---:|
| 연결 상태 조회 | 가능 | 가능 |
| Notion OAuth 연결 | 가능 | 불가 |
| 재연결 | 가능 | 불가 |
| 연결 진단 | 가능 | 가능 |
| 연결 해제 | 가능 | 불가 |

프론트는 역할에 맞춰 버튼을 제어해야 한다. 백엔드도 별도로 권한을 검증하므로 프론트 제어를 보안 경계로 간주해서는 안 된다.

### ID 구분

두 종류의 Workspace ID를 혼동하지 않는다.

| 이름 | 타입 | 의미 |
|---|---|---|
| WASSUB `workspaceId` | `number` | 우리 서비스 DB의 Workspace ID이며 API 경로에 사용한다. |
| Notion `workspaceId` | `string` | Notion provider가 반환한 Workspace ID이며 연결 정보 표시에만 사용한다. |

모든 프론트 API 경로에는 반드시 WASSUB의 숫자형 `workspaceId`를 넣는다.

---

## 3. 전체 OAuth 흐름

```mermaid
sequenceDiagram
    actor Owner as Workspace OWNER
    participant Front as Frontend
    participant Back as Backend
    participant Notion as Notion OAuth

    Owner->>Front: Notion 연결하기 클릭
    Front->>Back: POST authorize<br/>credentials: include
    Back-->>Front: authorizationUrl + HttpOnly Attempt cookie
    Front->>Notion: authorizationUrl로 이동
    Owner->>Notion: Workspace 선택 및 승인
    Notion->>Back: GET /api/notion/oauth/callback
    Back->>Back: cookie/state/OWNER 재검증
    Back->>Notion: authorization code로 token 교환
    Back->>Back: token 암호화 후 Workspace 연결 저장
    Back-->>Front: 302 /settings/integrations?notion=connected
    Front->>Back: GET connection
    Back-->>Front: 공용 연결 상태
```

중요한 점은 OAuth callback이 프론트가 아니라 백엔드로 들어온다는 것이다. 백엔드가 token 교환과 저장을 마친 뒤 프론트 설정 화면으로 다시 보낸다.

---

## 4. 백엔드 API 계약

### 4.1 연결 상태 조회

```http
GET /api/workspaces/{workspaceId}/integrations/notion/connection
Authorization: Bearer {accessToken}
```

응답 데이터:

```ts
export type NotionConnectionStatus =
  | "ACTIVE"
  | "REAUTH_REQUIRED"
  | "DISCONNECTING"
  | "REVOKED_PENDING_DELETE";

export type NotionConnection = {
  connected: boolean;
  status: NotionConnectionStatus | null;
  workspaceId: string | null;
  workspaceName: string | null;
  workspaceIcon: string | null;
  connectedAt: string | null;
  updatedAt: string | null;
};
```

응답 조합은 다음 규칙으로 검증한다.

- `connected === false`: 나머지 필드는 모두 `null`
- `connected === true`: `status`는 정의된 네 값 중 하나
- 실제 사용 가능한 연결: `connected === true && status === "ACTIVE"`

### 4.2 OAuth 시작

```http
POST /api/workspaces/{workspaceId}/integrations/notion/oauth/authorize
Authorization: Bearer {accessToken}
Content-Type: application/json

{
  "returnPath": "/settings/integrations"
}
```

응답 데이터:

```ts
export type NotionOAuthAuthorization = {
  authorizationUrl: string;
  expiresAt: string;
};
```

이 요청에는 반드시 다음 fetch 옵션을 사용한다.

```ts
credentials: "include"
```

백엔드는 응답에 callback 검증용 `notion_oauth_attempt` HttpOnly cookie를 추가한다. `credentials: "include"`가 없으면 프론트와 백엔드의 origin이 다른 개발 환경에서 cookie가 저장되지 않을 수 있다.

응답을 받으면 URL을 직접 조립하지 말고 서버가 준 값을 사용한다.

```ts
window.location.assign(result.authorizationUrl);
```

### 4.3 연결 진단

```http
GET /api/workspaces/{workspaceId}/integrations/notion/connection/diagnosis
Authorization: Bearer {accessToken}
```

응답 데이터:

```ts
export type NotionConnectionDiagnosis = {
  botId: string;
  botName: string | null;
  botAvatarUrl: string | null;
  workspaceId: string;
  workspaceName: string | null;
};
```

진단은 저장된 token을 실제 Notion API 호출에 사용할 수 있는지 확인한다. token이나 secret은 응답에 포함되지 않는다.

### 4.4 연결 해제

```http
DELETE /api/workspaces/{workspaceId}/integrations/notion/connection
Authorization: Bearer {accessToken}
```

성공 응답은 body가 없는 `204 No Content`다. JSON 응답을 전제로 하는 기존 helper로 처리하면 정상 응답을 파싱 오류로 오인할 수 있으므로 `deleteNoContent()` 같은 별도 경계를 사용한다.

---

## 5. 권장 프론트 구조

```text
frontend/src/
├─ lib/api/
│  └─ http-client.ts
├─ features/workspace/
│  ├─ components/ActiveWorkspaceProvider.tsx
│  └─ storage/active-workspace-store.ts
└─ features/notion/
   ├─ api/notion-api.ts
   └─ components/NotionIntegrationSettings.tsx
```

### 공통 HTTP Client

`ApiRequestOptions`에 cookie 전송 여부를 선택적으로 추가한다.

```ts
type ApiRequestOptions = {
  accessToken?: string;
  authenticated?: boolean;
  headers?: HeadersInit;
  signal?: AbortSignal;
  credentials?: RequestCredentials;
};
```

모든 요청에 무조건 `include`를 적용하지 않는다. Notion OAuth 시작 요청에서만 명시적으로 사용한다.

### Active Workspace

Notion API를 호출하기 전에 현재 선택된 WASSUB Workspace가 존재해야 한다.

```ts
export type ActiveWorkspace = {
  workspaceId: number;
  name: string;
  role: "OWNER" | "MEMBER";
};
```

- `GET /api/workspaces/access` 응답 중 역할이 `OWNER` 또는 `MEMBER`인 항목만 활성 Workspace 후보로 사용한다.
- 저장된 Workspace ID가 여전히 접근 가능하면 복원한다.
- 저장값이 없거나 유효하지 않으면 첫 번째 가입 Workspace를 선택한다.
- Workspace가 변경되면 Notion 연결 상태도 다시 조회한다.
- 헤더와 Notion 설정 화면은 동일한 Workspace Context를 사용한다.

### Notion API 모듈

권장 인터페이스:

```ts
export interface NotionRepository {
  getConnection(
    workspaceId: number,
    signal?: AbortSignal,
  ): Promise<NotionConnection>;

  startOAuth(workspaceId: number): Promise<NotionOAuthAuthorization>;

  diagnose(
    workspaceId: number,
    signal?: AbortSignal,
  ): Promise<NotionConnectionDiagnosis>;

  disconnect(workspaceId: number): Promise<void>;
}
```

서버 응답은 `unknown`에서 시작해 feature API 경계에서 검증한다. 타입 단언만으로 신뢰하지 않는다.

---

## 6. 설정 화면 상태 처리

### 조회 상태

```ts
type LoadState =
  | { status: "loading" }
  | { status: "error"; message: string }
  | { status: "ready"; connection: NotionConnection };
```

### 작업 상태

```ts
type Operation =
  | "idle"
  | "connecting"
  | "diagnosing"
  | "disconnecting";
```

조회 상태와 버튼 작업 상태를 하나의 문자열로 합치지 않는다. 그래야 연결 정보를 유지한 채 진단·해제 진행 상태를 표현할 수 있다.

### 상태별 UI

| 상태 | 표시 | OWNER 동작 | MEMBER 동작 |
|---|---|---|---|
| 미연결 | 연결되지 않음 | 연결하기 | OWNER 연결 안내 |
| `ACTIVE` | 연결된 Notion Workspace | 진단, 연결 해제 | 읽기 전용 |
| `REAUTH_REQUIRED` | 재인증 필요 | 재연결 | OWNER 재연결 안내 |
| `DISCONNECTING` | 연결 해제 중 | 버튼 잠금 | 상태 조회만 가능 |
| `REVOKED_PENDING_DELETE` | 연결 정리 중 | 버튼 잠금 | 상태 조회만 가능 |

### Workspace 전환 경쟁 조건 방지

Workspace A에서 요청을 시작한 뒤 B로 전환될 수 있다. A의 늦은 응답이 B 화면을 덮지 않도록 다음을 적용한다.

- 조회 요청은 `AbortController`로 취소한다.
- 연결·진단·해제 작업도 시작 당시 `workspaceId`를 보관한다.
- 작업 완료 시 현재 `workspaceId`와 같을 때만 상태를 갱신한다.
- unmount 이후에는 router 이동이나 state 갱신을 하지 않는다.

---

## 7. OAuth callback 결과 처리

백엔드는 다음 주소로 프론트를 호출한다.

```text
/settings/integrations?notion=connected
/settings/integrations?notion=failed&reason=ACCESS_DENIED
/settings/integrations?notion=failed&reason=TOKEN_EXCHANGE_FAILED
/settings/integrations?notion=failed&reason=CONNECTION_SAVE_FAILED
```

처리 순서:

1. 컴포넌트 mount 시 `window.location.search`를 읽는다.
2. 결과를 React state에 먼저 저장한다.
3. `history.replaceState` 또는 `router.replace`로 쿼리를 제거한다.
4. 성공이면 연결 상태를 즉시 다시 조회한다.
5. 실패면 고정된 사용자 메시지를 표시한다.

React Strict Mode에서는 effect가 개발 환경에서 다시 실행될 수 있다. 쿼리를 먼저 제거하고 나중에 state를 설정하면 성공 안내나 재조회 신호가 사라질 수 있으므로, **결과를 state에 고정한 뒤 URL을 정리한다.**

### 실패 메시지

| reason | 사용자 메시지 |
|---|---|
| `ACCESS_DENIED` | Notion 연결 승인이 취소되었습니다. |
| `TOKEN_EXCHANGE_FAILED` | Notion 인증 정보를 확인하지 못했습니다. 잠시 후 다시 시도해 주세요. |
| `CONNECTION_SAVE_FAILED` | Notion 연결을 저장하지 못했습니다. 잠시 후 다시 시도해 주세요. |
| 알 수 없는 값 | Notion 연결을 완료하지 못했습니다. |

백엔드나 Notion provider의 원문 오류를 화면에 그대로 출력하지 않는다.

Attempt cookie가 없거나 state가 일치하지 않는 callback은 보안상 프론트 redirect 없이 백엔드가 `400`을 반환할 수 있다. 이 경우 다음 항목을 점검한다.

- OAuth 시작 요청에 `credentials: "include"`가 있었는가
- 프론트와 백엔드에서 `localhost`와 `127.0.0.1`을 섞지 않았는가
- cookie가 만료되기 전에 callback이 도착했는가
- 같은 callback URL을 두 번 실행하지 않았는가

---

## 8. 환경변수와 외부 설정

### 로컬 개발 환경

```env
NOTION_CLIENT_ID=실제_Notion_Client_ID
NOTION_CLIENT_SECRET=실제_Notion_Client_Secret
NOTION_REDIRECT_URI=http://localhost:8080/api/notion/oauth/callback

NOTION_TOKEN_URI=https://api.notion.com/v1/oauth/token
NOTION_REVOKE_URI=https://api.notion.com/v1/oauth/revoke

NOTION_COOKIE_ENCRYPTION_KEY_BASE64=32바이트_키의_Base64
NOTION_TOKEN_ENCRYPTION_KEY_BASE64=별도의_32바이트_키의_Base64
NOTION_COOKIE_SECURE=false

FRONTEND_BASE_URI=http://localhost:3000
NOTION_ALLOWED_RETURN_PATHS=/settings/integrations
```

`/v1`은 우리 API 버전이 아니라 Notion 외부 OAuth endpoint 경로이므로 제거하지 않는다.

프론트:

```env
NEXT_PUBLIC_API_BASE_URL=http://localhost:8080
```

### 운영 환경

```env
NOTION_REDIRECT_URI=https://api.example.com/api/notion/oauth/callback
FRONTEND_BASE_URI=https://app.example.com
NOTION_ALLOWED_RETURN_PATHS=/settings/integrations
NOTION_COOKIE_SECURE=true
```

추가 조건:

- Notion Integration 설정의 Redirect URI와 `NOTION_REDIRECT_URI`가 문자 단위로 같아야 한다.
- 운영 callback과 frontend는 HTTPS를 사용한다.
- 두 암호화 키는 서로 다른 값이어야 한다.
- secret과 암호화 키를 Git에 커밋하지 않는다.

---

## 9. 구현 순서

1. Active Workspace Context를 만든다.
2. 공통 HTTP Client에 선택적 `credentials`와 204 helper를 추가한다.
3. `notion-api.ts`와 응답 parser를 만든다.
4. 설정 화면에 연결 상태 카드를 추가한다.
5. OWNER의 연결·재연결·진단·해제 동작을 연결한다.
6. MEMBER의 읽기 전용 UI를 연결한다.
7. OAuth callback 쿼리와 고정 실패 메시지를 처리한다.
8. Workspace 전환과 stale 응답을 검증한다.
9. 로컬 브라우저에서 OAuth 왕복을 검증한다.

각 단계는 기존 JWT 자동 첨부와 401 refresh 동작을 보존해야 한다.

---

## 10. 검증 시나리오

### 자동 검증

백엔드:

```powershell
cd backend
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.11.10-hotspot'
.\gradlew.bat test --tests 'com.sixmen.backend.integration.notion.*' --console=plain
```

프론트:

```powershell
cd frontend
pnpm lint
pnpm typecheck
pnpm build
```

### 브라우저 검증

- [ ] OWNER에게 연결 버튼이 보인다.
- [ ] MEMBER에게 연결·해제 버튼이 보이지 않는다.
- [ ] OAuth 시작 응답의 `Set-Cookie`가 브라우저에 저장된다.
- [ ] Notion 승인 후 `/settings/integrations?notion=connected`로 돌아온다.
- [ ] 성공 메시지가 표시되고 연결 상태가 `ACTIVE`로 갱신된다.
- [ ] 승인 거부 시 `ACCESS_DENIED` 메시지가 표시된다.
- [ ] callback 처리 후 URL에서 Notion 쿼리가 제거된다.
- [ ] Workspace 변경 시 선택한 Workspace의 연결만 표시된다.
- [ ] 진단 성공 시 공개 가능한 bot·Workspace 정보만 표시된다.
- [ ] OWNER가 연결 해제하면 `204`를 정상 처리하고 미연결 상태로 갱신된다.
- [ ] MEMBER가 API를 직접 호출해도 OAuth 시작·해제가 `403`으로 거부된다.

---

## 11. 완료 기준

- OWNER가 선택한 WASSUB Workspace에 Notion을 연결·재연결·진단·해제할 수 있다.
- MEMBER는 별도 OAuth 없이 Workspace 공용 연결을 조회할 수 있다.
- OAuth Attempt cookie가 callback에서 한 번만 검증·소비된다.
- 성공과 예상 가능한 실패는 `/settings/integrations`에서 처리된다.
- Workspace 전환 중 이전 요청이 새 Workspace UI를 덮지 않는다.
- `ACTIVE` 상태에서만 후속 Notion 기능을 사용할 수 있는 것으로 판단한다.
- token, client secret, 암호화 키, provider 원문 오류가 브라우저에 노출되지 않는다.
- 백엔드 Notion 테스트와 프론트 정적 검증이 통과한다.

이 기준을 모두 만족하면 Notion 페이지 검색 등 후속 기능은 동일한 Active Workspace와 공용 연결을 기반으로 구현할 수 있다.
