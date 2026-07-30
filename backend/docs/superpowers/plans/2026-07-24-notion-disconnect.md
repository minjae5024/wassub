# Notion Disconnect Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** JWT 인증 사용자의 Notion access token을 provider에서 폐기하고 로컬 연결을 멱등하게 삭제하는 API를 구현한다.

**Architecture:** RestClient 기반 revoke Adapter를 추가하고, 기존 token Cipher와 비관적 잠금 Repository를 사용하는 Disconnect Service가 외부 폐기 후 DB 삭제를 조정한다. Controller는 기존 JWT Principal만 Service에 전달하고 성공 시 204를 반환한다.

**Tech Stack:** Java 21, Spring Boot, Spring MVC, Spring Security, Spring Data JPA, RestClient, JUnit 5, Mockito, MockRestServiceServer, MockMvc

## Global Constraints

- Endpoint는 정확히 `DELETE /api/notion/connection`이다.
- 사용자 ID는 `@AuthenticationPrincipal Long userId`에서만 가져온다.
- 연결이 없거나 해제가 완료되면 `204 No Content`이며 응답 body가 없다.
- Notion revoke 요청은 `POST properties.revokeUri()`이고 HTTP Basic, `Content-Type: application/json`, `Accept: application/json`, `Notion-Version` Header를 사용한다.
- revoke body는 `{"token":"{복호화한 access token}"}`이다.
- 성공 `200` 응답은 JSON `request_id`가 표준 UUID여야만 신뢰한다. 빈 본문·JSON 형식 오류·누락/비정상 `request_id`는 `INVALID_RESPONSE`로 분류한다.
- `400`은 invalid token을 뜻한다고 단정할 수 없으므로 `UNKNOWN_PROVIDER_ERROR`로 분류해 로컬 연결을 보존한다. `401/403`은 `CLIENT_AUTHENTICATION_FAILED`, `429`는 `RATE_LIMITED`, `5xx`는 `PROVIDER_UNAVAILABLE`, 네트워크는 `NETWORK_ERROR`로 분류한다.
- 실제 revoke 성공에서만 로컬 연결을 삭제한다. 기존 `TOKEN_REJECTED` fallback은 호환성을 위해 유지하되 HTTP Client는 생성하지 않는다.
- 연결 없음, provider 실패, 복호화 실패에는 불필요한 삭제 또는 외부 호출을 하지 않는다.
- `findByServiceUserIdForUpdate` 잠금 조회를 사용하며 외부 폐기와 삭제를 하나의 트랜잭션 경계에서 직렬화한다.
- access token, token 암호문, Client Secret, Basic Header와 provider 오류 원문을 로그·예외·응답·toString에 포함하지 않는다.
- 기존 OAuth 시작, callback, token 갱신, 진단 기능과 DB 스키마를 변경하지 않는다.
- 새 클래스와 함수의 한글 주석은 구현 이유, 보안 규칙, 처리 순서와 외부 제약을 설명하고 코드 동작을 단순 반복하지 않는다.
- 각 프로덕션 변경 전에 실패 테스트를 작성하고 올바른 이유로 실패하는지 확인한다.

---

