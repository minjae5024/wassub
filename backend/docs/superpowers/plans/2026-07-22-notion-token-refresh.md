# Notion OAuth Token Refresh Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Notion refresh token을 사용해 token을 안전하게 갱신하고, 갱신 불가능한 연결은 `REAUTH_REQUIRED`로 전환한다.

**Architecture:** provider HTTP 계약은 `NotionTokenRefreshClient` 안에 격리하고, `NotionTokenRefreshService`가 비관적 잠금이 걸린 사용자별 연결 행에서 복호화·외부 호출·재암호화·상태 전환을 하나의 트랜잭션으로 처리한다. 8단계는 갱신 결과만 반환하며, 401을 발생시킨 실제 Notion API 요청 재시도는 9단계에 남긴다.

**Tech Stack:** Java 21, Spring Boot 4.1, Spring Framework 7.0.8 RestClient, Spring Data JPA, PostgreSQL/H2, JDK HttpClient, JUnit 5, AssertJ, Mockito, MockRestServiceServer

## Global Constraints

- 티켓 번호는 `S15P11A502-64`를 사용한다.
- Notion API `2026-03-11`의 `grant_type=refresh_token` 계약을 사용한다.
- `expires_in` 또는 `expires_at`을 임의로 만들거나 저장하지 않는다.
- refresh token, access token, Basic Authorization, Client Secret, 암호문, 외부 오류 응답 원문을 로그·예외 메시지·`toString()`·외부 DTO에 노출하지 않는다.
- 동일 사용자의 갱신은 `PESSIMISTIC_WRITE`로 직렬화하고 다른 사용자의 행은 잠그지 않는다.
- refresh HTTP 요청 중 DB 잠금을 유지하므로 connect/read timeout을 필수 설정으로 둔다.
- 8단계에서는 실제 Notion 일반 API 호출, 401 원본 요청 재시도, 스케줄러, Redis 잠금을 구현하지 않는다.
- 사용자 소유의 기존 dirty 문서와 관련 없는 untracked 파일을 수정하거나 커밋하지 않는다.
- 각 Task는 실패 테스트 확인 → 최소 구현 → 대상 테스트 통과 → 검토 → 작은 커밋 순서로 진행한다.
- 모든 Gradle 명령은 `backend` 디렉터리에서 실행한다.

---

### Task 1: Refresh 내부 모델과 Client 경계

**Files:**

- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionTokenRefreshClient.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionTokenRefreshResult.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionTokenRefreshFailure.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionTokenRefreshException.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/client/NotionTokenRefreshClientTest.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/client/NotionTokenRefreshResultTest.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/client/NotionTokenRefreshFailureTest.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/client/NotionTokenRefreshExceptionTest.java`

**Interfaces:**

- Produces: `NotionTokenRefreshResult NotionTokenRefreshClient.refresh(String refreshToken)`
- Produces: `NotionTokenRefreshResult(String accessToken, String tokenType, String refreshToken)`
- Produces: `NotionTokenRefreshFailure` enum 값 `REAUTHENTICATION_REQUIRED`, `RATE_LIMITED`, `PROVIDER_UNAVAILABLE`, `NETWORK_ERROR`, `INVALID_RESPONSE`, `UNKNOWN_PROVIDER_ERROR`
- Produces: `NotionTokenRefreshException.failure()`

- [ ] **Step 1: 결과 모델 실패 테스트 작성**

```java
@Test
void acceptsBearerResultAndReportsRefreshRotation() {
    NotionTokenRefreshResult result = new NotionTokenRefreshResult("new-access", "bearer", "new-refresh");
    assertThat(result.hasRotatedRefreshToken()).isTrue();
    assertThat(result.toString()).doesNotContain("new-access", "new-refresh");
}

@Test
void rejectsMissingAccessTokenAndNonBearerType() {
    assertThatThrownBy(() -> new NotionTokenRefreshResult(" ", "bearer", null))
            .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new NotionTokenRefreshResult("access", "mac", null))
            .isInstanceOf(IllegalArgumentException.class);
}
```

- [ ] **Step 2: 새 테스트를 실행해 타입 부재 Red 확인**

Run: `.\gradlew.bat test --tests '*NotionTokenRefreshResultTest' --console=plain`

Expected: `cannot find symbol`로 실패하며 기존 구현 오류는 없어야 한다.

- [ ] **Step 3: 최소 내부 모델과 안전한 예외 구현**

```java
public record NotionTokenRefreshResult(String accessToken, String tokenType, String refreshToken) {
    public boolean hasRotatedRefreshToken() { return refreshToken != null; }
    @Override public String toString() {
        return "NotionTokenRefreshResult[accessToken=***, tokenType=" + tokenType + ", refreshToken=***]";
    }
}

