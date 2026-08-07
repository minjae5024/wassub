## Related Issue

> 아래 내용은 최초 사용자 소유 조회 구현 당시의 MR 기록이다. 현재 계약은
> [ADR-0009](../adr/0009-notion-workspace-owned-shared-connection.md)을 따른다.

- Closes S15P11A502-78

## 작업 요약

- JWT 인증 사용자가 자신의 Notion Workspace 연결 여부와 공개 정보를 조회하는 API를 구현했습니다.
- 미연결 상태도 정상 상태로 취급해 `200 OK`와 `connected=false`를 반환합니다.

## 주요 변경 사항

### 연결 정보 조회 API

- `GET /api/notion/connection`을 추가했습니다.
- 사용자 ID는 요청 값이 아닌 기존 JWT Principal에서만 가져옵니다.
- 단순 조회에서는 실제 Notion API나 token 갱신을 실행하지 않고 저장된 연결 정보만 조회합니다.

### 계층별 책임

- `NotionConnectionController`: JWT 사용자 ID를 전달하고 기존 `ApiResponse`로 응답합니다.
- `NotionConnectionQueryService`: 읽기 전용 트랜잭션에서 사용자별 연결을 조회합니다.
- `NotionConnectionInfo`: 연결 조회의 애플리케이션 내부 결과를 표현합니다.
- `NotionConnectionResponse`: 외부에 공개할 필드를 명시적으로 제한합니다.
- `NotionConnectionRepository`: 기존 `findByServiceUserId`를 재사용합니다.

### 보안 경계

- access token, refresh token과 각 token의 암호문을 반환하지 않습니다.
- bot ID와 Notion owner ID 등 내부 식별자를 반환하지 않습니다.
- query parameter나 `X-User-Id` Header로 다른 사용자 연결을 조회할 수 없습니다.

## 테스트

- [x] 미인증 요청 `401` 확인
- [x] 미연결 사용자 `200 + connected=false` 확인
- [x] `ACTIVE`, `REAUTH_REQUIRED` 상태와 Workspace 정보 확인
- [x] JWT Principal의 사용자 ID가 조회에 사용되는지 확인
- [x] 응답의 token 및 내부 식별 정보 미노출 확인
- [x] 기존 `/diagnosis` endpoint 회귀 테스트 통과
- [x] 백엔드 전체 테스트 통과

## 요청 및 응답 예시

```http
GET /api/notion/connection
Authorization: Bearer {serviceAccessToken}
```

연결된 경우:

```json
{
  "success": true,
  "status": 200,
  "data": {
    "connected": true,
    "status": "ACTIVE",
    "workspaceId": "...",
    "workspaceName": "...",
    "workspaceIcon": "...",
    "connectedAt": "2026-07-24T05:00:00Z",
    "updatedAt": "2026-07-24T05:00:00Z"
  }
}
```

연결되지 않은 경우:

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

## 기타 참고 사항

- 이 API의 `connected=true`는 DB에 연결이 저장되어 있다는 의미이며 token의 실시간 유효성을 보장하지 않습니다.
- 실제 Notion 통신 가능 여부는 기존 `GET /api/notion/connection/diagnosis`로 확인합니다.
- 결정 배경은 [`ADR-NOTION-0001`](../adr/0005-notion-connection-info-query.md)에 정리했습니다.
- 연결 해제는 S15P11A502-77의 후속 작업 범위입니다.
