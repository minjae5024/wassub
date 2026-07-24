# Notion 실제 API 통신 구현 계획

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 저장된 Notion 연결로 `GET /v1/users/me`를 호출하고, access token이 거부되면 안전하게 한 번 갱신한 뒤 원 요청을 정확히 한 번 재시도한다.

**Architecture:** provider HTTP 호출은 `NotionApiClient` 경계에 두고, `NotionApiService`가 연결 조회·token 복호화·401 갱신·단일 재시도를 조율한다. `NotionTokenRefreshService`는 401을 발생시킨 access-token 암호문과 잠금 후 현재 암호문을 비교하여 다른 요청이 이미 갱신한 경우 중복 refresh를 생략한다. 인증된 진단 API는 token을 노출하지 않고 `/v1/users/me`의 안전한 bot/workspace 정보만 공통 응답 봉투로 반환한다.

**Tech Stack:** Java 21, Spring Boot 4.1, Spring Framework RestClient, Spring Data JPA, Spring Security, MockRestServiceServer, JUnit 5, Mockito

## Global Constraints

- 공식 Notion API base URI는 기본값 `https://api.notion.com`이며 절대 HTTPS URI만 허용한다.
- 실제 검증 호출은 권한 수준과 무관한 `GET /v1/users/me`만 구현한다.
- 모든 Notion API 요청에 `Authorization: Bearer {accessToken}`, `Notion-Version: {apiVersion}`, `Accept: application/json`을 설정한다.
- `401`에서만 token 갱신을 시도하고, 갱신 후 원 요청은 정확히 한 번만 재시도한다.
- 재시도 결과가 다시 `401`이면 추가 갱신이나 재시도를 하지 않고 재인증 필요로 처리한다.
- `403`은 권한 부족, `404`는 접근 대상 없음, `409`는 충돌, `429`는 rate limit, `5xx`는 provider 장애, 네트워크 오류는 network failure, 잘못된 2xx 응답은 invalid response로 분류한다.
- 동시 401 요청은 실패에 사용된 access-token 암호문과 잠금 후 현재 암호문을 비교하여 이미 갱신된 경우 refresh token을 다시 사용하지 않는다.
- access token, refresh token, Authorization header, 외부 오류 응답 원문은 로그·예외 메시지·API 응답·`toString()`에 노출하지 않는다.
- Controller는 외부 API Client를 직접 호출하지 않고 Service만 호출한다.
- 사용자 ID는 기존 JWT `@AuthenticationPrincipal Long`에서만 가져오며 body나 임의 헤더로 받지 않는다.
- 새 외부 HTTP 라이브러리와 자동 재시도 라이브러리를 추가하지 않는다.
- 기존 사용자 소유 변경 파일은 수정하거나 커밋하지 않는다.

---

### Task 1: Notion API 설정·실패 모델·`users/me` Client

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionApiProperties.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionApiClient.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionBotUser.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionApiFailure.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionApiException.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClient.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthConfiguration.java`
- Modify: `backend/src/main/resources/application.yml`
- Modify: `backend/src/test/resources/application-test.yml`
- Test: corresponding `config` and `client` tests

**Interfaces:**
- Produces: `NotionBotUser NotionApiClient.retrieveCurrentBot(String accessToken)`
- Produces: `NotionApiException.failure()` returning `NotionApiFailure`
- Produces: `NotionApiProperties(URI baseUri)` with prefix `integration.notion.api`

- [ ] **Step 1: Write failing model and binding tests**

  Test that HTTPS base URI binds, HTTP/relative URI is rejected, bot result requires `id`, `object=user`, `type=bot`, and exception/toString output contains no token or provider body.

- [ ] **Step 2: Run RED tests**

  Run `gradlew test --tests '*NotionApiPropertiesTest' --tests '*NotionApiClientTest'`; expect compilation failure because the types do not exist.

- [ ] **Step 3: Implement minimal model and configuration**

  Use these exact public contracts:

  ```java
  public interface NotionApiClient {
      NotionBotUser retrieveCurrentBot(String accessToken);
  }

  public enum NotionApiFailure {
      UNAUTHORIZED, FORBIDDEN, NOT_FOUND, CONFLICT, RATE_LIMITED,
      PROVIDER_UNAVAILABLE, NETWORK_ERROR, INVALID_RESPONSE, UNKNOWN_PROVIDER_ERROR
  }
  ```

- [ ] **Step 4: Write failing HTTP request, response, and status mapping tests**

  Verify `GET https://api.notion.com/v1/users/me`, Bearer header, `Notion-Version`, Accept header, nullable display fields, every failure mapping, network failure, malformed 2xx, and secret non-exposure using `MockRestServiceServer`.

- [ ] **Step 5: Run RED HTTP tests**

  Run `gradlew test --tests '*RestClientNotionApiClientTest'`; expect missing implementation failure.

- [ ] **Step 6: Implement `RestClientNotionApiClient` and Bean assembly**

  Build the endpoint with `UriComponentsBuilder.fromUri(baseUri).pathSegment("v1", "users", "me")`; never concatenate query or token strings. Reuse `notionRestClientBuilder` so OAuth exchange, refresh, and API calls share timeout policy.

- [ ] **Step 7: Run GREEN tests and commit**

  Run all Task 1 tests plus existing Notion client/config tests, then commit `feat: [S15P11A502-64] Notion users me API Client 구현`.