@FunctionalInterface
public interface NotionTokenRefreshClient {
    NotionTokenRefreshResult refresh(String refreshToken);
}
```

필수 문자열, nullable refresh token의 공백 거부, `bearer` 검증을 기존 `NotionTokenExchangeResult`와 동일한 방식으로 구현한다. 예외는 고정 메시지 `Notion token 갱신에 실패했습니다.`만 사용하고 실패 enum을 별도 필드로 보존한다.

- [ ] **Step 4: 모델·예외·Client 경계 테스트 통과 확인**

Run: `.\gradlew.bat test --tests '*NotionTokenRefresh*Test' --console=plain`

Expected: Task 1 테스트 전체 PASS.

- [ ] **Step 5: Task 1 커밋**

```powershell
git add -- backend/src/main/java/com/sixmen/backend/integration/notion/client backend/src/test/java/com/sixmen/backend/integration/notion/client
git commit -m "feat: [S15P11A502-64] Notion token 갱신 모델 추가"
```

---

### Task 2: Timeout 설정과 RestClient Refresh 구현

**Files:**

- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionHttpClientProperties.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/RestClientNotionTokenRefreshClient.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthConfiguration.java`
- Modify: `backend/src/main/resources/application.yml`
- Modify: `backend/src/test/resources/application-test.yml`
- Test: `NotionHttpClientPropertiesTest`, `RestClientNotionTokenRefreshClientTest`, 기존 Configuration 테스트

**Interfaces:**

- Consumes: `NotionTokenRefreshClient.refresh(String)`과 Task 1 실패 모델
- Produces: prefix `integration.notion.http`, 필드 `connectTimeout`, `readTimeout`
- Produces: `RestClientNotionTokenRefreshClient(RestClient, NotionOAuthProperties)`

- [ ] **Step 1: timeout 설정 실패 테스트 작성**

```java
@Test
void rejectsZeroOrExcessiveTimeout() {
    assertThatThrownBy(() -> new NotionHttpClientProperties(Duration.ZERO, Duration.ofSeconds(3)))
            .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new NotionHttpClientProperties(Duration.ofSeconds(3), Duration.ofSeconds(31)))
            .isInstanceOf(IllegalArgumentException.class);
}
```

두 timeout은 `0초 초과 30초 이하`로 고정한다. `application.yml`은 `NOTION_HTTP_CONNECT_TIMEOUT:3s`, `NOTION_HTTP_READ_TIMEOUT:5s`를 공개 기본값으로 사용한다.

- [ ] **Step 2: HTTP 요청 실패 테스트 작성 및 Red 확인**

```java
mockServer.expect(requestTo(properties.tokenUri()))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header(HttpHeaders.AUTHORIZATION,
                "Basic " + HttpHeaders.encodeBasicAuth("client-id", "client-secret", StandardCharsets.UTF_8)))
        .andExpect(header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
        .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE))
        .andExpect(header("Notion-Version", properties.apiVersion()))
        .andExpect(content().json("""
                {"grant_type":"refresh_token","refresh_token":"refresh-secret"}
                """))
        .andRespond(withSuccess("""
                {"access_token":"new-access","token_type":"bearer","refresh_token":"new-refresh"}
                """, MediaType.APPLICATION_JSON));
```

Run: `.\gradlew.bat test --tests '*RestClientNotionTokenRefreshClientTest' --console=plain`

Expected: 구현 클래스 부재로 FAIL.

- [ ] **Step 3: 최소 RestClient 구현**

`RestClientNotionTokenClient`의 Basic 인증, header, 상태/네트워크 처리 패턴을 그대로 사용하되 private 요청 DTO는 다음 필드만 가진다.

```java
private record RefreshRequest(
        @JsonProperty("grant_type") String grantType,
        @JsonProperty("refresh_token") String refreshToken
) {
    @Override public String toString() {
        return "RefreshRequest[grantType=" + grantType + ", refreshToken=***]";
    }
}
```

