# Notion Connection Info Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** JWT 인증 사용자가 자신의 Notion Workspace 연결 여부와 공개 정보를 조회하는 API를 구현한다.

**Architecture:** 기존 `NotionConnectionRepository`를 사용하는 읽기 전용 Query Service를 추가하고, 애플리케이션 결과와 외부 응답 DTO를 분리한다. 기존 `NotionConnectionController`에 조회 endpoint를 연결하며 실제 Notion API와 token 처리에는 접근하지 않는다.

**Tech Stack:** Java 21, Spring Boot, Spring MVC, Spring Security, Spring Data JPA, JUnit 5, Mockito, MockMvc

## Global Constraints

- Endpoint는 정확히 `GET /api/notion/connection`이다.
- 사용자 ID는 기존 JWT Principal인 `@AuthenticationPrincipal Long userId`에서만 가져온다.
- 연결 없음은 `404`가 아니라 `200 OK`와 `connected=false`로 표현한다.
- 응답 필드는 `connected`, `status`, `workspaceId`, `workspaceName`, `workspaceIcon`, `connectedAt`, `updatedAt`이다.
- access token, refresh token, token 암호문, bot ID, Notion owner ID를 외부 응답에 포함하지 않는다.
- 실제 Notion API 호출, token 갱신, 연결 해제, DB 스키마 변경을 구현하지 않는다.
- 기존 `ApiResponse`와 `NotionConnectionRepository.findByServiceUserId(Long)`를 재사용한다.
- 테스트가 먼저 실패한 것을 확인한 뒤 최소 구현한다.

---

### Task 1: Notion 연결 정보 조회 API

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionInfo.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionQueryService.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/controller/NotionConnectionResponse.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/controller/NotionConnectionController.java`
- Create: `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionConnectionQueryServiceTest.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/controller/NotionConnectionControllerTest.java`

**Interfaces:**
- Consumes: `Optional<NotionConnection> NotionConnectionRepository.findByServiceUserId(Long serviceUserId)`
- Produces: `NotionConnectionInfo NotionConnectionQueryService.getConnection(Long serviceUserId)`
- Produces: `NotionConnectionResponse NotionConnectionResponse.from(NotionConnectionInfo info)`
- Produces: `ApiResponse<NotionConnectionResponse> NotionConnectionController.getConnection(Long userId)`

- [ ] **Step 1: Query Service 실패 테스트 작성**

  `NotionConnectionQueryServiceTest`에 연결 없음, `ACTIVE`, `REAUTH_REQUIRED`, JWT에서 전달된 사용자 ID로 Repository를 조회하는 경우를 작성한다. 엔티티는 기존 `NotionConnection.create(...)`와 `markReauthenticationRequired(...)`를 사용해 구성하고 결과의 일곱 필드를 검증한다.

- [ ] **Step 2: Query Service 테스트 실패 확인**

  Run: `cd backend; .\gradlew.bat test --tests '*NotionConnectionQueryServiceTest' --console=plain`

  Expected: `NotionConnectionQueryService` 또는 `NotionConnectionInfo`가 없어 컴파일 실패한다.

- [ ] **Step 3: Query Service 최소 구현**

  `NotionConnectionInfo`는 일곱 응답 값을 불변 record로 보관하며 `notConnected()`와 `connected(NotionConnection)` 정적 팩터리를 제공한다. `NotionConnectionQueryService`는 Repository를 생성자 주입받고 `@Transactional(readOnly = true)`에서 사용자별 연결을 조회해 두 결과 중 하나로 변환한다. 사용자 ID는 null 또는 0 이하를 거부한다.

- [ ] **Step 4: Query Service 테스트 통과 확인**

  Run: `cd backend; .\gradlew.bat test --tests '*NotionConnectionQueryServiceTest' --console=plain`

  Expected: 모든 Query Service 테스트가 통과한다.

- [ ] **Step 5: Controller 실패 테스트 작성**

  기존 `NotionConnectionControllerTest`에 미인증 `401`, 연결 없음 응답, 활성 연결 응답, 재인증 필요 응답, Principal 사용자 ID 전달, JSON 민감정보 미노출을 추가한다. 기존 진단 endpoint 테스트는 유지한다.

- [ ] **Step 6: Controller 테스트 실패 확인**

  Run: `cd backend; .\gradlew.bat test --tests '*NotionConnectionControllerTest' --console=plain`

  Expected: `GET /api/notion/connection` 매핑 또는 새 응답 DTO가 없어 실패한다.

- [ ] **Step 7: Controller와 응답 DTO 최소 구현**

  `NotionConnectionResponse`는 내부 결과와 같은 일곱 필드를 가진 record이며 `from(NotionConnectionInfo)`로 변환한다. 기존 Controller에 Query Service를 주입하고 `@GetMapping` 메서드에서 Principal 사용자 ID를 넘긴 뒤 `ApiResponse.success(...)`로 감싼다. 기존 `/diagnosis` 동작은 변경하지 않는다.

- [ ] **Step 8: 대상 테스트와 전체 테스트 실행**

  Run: `cd backend; .\gradlew.bat test --tests '*NotionConnectionQueryServiceTest' --tests '*NotionConnectionControllerTest' --console=plain`

  Run: `cd backend; .\gradlew.bat test --console=plain`

  Expected: 대상 테스트와 전체 테스트가 모두 통과한다.

- [ ] **Step 9: 구현 커밋**

  새 기능의 프로덕션 코드와 테스트만 stage하고 다음 메시지로 커밋한다.

  `feat: [S15P11A502-78] Notion 연결 정보 조회 API 구현`
