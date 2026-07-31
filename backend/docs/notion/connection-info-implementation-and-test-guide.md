# Notion 연결 정보 조회 구현 및 테스트 가이드

## 문서 목적

이 문서는 `feature/S15P11A502-78-notion-connection-info` 브랜치에서 추가한 연결 정보 조회 API의 설계 원칙, 내부 흐름, 자동 테스트와 실제 Notion Workspace 검증 방법을 설명한다.

> 이 문서는 당시 사용자 소유 구현의 이력이다. 현재 소유권·API 계약은
> [ADR-0009](../adr/0009-notion-workspace-owned-shared-connection.md)와
> [Notion 연동 흐름](../flows/notion-integration.md)을 기준으로 한다.

이 브랜치는 `feature/S15P11A502-15-notion-oauth`를 선행 기반으로 한다. Merge Request를 만들 때 OAuth 기반 브랜치가 아직 `develop`에 통합되지 않았다면 Target을 OAuth 기반 브랜치로 잡아 연결 정보 조회 변경만 검토한다. OAuth 기반 브랜치가 먼저 통합됐다면 최신 `develop` 반영 후 Target을 `develop`로 변경한다.

> 현재 구현 경로는 `/api/notion/**`이다. 프로젝트 API 컨벤션에 따라 버전 세그먼트를 사용하지 않는다.

## 제공 API

```http
GET /api/notion/connection
Authorization: Bearer {serviceAccessToken}
```

연결된 사용자는 `200 OK`와 공개 가능한 Workspace 정보를 받는다.

```json
{
  "success": true,
  "status": 200,
  "data": {
    "connected": true,
    "status": "ACTIVE",
    "workspaceId": "workspace-id",
    "workspaceName": "Workspace",
    "workspaceIcon": "https://example.com/icon.png",
    "connectedAt": "2026-07-24T10:00:00Z",
    "updatedAt": "2026-07-24T10:00:00Z"
  }
}
```

연결되지 않은 사용자는 오류가 아니라 정상 상태를 받는다.

```json
{
  "success": true,
  "status": 200,
  "data": {
    "connected": false,
    "status": null,
    "workspaceId": null,
    "workspaceName": null,
    "workspaceIcon": null,
    "connectedAt": null,
    "updatedAt": null
  }
}
```

## 설계 원칙

### 1. 연결 정보 조회와 실제 연결 진단을 분리한다

`GET /connection`은 PostgreSQL의 `notion_connection`만 조회한다. Access Token을 복호화하거나 Notion API를 호출하거나 Token을 갱신하지 않는다.

실제 Provider 통신 가능 여부는 기존 API가 담당한다.

```http
GET /api/notion/connection/diagnosis
Authorization: Bearer {serviceAccessToken}
```

이 분리로 설정 화면의 단순 상태 조회가 Notion 장애, Network 지연 또는 Rate Limit에 영향받지 않는다. 대신 `connected=true`는 저장된 연결의 존재를 의미하며 현재 Token의 실시간 유효성을 보장하지 않는다.

### 2. 미연결은 정상 상태다

연결되지 않은 사용자는 `404`가 아니라 `200 + connected=false`를 받는다. 프론트엔드는 예외 흐름 없이 연결 버튼과 연결 정보를 선택해서 표시할 수 있다.

### 3. 조회 소유자는 JWT Principal로만 결정한다

사용자 ID는 `@AuthenticationPrincipal Long userId`에서만 가져온다. Query Parameter, 요청 Body 또는 `X-User-Id` 같은 임의 Header를 조회 조건으로 사용하지 않는다.

### 4. Entity와 외부 응답을 분리한다

- `NotionConnection`: Token 암호문과 Provider 내부 식별자를 보관하는 영속 Entity
- `NotionConnectionInfo`: Service 내부 조회 결과
- `NotionConnectionResponse`: 외부 공개 필드를 고정한 HTTP 응답

Entity를 직접 직렬화하지 않으므로 다음 값은 응답에 포함되지 않는다.