응답 DTO는 `access_token`, `token_type`, nullable `refresh_token`만 내부 결과로 매핑하고 나머지 Notion 응답 필드는 무시한다. 400·401·403은 `REAUTHENTICATION_REQUIRED`, 429는 `RATE_LIMITED`, 5xx는 `PROVIDER_UNAVAILABLE`, 네트워크는 `NETWORK_ERROR`, 2xx 매핑 오류는 `INVALID_RESPONSE`로 변환한다.

- [ ] **Step 4: timeout이 적용된 공통 Builder Bean 조립**

JDK `HttpClient`의 `connectTimeout`과 `JdkClientHttpRequestFactory#setReadTimeout`을 사용한다. 같은 `RestClient.Builder`가 authorization code 교환과 refresh Client에 사용되도록 `NotionOAuthConfiguration`에서 조립한다.

```java
HttpClient httpClient = HttpClient.newBuilder()
        .connectTimeout(properties.connectTimeout())
        .build();
JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
requestFactory.setReadTimeout(properties.readTimeout());
return RestClient.builder().requestFactory(requestFactory);
```

- [ ] **Step 5: 정상·nullable·오류·민감정보 테스트 통과 확인**

Run: `.\gradlew.bat test --tests '*NotionHttpClientPropertiesTest' --tests '*RestClientNotionTokenRefreshClientTest' --tests '*RestClientNotionTokenClientTest' --tests '*NotionOAuthConfigurationTest' --console=plain`

Expected: 신규/기존 Client 및 Bean 조립 테스트 PASS.

- [ ] **Step 6: Task 2 커밋**

```powershell
git add -- backend/src/main/java/com/sixmen/backend/integration/notion/config backend/src/main/java/com/sixmen/backend/integration/notion/client backend/src/main/resources/application.yml backend/src/test
git commit -m "feat: [S15P11A502-64] Notion refresh token Client 구현"
```

---

### Task 3: 연결 상태 전환과 비관적 잠금 Repository

**Files:**

- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/domain/NotionConnectionStatus.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/domain/NotionConnection.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/repository/NotionConnectionRepository.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/domain/NotionConnectionTest.java`
- Create: `backend/src/test/java/com/sixmen/backend/integration/notion/repository/NotionConnectionRepositoryTest.java`

**Interfaces:**

- Produces: `NotionConnectionStatus.REAUTH_REQUIRED`
- Produces: `connection.requiresReauthentication()`, `connection.markReauthenticationRequired(Instant)`, `connection.applyRefreshedTokens(String tokenType, String accessCiphertext, String refreshCiphertext, Instant updatedAt)`
- Produces: `Optional<NotionConnection> findByServiceUserIdForUpdate(Long serviceUserId)`

- [ ] **Step 1: 상태 전환 도메인 실패 테스트 작성**

```java
connection.markReauthenticationRequired(NOW);
assertThat(connection.requiresReauthentication()).isTrue();

connection.reconnect(
        "workspace-2", "새 워크스페이스", null, "bot-2", "owner-2", "bearer",
        "reconnected-access-cipher", "reconnected-refresh-cipher", null, LATER);
assertThat(connection.getStatus()).isEqualTo(NotionConnectionStatus.ACTIVE);
```

`applyRefreshedTokens`는 필수 bearer token type과 access 암호문을 교체하고, 전달된 refresh 암호문을 그대로 저장하며 상태를 `ACTIVE`로 유지해야 한다.

- [ ] **Step 2: 잠금 Repository 실패 테스트 작성**

Repository method의 `@Lock(PESSIMISTIC_WRITE)` 선언을 확인하고 H2 PostgreSQL mode에서 저장된 연결을 `serviceUserId`로 조회한다.

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select c from NotionConnection c where c.serviceUserId = :serviceUserId")
Optional<NotionConnection> findByServiceUserIdForUpdate(@Param("serviceUserId") Long serviceUserId);
```

Run: `.\gradlew.bat test --tests '*NotionConnectionTest' --tests '*NotionConnectionRepositoryTest' --console=plain`

Expected: 새 enum/method 부재로 FAIL.

- [ ] **Step 3: 최소 Entity와 Repository 구현**

`markReauthenticationRequired`는 token 암호문을 삭제하지 않는다. 일시적인 DB 장애 후 진단과 사용자가 재연결할 때 기존 연결 행 갱신이 가능해야 하기 때문이다. 단, `REAUTH_REQUIRED` 상태에서는 9단계 Client가 token을 사용하지 않도록 한다.

- [ ] **Step 4: 도메인·Repository 테스트 통과 확인**