### Task 1: Notion token revoke HTTP Client

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionTokenRevokeClient.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionTokenRevokeFailure.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionTokenRevokeException.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/RestClientNotionTokenRevokeClient.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthProperties.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthConfiguration.java`
- Modify: `backend/src/main/resources/application.yml`
- Modify: `backend/.example.env`
- Create: `backend/src/test/java/com/sixmen/backend/integration/notion/client/RestClientNotionTokenRevokeClientTest.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/config/NotionOAuthPropertiesTest.java`
- Modify: NotionOAuthProperties 생성자를 사용하는 기존 테스트

**Interfaces:**
- Produces: `void NotionTokenRevokeClient.revoke(String accessToken)`
- Produces: `URI NotionOAuthProperties.revokeUri()`
- Produces: `NotionTokenRevokeFailure NotionTokenRevokeException.failure()`

- [ ] 실패 테스트에서 HTTPS revoke URI 검증, 정확한 HTTP 요청, 200 성공, 상태별 오류 분류, 네트워크 오류와 민감정보 미노출을 정의한다.
- [ ] `cd backend; .\gradlew.bat test --tests '*NotionTokenRevoke*' --tests '*NotionOAuthPropertiesTest' --console=plain`으로 새 타입 부재 또는 필드 부재 실패를 확인한다.
- [ ] 인터페이스, 실패 모델과 RestClient 구현을 최소 작성하고 `integration.notion.oauth.revoke-uri`를 `${NOTION_REVOKE_URI:https://api.notion.com/v1/oauth/revoke}`로 바인딩한다.
- [ ] `NotionOAuthConfiguration`에 공통 timeout RestClient를 사용하는 Client Bean을 등록한다.
- [ ] 대상 테스트를 실행해 통과를 확인한다.
- [ ] 변경 파일만 `feat: [S15P11A502-77] Notion token revoke Client 구현`으로 커밋한다.

### Task 2: 잠금 기반 연결 해제 Service

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionDisconnectService.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionDisconnectOutcome.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthCallbackConfiguration.java`
- Create: `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionConnectionDisconnectServiceTest.java`

**Interfaces:**
- Consumes: `Optional<NotionConnection> NotionConnectionRepository.findByServiceUserIdForUpdate(Long serviceUserId)`
- Consumes: `String NotionTokenCipher.decrypt(String ciphertext, NotionTokenPurpose.ACCESS_TOKEN)`
- Consumes: `void NotionTokenRevokeClient.revoke(String accessToken)`
- Produces: `NotionConnectionDisconnectOutcome NotionConnectionDisconnectService.disconnect(Long serviceUserId)`

- [ ] 실패 테스트에서 연결 없음, 정상 revoke 후 삭제, `TOKEN_REJECTED` 후 삭제, 다른 provider 실패 시 유지, 복호화 실패 시 유지, 양수 userId와 잠금 조회를 정의한다.
- [ ] `cd backend; .\gradlew.bat test --tests '*NotionConnectionDisconnectServiceTest' --console=plain`으로 Service 부재 실패를 확인한다.
- [ ] `@Transactional` Service에서 잠금 조회, access token 복호화, revoke, 조건부 삭제를 최소 구현하고 Bean을 등록한다.
- [ ] 대상 테스트를 실행해 통과를 확인한다.
- [ ] 변경 파일만 `feat: [S15P11A502-77] Notion 연결 해제 Service 구현`으로 커밋한다.

### Task 3: JWT 연결 해제 API와 오류 응답

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/controller/NotionConnectionController.java`
- Modify: `backend/src/main/java/com/sixmen/backend/global/exception/GlobalExceptionHandler.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/controller/NotionConnectionControllerTest.java`

**Interfaces:**
- Consumes: `NotionConnectionDisconnectOutcome NotionConnectionDisconnectService.disconnect(Long serviceUserId)`
- Produces: `ResponseEntity<Void> NotionConnectionController.disconnect(Long userId)`

- [ ] Controller 실패 테스트에서 미인증 401, 연결 있음·없음 204, body 없음, JWT 사용자 ID 전달과 임의 userId 무시를 정의한다.
- [ ] 오류 응답 테스트에서 revoke 실패 분류가 502, 429, 503의 안전한 메시지로 변환되고 token·Client Secret·provider 원문이 없는지 정의한다.
- [ ] `cd backend; .\gradlew.bat test --tests '*NotionConnectionControllerTest' --console=plain`으로 DELETE 매핑 부재 실패를 확인한다.
- [ ] 기존 Controller에 `@DeleteMapping`을 추가하고 GlobalExceptionHandler에 revoke 실패 분류를 기존 Notion 오류 정책과 일치하게 매핑한다.
- [ ] 대상 테스트와 `cd backend; .\gradlew.bat test --console=plain --rerun-tasks` 전체 테스트를 실행한다.
- [ ] 변경 파일만 `feat: [S15P11A502-77] Notion 연결 해제 API 구현`으로 커밋한다.