- Access Token과 Refresh Token
- Token 암호문
- Bot ID
- Notion Owner ID
- OAuth 내부 메타데이터

## 구현 흐름

```text
GET /api/notion/connection
→ Spring Security가 JWT 검증
→ NotionConnectionController가 Principal userId 추출
→ NotionConnectionQueryService.getConnection(userId)
→ @Transactional(readOnly = true)
→ NotionConnectionRepository.findByServiceUserId(userId)
├─ 없음: NotionConnectionInfo.notConnected()
└─ 있음: NotionConnectionInfo.connected(entity)
→ NotionConnectionResponse.from(info)
→ ApiResponse.success(response)
```

`ACTIVE`와 `REAUTH_REQUIRED`는 모두 저장된 연결이 있으므로 `connected=true`다. 프론트엔드는 `status`로 정상 연결과 재인증 필요 상태를 구분한다.

## 주요 구현 파일

- `backend/src/main/java/com/sixmen/backend/integration/notion/controller/NotionConnectionController.java`
- `backend/src/main/java/com/sixmen/backend/integration/notion/controller/NotionConnectionResponse.java`
- `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionQueryService.java`
- `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionInfo.java`
- `backend/src/main/java/com/sixmen/backend/integration/notion/repository/NotionConnectionRepository.java`
- `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionConnectionQueryServiceTest.java`
- `backend/src/test/java/com/sixmen/backend/integration/notion/controller/NotionConnectionControllerTest.java`

설계 결정의 상세 배경은 `backend/docs/adr/0005-notion-connection-info-query.md`를 참고한다.

## 자동 테스트

명령은 저장소의 `backend` 디렉터리에서 실행한다. Java 21이 필요하다.

### 연결 정보 집중 테스트

```powershell
.\gradlew.bat test `
  --tests '*NotionConnectionQueryServiceTest' `
  --tests '*NotionConnectionControllerTest' `
  --console=plain --rerun-tasks
```

확인 항목:

- 미연결 `200 + connected=false`
- `ACTIVE`, `REAUTH_REQUIRED` 매핑
- JWT Principal 사용자 ID 사용
- 미인증 요청 `401`
- Token과 내부 식별 정보 미노출
- 기존 `/diagnosis` 회귀 방지

### Notion 전체 범위

```powershell
.\gradlew.bat test --tests 'com.sixmen.backend.integration.notion.*' --console=plain --rerun-tasks
```

### 전체 백엔드

```powershell
.\gradlew.bat test --console=plain --rerun-tasks
```

Push 전에는 집중 테스트와 전체 백엔드 테스트를 새로 실행하고 결과를 MR에 기록한다.

## 실제 Workspace 테스트 준비

OAuth 연결 준비와 환경변수 생성은 `backend/docs/notion/notion-oauth-postman-guide.md`를 먼저 따른다. 실제 Secret과 Token은 문서, Git, 로그에 기록하지 않는다.

필수 조건:

- Notion Public Integration Client ID와 Client Secret
- Redirect URI: `http://localhost:8080/api/notion/oauth/callback`
- 32-byte Base64 OAuth Cookie 암호화 키
- 32-byte Base64 Token 암호화 키
- 로컬 HTTP 환경의 `NOTION_COOKIE_SECURE=false`
- PostgreSQL과 Redis 실행
- JWT를 발급받을 서비스 사용자

백엔드는 다음 명령으로 실행한다.

```powershell
cd backend
.\gradlew.bat bootRun
```

## 수동 검증 시나리오

Postman Environment:

| 변수 | 값 |
|---|---|
| `baseUrl` | `http://localhost:8080` |
| `accessToken` | 로그인 응답의 서비스 Access Token |

### 시나리오 A: 미연결 상태

새 사용자 또는 `notion_connection`이 없는 사용자 JWT로 요청한다.

```http
GET {{baseUrl}}/api/notion/connection
Authorization: Bearer {{accessToken}}
```