Run: `.\gradlew.bat test --tests '*NotionConnectionTest' --tests '*NotionConnectionRepositoryTest' --console=plain`

Expected: 상태 전환과 잠금 조회 테스트 PASS.

- [ ] **Step 5: Task 3 커밋**

```powershell
git add -- backend/src/main/java/com/sixmen/backend/integration/notion/domain backend/src/main/java/com/sixmen/backend/integration/notion/repository backend/src/test/java/com/sixmen/backend/integration/notion/domain backend/src/test/java/com/sixmen/backend/integration/notion/repository
git commit -m "feat: [S15P11A502-64] Notion 연결 갱신 상태와 잠금 추가"
```

---

### Task 4: Transactional Refresh Service

**Files:**

- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionTokenRefreshOutcome.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionTokenRefreshService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthCallbackConfiguration.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionTokenRefreshServiceTest.java`

**Interfaces:**

- Consumes: Task 1 Client/result/failure, Task 3 locked repository/entity methods, `NotionTokenCipher`
- Produces: `NotionTokenRefreshOutcome refresh(Long serviceUserId)` with values `REFRESHED`, `REAUTH_REQUIRED`

- [ ] **Step 1: 정상 갱신과 rotation 실패 테스트 작성**

```java
when(repository.findByServiceUserIdForUpdate(7L)).thenReturn(Optional.of(connection));
when(cipher.decrypt("old-refresh-cipher", REFRESH_TOKEN)).thenReturn("old-refresh");
when(client.refresh("old-refresh"))
        .thenReturn(new NotionTokenRefreshResult("new-access", "bearer", "new-refresh"));
when(cipher.encrypt("new-access", ACCESS_TOKEN)).thenReturn("new-access-cipher");
when(cipher.encrypt("new-refresh", REFRESH_TOKEN)).thenReturn("new-refresh-cipher");

assertThat(service.refresh(7L)).isEqualTo(REFRESHED);
assertThat(connection.getAccessTokenCiphertext()).isEqualTo("new-access-cipher");
assertThat(connection.getRefreshTokenCiphertext()).isEqualTo("new-refresh-cipher");
```

- [ ] **Step 2: 재인증·일시 실패 분기 테스트 작성**

- 연결 없음, 이미 `REAUTH_REQUIRED`, refresh 암호문 없음은 Client를 호출하지 않는다.
- 복호화 실패와 Client의 `REAUTHENTICATION_REQUIRED`는 상태를 `REAUTH_REQUIRED`로 바꾼다.
- `RATE_LIMITED`, `PROVIDER_UNAVAILABLE`, `NETWORK_ERROR`, `INVALID_RESPONSE`는 예외를 그대로 안전한 분류로 전달하고 Entity를 `ACTIVE`로 유지한다.
- 새 refresh token이 null이면 기존 refresh 암호문을 유지한다.
- 양수가 아닌 userId는 Repository와 Client를 호출하지 않는다.

Run: `.\gradlew.bat test --tests '*NotionTokenRefreshServiceTest' --console=plain`

Expected: Service 부재로 FAIL.

- [ ] **Step 3: 최소 트랜잭션 Service 구현**

```java
@Transactional
public NotionTokenRefreshOutcome refresh(Long serviceUserId) {
    requirePositive(serviceUserId);
    Optional<NotionConnection> found = repository.findByServiceUserIdForUpdate(serviceUserId);
    if (found.isEmpty() || found.get().requiresReauthentication()) return REAUTH_REQUIRED;
    NotionConnection connection = found.get();
    if (connection.getRefreshTokenCiphertext() == null) {
        connection.markReauthenticationRequired(clock.instant());
        return REAUTH_REQUIRED;
    }
    String refreshToken = cipher.decrypt(connection.getRefreshTokenCiphertext(), REFRESH_TOKEN);
    NotionTokenRefreshResult refreshed = client.refresh(refreshToken);
    String accessCiphertext = cipher.encrypt(refreshed.accessToken(), ACCESS_TOKEN);
    String refreshCiphertext = refreshed.hasRotatedRefreshToken()
            ? cipher.encrypt(refreshed.refreshToken(), REFRESH_TOKEN)
            : connection.getRefreshTokenCiphertext();
    connection.applyRefreshedTokens(
            refreshed.tokenType(), accessCiphertext, refreshCiphertext, clock.instant());
    return REFRESHED;
}
```

복구 불가능한 실패만 상태 전환하고, 일시 실패는 트랜잭션을 실패시켜 기존 상태와 암호문을 유지한다. 새 refresh token이 null이면 `connection.getRefreshTokenCiphertext()`를 `applyRefreshedTokens`에 전달한다.

- [ ] **Step 4: Bean 조립과 Service 테스트 통과 확인**

`NotionOAuthCallbackConfiguration`에 `NotionTokenRefreshService` Bean을 추가한다.

Run: `.\gradlew.bat test --tests '*NotionTokenRefreshServiceTest' --tests '*NotionOAuthControllerTest' --console=plain`

Expected: Service 분기 테스트와 기존 callback 통합 테스트 PASS.

- [ ] **Step 5: Task 4 커밋**

```powershell
git add -- backend/src/main/java/com/sixmen/backend/integration/notion/service backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthCallbackConfiguration.java backend/src/test/java/com/sixmen/backend/integration/notion/service
git commit -m "feat: [S15P11A502-64] Notion token 갱신 Service 구현"
```

---

### Task 5: 동시성 검증, 스키마 동기화와 전체 회귀 테스트

**Files:**

- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/repository/NotionConnectionRepositoryTest.java`
- Modify: `backend/src/main/resources/schema.sql`
- Modify: `backend/docs/ERD.md`
- Modify: `backend/src/test/resources/application-test.yml`