### Task 2: Access-token 스냅샷과 중복 refresh 방지

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionAccessTokenSnapshot.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionUnavailableException.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionAccessTokenService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionTokenRefreshOutcome.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionTokenRefreshService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthCallbackConfiguration.java`
- Test: corresponding service tests

**Interfaces:**
- Produces: `NotionAccessTokenSnapshot load(Long serviceUserId)` containing plaintext `accessToken` and internal `accessTokenCiphertext`; its `toString()` masks both.
- Produces: `NotionTokenRefreshOutcome refreshIfUnchanged(Long serviceUserId, String rejectedAccessTokenCiphertext)`.
- `NotionTokenRefreshOutcome` adds `ALREADY_REFRESHED`.

- [ ] **Step 1: Write failing token-loading tests**

  Verify positive user ID, missing connection, `REAUTH_REQUIRED`, token decrypt failure, successful decrypt, and secret-masked `toString()`.

- [ ] **Step 2: Run RED token-loading tests**

  Run `gradlew test --tests '*NotionAccessTokenServiceTest'`; expect missing types.

- [ ] **Step 3: Implement minimal token snapshot Service**

  Query without a write lock, reject missing/inactive connections with the same safe exception, decrypt only with `ACCESS_TOKEN`, and never log plaintext.

- [ ] **Step 4: Write failing stale-401 refresh tests**

  Verify equal ciphertext performs refresh, different ciphertext returns `ALREADY_REFRESHED` without decrypting/calling refresh Client, and legacy `refresh(serviceUserId)` behavior remains covered or is replaced consistently.

- [ ] **Step 5: Run RED stale-401 tests**

  Run `gradlew test --tests '*NotionTokenRefreshServiceTest'`; expect missing overload/outcome failure.

- [ ] **Step 6: Implement comparison inside the pessimistic lock**

  `refreshIfUnchanged` must acquire `findByServiceUserIdForUpdate` first, compare the rejected ciphertext using `Objects.equals`, then execute existing refresh logic only when unchanged. Do not compare plaintext tokens.

- [ ] **Step 7: Run GREEN tests and commit**

  Run Task 2 tests and repository lock integration test, then commit `feat: [S15P11A502-64] Notion 중복 token 갱신 방지`.

### Task 3: 401 refresh와 단일 재시도 조율

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionApiService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthCallbackConfiguration.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionApiServiceTest.java`

**Interfaces:**
- Consumes: `NotionAccessTokenService.load`, `NotionApiClient.retrieveCurrentBot`, `NotionTokenRefreshService.refreshIfUnchanged`.
- Produces: `NotionBotUser retrieveCurrentBot(Long serviceUserId)`.

- [ ] **Step 1: Write failing orchestration tests**

  Verify first-call success, non-401 failure passthrough, `401 -> REFRESHED -> reload -> one retry`, `401 -> ALREADY_REFRESHED -> reload -> one retry`, refresh reauthentication outcome, temporary refresh failure passthrough, and second 401 stops without a third API call or second refresh.

- [ ] **Step 2: Run RED tests**

  Run `gradlew test --tests '*NotionApiServiceTest'`; expect missing Service.

- [ ] **Step 3: Implement exactly one explicit retry**

  Use straight-line code rather than a retry loop: load snapshot, call once, catch only `UNAUTHORIZED`, call `refreshIfUnchanged`, reload, call once more. Convert a second `UNAUTHORIZED` to `NotionConnectionUnavailableException`; propagate other provider failures unchanged.

- [ ] **Step 4: Run GREEN tests and commit**

  Run Task 3 tests plus Tasks 1–2 tests, then commit `feat: [S15P11A502-64] Notion API 401 token 갱신 재시도 구현`.

### Task 4: 인증 기반 연결 진단 API와 전체 검증

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/controller/NotionConnectionController.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/controller/NotionConnectionDiagnosisResponse.java`
- Modify: `backend/src/main/java/com/sixmen/backend/global/exception/GlobalExceptionHandler.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/controller/NotionConnectionControllerTest.java`
- Test: update global exception tests if present

**Interfaces:**
- Produces: `GET /api/v1/notion/connection/diagnosis`
- Response data: `botId`, nullable `botName`, nullable `botAvatarUrl`, nullable `workspaceId`, nullable `workspaceName`; no token fields.

- [ ] **Step 1: Write failing Controller security and response tests**

  Verify unauthenticated rejection, authenticated JWT principal passed to Service, common `ApiResponse` envelope, safe bot/workspace response, no token/secret fields, and no `userId` input channel.

- [ ] **Step 2: Run RED Controller tests**

  Run `gradlew test --tests '*NotionConnectionControllerTest'`; expect missing Controller/DTO failure.

- [ ] **Step 3: Implement Controller and safe error mapping**

  Controller receives only `@AuthenticationPrincipal Long userId`. Map unavailable/re-authentication to `409`, forbidden to `403`, not found to `404`, rate limit to `429`, provider/network to `503`, invalid/unknown provider response to `502`; return fixed Korean messages and log only failure category/path.

- [ ] **Step 4: Run GREEN security and error tests**

  Verify the endpoint is not `permitAll`, external error bodies and tokens are absent, and the successful response uses the existing envelope.

- [ ] **Step 5: Run all tests and build**

  Run `gradlew test --console=plain --rerun-tasks` and `gradlew build --console=plain`; require zero failures.

- [ ] **Step 6: Commit**

  Commit Controller/DTO as `feat: [S15P11A502-64] Notion 연결 진단 API 구현` and exception mapping/test-only adjustments as a separate `test` or `fix` commit when independently reviewable.

## Manual verification boundary

- Automated tests use `MockRestServiceServer`; they do not contact Notion.
- Live verification requires a completed OAuth connection and calls `GET /api/v1/notion/connection/diagnosis` with the service JWT.
- A normal live call validates stored access-token decryption and `GET /v1/users/me` communication.
- Live 401 refresh requires a legitimately expired/revoked access token while the refresh token remains valid; DB ciphertext must not be manually replaced with plaintext or fabricated ciphertext.