검증:

- HTTP `200`
- `data.connected=false`
- Workspace 필드와 시각 필드가 `null`
- 응답에 `token`, `ciphertext`, `botId`, `notionOwnerId`가 없음
- 서버가 Notion API를 호출하지 않아 Provider 장애와 무관하게 응답함

### 시나리오 B: OAuth 연결 후 상태 조회

1. `POST /api/notion/oauth/authorize`를 호출한다.
2. 반환된 승인 URL을 브라우저에서 열고 Workspace와 Page를 승인한다.
3. OAuth Attempt Cookie를 유지한 Postman에서 Callback을 완료한다.
4. 동일한 서비스 JWT로 연결 정보를 조회한다.

```http
GET {{baseUrl}}/api/notion/connection
Authorization: Bearer {{accessToken}}
```

검증:

- HTTP `200`
- `data.connected=true`
- `data.status=ACTIVE`
- OAuth에서 선택한 Workspace ID와 이름이 일치
- Token과 내부 식별 정보 미노출

### 시나리오 C: 저장 상태와 실시간 진단 비교

연결 정보 조회 직후 진단 API를 호출한다.

```http
GET {{baseUrl}}/api/notion/connection/diagnosis
Authorization: Bearer {{accessToken}}
```

- `/connection`: DB에 저장된 연결 상태를 반환
- `/diagnosis`: 실제 Notion `GET /v1/users/me` 결과를 반환

두 API가 모두 `200`이면 저장과 Provider 통신이 모두 정상이다. `/connection`은 성공하지만 `/diagnosis`가 실패하면 저장된 연결은 존재하지만 재인증, Notion 권한 또는 Provider 상태를 확인해야 한다.

### 시나리오 D: 사용자 격리

1. 사용자 A로 OAuth 연결을 완료한다.
2. 연결하지 않은 사용자 B로 로그인한다.
3. 사용자 B JWT로 `/connection`을 호출한다.

사용자 B는 사용자 A의 Workspace 정보를 받지 않고 `connected=false`를 받아야 한다. 요청에 임의의 사용자 ID Header나 Query Parameter를 추가해도 결과가 바뀌면 안 된다.

## 판정 체크리스트

- [ ] 집중 테스트가 통과한다.
- [ ] Notion 전체 범위 테스트가 통과한다.
- [ ] 전체 백엔드 테스트 결과를 기록했다.
- [ ] 미연결 사용자가 `200 + connected=false`를 받는다.
- [ ] OAuth 연결 사용자가 `connected=true + ACTIVE`를 받는다.
- [ ] 실제 진단 API가 Provider Bot과 Workspace를 조회한다.
- [ ] 다른 사용자의 연결 정보가 노출되지 않는다.
- [ ] Token, 암호문, Bot ID, Owner ID가 연결 정보 응답에 없다.

## 알려진 후속 변경

- 후속 P0에서 API 기준 경로를 `/api/notion/**`로 전환한다.
- 팀 공유 연결 도입 시 사용자 소유 조회를 `X-Team-Id`와 TeamMember 소유권 검증으로 교체한다.
- 연결 해제 후 이 API가 `connected=false`로 바뀌는 통합 흐름은 연결 해제 브랜치가 통합된 뒤 검증한다.

## 2026-07-27 최신 develop 병합 검증 결과

- 반영한 `origin/develop`: `e417b3b`
- Notion 패키지 경로: `com.sixmen.backend.integration.notion`
- 연결 정보 집중 테스트(`NotionConnectionQueryServiceTest`, `NotionConnectionControllerTest`): 통과
- Notion 전체 범위 테스트(`com.sixmen.backend.integration.notion.*`): 통과
- 두 명령 모두 `BUILD SUCCESSFUL`

이 브랜치의 합격 조건은 연결 정보 집중 테스트와 Notion 전체 범위 테스트다. Auth와 Mattermost 등 변경 범위 밖의 도메인은 이번 최신화의 필수 검증 범위에서 제외한다.
