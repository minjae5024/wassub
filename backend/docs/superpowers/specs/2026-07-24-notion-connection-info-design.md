# Notion 연결 정보 조회 설계

## 목표

JWT로 인증된 서비스 사용자가 자신의 Notion Workspace 연결 여부와 화면 표시에 필요한 공개 정보만 조회할 수 있게 한다.

## API 계약

- `GET /api/notion/connection`
- 기존 JWT 인증을 요구하며 사용자 ID는 `@AuthenticationPrincipal Long userId`에서 가져온다.
- 기존 `ApiResponse` 봉투로 `200 OK`를 반환한다.
- 연결이 없으면 `connected=false`이며 나머지 연결 정보는 `null`이다.
- 연결이 있으면 `connected=true`와 다음 정보를 반환한다.
  - `status`: `ACTIVE` 또는 `REAUTH_REQUIRED`
  - `workspaceId`
  - `workspaceName`
  - `workspaceIcon`
  - `connectedAt`
  - `updatedAt`

## 구조와 책임

- `NotionConnectionQueryService`: 읽기 전용 트랜잭션에서 인증 사용자 소유의 연결을 조회하고 내부 결과로 변환한다.
- `NotionConnectionInfo`: 연결 유무와 공개 가능한 연결 정보를 표현하는 애플리케이션 결과다.
- `NotionConnectionResponse`: 애플리케이션 결과를 외부 API JSON으로 변환한다.
- `NotionConnectionController`: JWT 사용자 ID를 Query Service에 전달하고 공통 응답 봉투로 반환한다.
- `NotionConnectionRepository`: 기존 `findByServiceUserId`를 그대로 사용한다.

## 보안 및 범위

- 요청 body, query parameter, 임의 헤더에서 사용자 ID를 받지 않는다.
- access token, refresh token, 암호문, bot ID, Notion owner ID는 응답에 포함하지 않는다.
- 조회 과정에서 실제 Notion API를 호출하거나 token을 갱신하지 않는다.
- 연결 정보 조회만 구현하며 연결 해제는 S15P11A502-77의 범위다.

## 검증

- 미인증 요청은 `401`이다.
- 연결이 없는 인증 사용자는 `200`과 `connected=false`를 받는다.
- 활성 연결과 재인증 필요 연결은 각각 정확한 상태 및 Workspace 정보를 받는다.
- JWT Principal의 사용자 ID가 Repository 조회에 사용된다.
- JSON 응답에 token과 내부 식별 정보가 포함되지 않는다.
