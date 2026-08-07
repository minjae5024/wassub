## Related Issue

> 아래 내용은 최초 사용자 소유 OAuth 구현 당시의 MR 기록이다. 현재 계약은
> [ADR-0009](../adr/0009-notion-workspace-owned-shared-connection.md)을 따른다.

- Closes S15P11A502-64

## 작업 요약

- 서비스 JWT 사용자와 Notion Workspace를 연결하는 Public OAuth 흐름을 구현했습니다.
- OAuth 시작부터 callback 검증, token 암호화 저장, 갱신 및 실제 Notion 연결 진단까지 한 흐름으로 구성했습니다.

## 주요 변경 사항

### 1. OAuth 설정과 시도 정보 보호

- Notion OAuth 주소, Client 정보, callback URI와 유효시간을 외부 설정으로 분리하고 시작 시 검증합니다.
- 사용자 ID·state·returnPath·만료 시각을 `NotionOAuthAttempt`로 묶고 AES-256-GCM으로 암호화한 단기 HttpOnly 쿠키에 저장합니다.
- 담당 파일: `NotionOAuthProperties`가 설정을 검증하고, `NotionOAuthAttemptFactory`가 시도 문맥을 생성하며, `AesGcmNotionOAuthAttemptCookieCodec`과 `NotionOAuthAttemptCookieRepository`가 암호화 및 쿠키 수명주기를 담당합니다.

### 2. JWT 기반 OAuth 시작

- `POST /api/notion/oauth/authorize`에서 요청 body가 아닌 JWT Principal로 서비스 사용자 ID를 확인합니다.
- 허용된 `returnPath`만 받아 state와 승인 URL을 만들고, Attempt 쿠키와 승인 URL·만료 시각을 반환합니다.
- 담당 파일: `NotionOAuthController`가 JWT 사용자와 요청을 받고, `NotionOAuthStartService`가 실행 순서를 조정하며, `NotionAuthorizationUrlFactory`가 승인 URL을 생성합니다.

### 3. Callback 검증과 연결 저장

- callback은 JWT를 요구하지 않고, 일회성 쿠키에서 복원한 Attempt의 사용자 ID를 연결 소유자로 사용합니다.
- 쿠키 소비 → 만료 확인 → state 비교 → authorization code 교환 순서로 검증한 뒤에만 token Client를 호출합니다.
- Access/Refresh Token은 서로 다른 용도로 AES-GCM 암호화하고 Workspace·Bot·Owner 정보와 함께 PostgreSQL에 저장하거나 갱신합니다.
- 담당 파일: `NotionOAuthCallbackService`가 callback 검증을 조정하고, `RestClientNotionTokenClient`가 code를 token으로 교환하며, `NotionConnectionService`와 `NotionConnectionRepository`가 암호화된 연결을 저장합니다.

### 4. Token 갱신과 동시성 제어

- 만료 시각을 추측하지 않고 실제 Notion API가 `401`을 반환했을 때 한 번만 token을 갱신하고 재시도합니다.
- DB 잠금과 기존 access token 암호문 비교로 동시에 들어온 요청의 중복 갱신을 방지합니다.
- 갱신할 수 없는 연결은 재인증 필요 상태로 전환합니다.
- 담당 파일: `NotionTokenRefreshService`가 잠금과 갱신 순서를 관리하고, `RestClientNotionTokenRefreshClient`가 provider 갱신 요청을 보내며, `NotionAccessTokenService`가 최신 access token을 복원합니다.

### 5. 실제 Notion 통신 및 진단

- 저장한 token으로 Notion `GET /v1/users/me`를 호출하는 공통 Client 경계를 추가했습니다.
- `GET /api/notion/connection/diagnosis`에서 현재 JWT 사용자의 Bot·Workspace 공개 정보만 반환합니다.
- token, Client Secret과 provider 오류 원문은 API 응답과 예외 메시지에 노출하지 않습니다.
- 담당 파일: `RestClientNotionApiClient`가 Notion API를 호출하고, `NotionApiService`가 401 갱신·재시도를 조정하며, `NotionConnectionController`가 진단 API를 제공합니다.

## 테스트

- [x] Notion 도메인·쿠키 암호화·HTTP Client 단위 테스트 통과
- [x] OAuth 시작·callback·연결 저장·token 갱신 통합 테스트 통과
- [x] 백엔드 전체 테스트 통과
- [x] 변조 쿠키, state 불일치, token 필수값 누락과 provider 오류 매핑 검증
- [ ] 실제 Workspace를 이용한 OAuth E2E 최종 재검증

## 스크린샷 / 요청 및 응답 예시

### OAuth 시작

```http
POST /api/notion/oauth/authorize
Authorization: Bearer {serviceAccessToken}
Content-Type: application/json

{
  "returnPath": "/notion/complete"
}
```

```json
{
  "data": {
    "authorizationUrl": "https://api.notion.com/v1/oauth/authorize?...",
    "expiresAt": "2026-07-23T00:00:00Z"
  }
}
```

### 연결 진단

```http
GET /api/notion/connection/diagnosis
Authorization: Bearer {serviceAccessToken}
```

```json
{
  "data": {
    "botId": "...",
    "botName": "...",
    "botAvatarUrl": "...",
    "workspaceId": "...",
    "workspaceName": "..."
  }
}
```

## 기타 참고 사항

- OAuth callback은 Notion을 거쳐 들어오므로 서비스 JWT 대신 암호화 쿠키와 state로 요청 소유권을 검증합니다.
- OAuth Attempt 쿠키 키와 DB token 암호화 키는 서로 다른 32바이트 Base64 키를 사용해야 합니다.
- 연결 해제와 Page·Data Source 탐색 및 권한 진단은 후속 작업 범위입니다.
