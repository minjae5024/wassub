# ADR-NOTION-0001: Notion 연결 정보는 저장된 연결을 기준으로 조회한다

- 상태: 승인
- 결정일: 2026-07-24
- 관련 이슈: S15P11A502-78

> 소유권과 API 경로는 [ADR-0009](0009-notion-workspace-owned-shared-connection.md)로
> 변경되었다. DB 기반 조회와 응답 필드 제한에 관한 결정은 그대로 유효하다.

## 맥락

Notion OAuth 연결이 완료되면 프론트엔드는 현재 사용자가 Workspace에 연결되어 있는지, 정상적으로 사용할 수 있는 상태인지 화면에 표시해야 한다.

기존 진단 API는 저장된 access token으로 Notion의 `GET /v1/users/me`를 실제 호출한다. 이 방식은 provider의 현재 응답을 검증할 수 있지만, 단순한 화면 조회에도 외부 네트워크와 token 갱신 로직을 실행한다. Notion 장애나 rate limit이 발생하면 연결 설정 화면까지 불안정해질 수 있다.

또한 연결되지 않은 상태는 예외가 아니라 사용자가 OAuth 연결을 시작하기 전의 정상적인 상태다. 프론트엔드는 미연결, 정상 연결, 재인증 필요 상태를 하나의 조회 결과로 구분할 수 있어야 한다.

## 결정

`GET /api/workspaces/{workspaceId}/integrations/notion/connection`은 JWT 사용자가 참여한 WASSUB
워크스페이스의 공유 `NotionConnection`을 DB에서만 조회한다.

1. 사용자 ID는 기존 JWT Principal에서만 가져오고 path의 workspaceId에 대한 MEMBER 이상 권한을 확인한다.
2. `NotionConnectionRepository.findByServiceWorkspaceId`로 워크스페이스 공유 연결을 조회한다.
3. 연결이 없으면 `404` 대신 `200 OK`와 `connected=false`를 반환한다.
4. 연결이 있으면 `connected=true`와 상태, Workspace 공개 정보, 연결·수정 시각만 반환한다.
5. 조회 과정에서는 실제 Notion API를 호출하거나 token을 갱신하지 않는다.
6. provider 통신 가능 여부는 같은 워크스페이스 경로의 `/diagnosis`에서 별도로 진단한다.

응답에서 공개하는 값은 다음으로 제한한다.

- `connected`
- `status`
- `workspaceId`
- `workspaceName`
- `workspaceIcon`
- `connectedAt`
- `updatedAt`

## 선택 이유

### 미연결 상태를 `200 OK`로 표현

미연결은 존재하지 않는 API 자원이 아니라 현재 사용자의 유효한 연결 상태다. 프론트엔드는 HTTP 예외 처리 없이 `connected` 값으로 연결 화면과 연결 시작 버튼을 결정할 수 있다.

### 저장 정보 조회와 실제 연결 진단을 분리

화면 표시에 필요한 조회는 빠르고 안정적인 DB 읽기로 처리한다. 실제 token 유효성, Notion 장애, 네트워크 오류는 진단 API에서만 확인한다. 이를 통해 단순 조회가 외부 API 상태나 rate limit에 영향을 받지 않는다.

### 내부 결과와 HTTP 응답을 분리

Service는 `NotionConnectionInfo`를 반환하고 Controller는 이를 `NotionConnectionResponse`로 변환한다. Service가 HTTP 응답 DTO에 의존하지 않으며, 외부에 공개할 필드를 Controller 경계에서 다시 제한할 수 있다.

## 검토한 대안

### 조회할 때마다 Notion API 호출

항상 최신 provider 상태를 확인할 수 있지만 화면 조회마다 네트워크 비용이 발생한다. Notion 장애나 rate limit이 연결 정보 화면까지 전파되므로 채택하지 않았다.

### 연결이 없으면 `404 Not Found` 반환

REST 자원 부재로 해석할 수 있지만, 이 서비스에서 미연결은 사용자가 정상적으로 도달할 수 있는 상태다. 프론트엔드가 연결 여부를 예외 흐름으로 처리해야 하므로 채택하지 않았다.

### Entity를 Controller에서 직접 반환

구현은 짧아지지만 token 암호문, bot ID, Notion owner ID 같은 내부 정보가 직렬화될 위험이 있다. Entity 변경이 외부 API 계약을 의도치 않게 바꿀 수도 있어 채택하지 않았다.

## 구현 구조

- `NotionConnectionController`
  - JWT Principal과 workspaceId로 멤버십을 확인하고 공통 `ApiResponse`로 반환한다.
  - DB 조회 endpoint와 실제 Notion 진단 endpoint의 HTTP 경계를 담당한다.
- `NotionConnectionQueryService`
  - 읽기 전용 트랜잭션에서 현재 WASSUB 워크스페이스의 연결을 조회한다.
  - 유효하지 않은 워크스페이스 ID는 Repository 호출 전에 거부한다.
- `NotionConnectionInfo`
  - 연결 유무와 공개 가능한 연결 정보를 나타내는 애플리케이션 내부 결과다.
- `NotionConnectionResponse`
  - 외부 JSON에 공개할 필드를 명시적으로 고정한다.
- `NotionConnectionRepository`
  - `findByServiceWorkspaceId`로 워크스페이스 소유 연결을 조회한다.

## 보안 규칙

- 조회 권한은 반드시 JWT Principal의 워크스페이스 멤버십으로 결정한다.
- 다음 값은 응답 DTO에 포함하지 않는다.
  - access token과 refresh token
  - access token과 refresh token의 암호문
  - bot ID
  - Notion owner ID
- 연결 정보 조회를 이유로 token을 복호화하지 않는다.
- MEMBER가 아닌 사용자는 다른 workspaceId를 path로 전달해도 조회할 수 없다.

## 결과

### 장점

- 외부 API 상태와 무관하게 연결 설정 화면을 빠르게 표시할 수 있다.
- 미연결, 정상 연결, 재인증 필요 상태를 하나의 응답 계약으로 처리할 수 있다.
- Entity와 외부 응답 사이에 명시적인 보안 경계가 생긴다.
- 연결 조회와 실제 provider 진단의 책임이 구분된다.

### 단점

- `connected=true`가 현재 token의 실제 유효성을 보장하지는 않는다.
- 최신 provider 상태가 필요하면 별도의 진단 API를 추가 호출해야 한다.
- DB 상태와 Notion의 실제 상태 사이에 일시적인 차이가 존재할 수 있다.

## 검증

- 미인증 요청은 `401`을 반환한다.
- 연결이 없으면 `200`과 `connected=false`를 반환한다.
- `ACTIVE`와 `REAUTH_REQUIRED` 상태를 구분해 반환한다.
- JWT Principal의 사용자 ID만 Repository 조회에 사용한다.
- 응답 JSON에 token과 내부 식별 정보가 포함되지 않는지 확인한다.
- 기존 `/diagnosis` endpoint 동작이 유지되는지 확인한다.

## 후속 작업

- 연결 해제 후 이 API가 `connected=false`를 반환하는 통합 흐름을 검증한다.
- 필요하면 프론트엔드에서 연결 정보 조회와 실제 연결 진단의 호출 시점을 분리한다.