**Interfaces:**

- Verifies: 동일 `serviceUserId`의 `findByServiceUserIdForUpdate`가 첫 트랜잭션 종료 전 두 번째 트랜잭션을 통과시키지 않는다.
- Verifies: 서로 다른 `serviceUserId`의 잠금 대상 행이 분리된다.

- [ ] **Step 1: 두 트랜잭션 잠금 통합 테스트 작성**

`TransactionTemplate`, `ExecutorService`, `CountDownLatch`를 사용한다. 첫 작업이 잠금 조회 후 latch를 열고 트랜잭션을 유지하는 동안 두 번째 작업이 완료되지 않음을 제한 시간 안에 확인한 뒤 첫 작업을 해제한다. 테스트 종료 시 executor를 반드시 종료한다.

```java
assertThat(secondFinished.await(200, TimeUnit.MILLISECONDS)).isFalse();
releaseFirst.countDown();
assertThat(secondFinished.await(3, TimeUnit.SECONDS)).isTrue();
```

다른 사용자 행 조회는 첫 사용자 잠금 중에도 완료되는 별도 테스트로 잠금 범위를 확인한다.

- [ ] **Step 2: Entity와 DDL 상태 값 동기화**

`schema.sql`의 `status` 컬럼은 기존 `VARCHAR(255) NOT NULL`을 유지하므로 컬럼 추가는 없다. `ERD.md`에 `ACTIVE`, `REAUTH_REQUIRED` 의미와 재연결 시 `ACTIVE` 복귀 규칙을 추가한다. 운영 PostgreSQL에 별도 enum/check constraint가 없다면 DDL 변경이 없음을 명시한다.

- [ ] **Step 3: Task 5 대상 테스트 실행**

Run: `.\gradlew.bat test --tests '*NotionConnectionRepositoryTest' --tests '*NotionTokenRefresh*Test' --console=plain --rerun-tasks`

Expected: 잠금·갱신 관련 테스트 PASS, timeout으로 멈추는 테스트 없음.

- [ ] **Step 4: 전체 테스트와 build 실행**

```powershell
cd backend
.\gradlew.bat test --console=plain --rerun-tasks
.\gradlew.bat build --console=plain
```

Expected: 전체 테스트와 build 모두 `BUILD SUCCESSFUL`.

- [ ] **Step 5: Task 5 문서 커밋**

```powershell
git add -- backend/src/main/resources/schema.sql backend/docs/ERD.md backend/src/test/java/com/sixmen/backend/integration/notion/repository/NotionConnectionRepositoryTest.java backend/src/test/resources/application-test.yml
git commit -m "test: [S15P11A502-64] Notion token 갱신 동시성 검증"
```

- [ ] **Step 6: 최종 보안·범위 검토**

- `git diff 22b505d..HEAD --check`
- 새 코드의 로그·예외·`toString()`에서 token, Basic header, Client Secret, 암호문 원문이 없는지 검색한다.
- 실제 Notion 일반 API 호출, 401 원본 요청 재시도, 스케줄러, Redis 잠금이 포함되지 않았는지 확인한다.
- 실제 Notion refresh 통신은 별도 sandbox smoke test 전까지 미검증으로 보고한다.
