# Notion Default Database Bootstrap Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** OWNER가 선택한 기존 Notion 페이지 아래에 고정 Property를 가진 Database 네 개를 멱등하게 생성하고 Database ID와 최초 Data Source ID를 저장한다.

**Architecture:** 기존 페이지 검색·팀 OAuth·401 단일 갱신 경계를 재사용한다. Provider 호출은 DB 트랜잭션 밖에서 순차 실행하고, 별도 상태 Service가 짧은 트랜잭션으로 `CREATING → ACTIVE/FAILED` 전이를 저장해 부분 성공과 재시도를 보장한다. 생성 위치는 별도 루트 페이지로 관리하지 않고 각 매핑의 `parentPageId`로만 기록한다.

**Tech Stack:** Java 21, Spring Boot, Spring Data JPA, Spring RestClient, PostgreSQL/H2, JUnit 5, Mockito, MockRestServiceServer

## Global Constraints

- 브랜치: `feature/S15P11A502-146-notion-database-creation`
- 서비스 API 경로에는 `/v1` 같은 버전을 넣지 않는다.
- 기존 `GET /api/notion/teams/{notionTeamId}/pages`를 변경하지 않고 부모 페이지 선택에 재사용한다.
- Database 생성은 OWNER만 가능하다.
- 서비스가 루트 페이지를 생성하거나 별도 루트 페이지 Entity를 만들지 않는다.
- `MEETING`, `DAILY_SCRUM`, `DECISION`, `TROUBLESHOOTING` 네 종류를 고정 순서로 생성한다.
- 제목, 생성 종류, Property는 사용자 입력을 받지 않는다.
- `people` Property는 생성하되 초기값은 비워둔다.
- Provider 호출을 장기 DB 트랜잭션 안에서 실행하지 않는다.
- 기존 상세 Javadoc과 숨은 정책 경계의 `ponytail` 주석 형식을 유지한다.
- 핵심 실패 경로만 테스트하고 Task마다 별도 커밋한다.
- 한글 ADR과 `docs/ERD.md`, `docs/flows/notion-integration.md`를 실제 구현과 동기화한다.
- `.idea`와 기존 미추적 문서를 수정하거나 스테이징하지 않는다.

---

### Task 1: 고정 Database 스키마와 Notion Provider Client

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabasePropertyType.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabasePropertyDefinition.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabasePurpose.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionDatabaseResource.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionApiClient.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClient.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabasePurposeTest.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClientTest.java`

**Interfaces:**
- Consumes: 기존 `RestClientNotionApiClient.applyHeaders`, `failureFor`, `NotionApiProperties`, `NotionOAuthProperties`.
- Produces:

```java
public enum NotionDatabasePropertyType {
    TITLE, DATE, PEOPLE, SELECT, MULTI_SELECT, CHECKBOX, CREATED_TIME, LAST_EDITED_TIME
}

public record NotionDatabasePropertyDefinition(
        String name,
        NotionDatabasePropertyType type,
        List<String> options) {
    public static NotionDatabasePropertyDefinition of(String name, NotionDatabasePropertyType type);
    public static NotionDatabasePropertyDefinition select(String name, String... options);
}

public enum NotionDatabasePurpose {
    MEETING, DAILY_SCRUM, DECISION, TROUBLESHOOTING;
    public String databaseTitle();
    public List<NotionDatabasePropertyDefinition> properties();
}

public record NotionDatabaseResource(
        String id,
        String url,
        List<String> dataSourceIds) {}

NotionDatabaseResource createDatabase(
        String accessToken,
        String parentPageId,
        NotionDatabasePurpose purpose);

NotionDatabaseResource retrieveDatabase(String accessToken, String databaseId);
```

고정 schema는 다음 순서와 값을 정확히 사용한다.

```text
MEETING(회의록):
  회의명 TITLE, 회의 일시 DATE, 참석자 PEOPLE,
  회의 유형 SELECT[정기 회의, 기획, 기술, 회고, 기타],
  상태 SELECT[예정, 진행 중, 완료], 태그 MULTI_SELECT,
  생성 일시 CREATED_TIME, 수정 일시 LAST_EDITED_TIME

DAILY_SCRUM(데일리 스크럼):
  스크럼 제목 TITLE, 기준일 DATE, 작성자 PEOPLE,
  상태 SELECT[작성 중, 공유 완료], 블로커 있음 CHECKBOX, 태그 MULTI_SELECT,
  생성 일시 CREATED_TIME, 수정 일시 LAST_EDITED_TIME

DECISION(의사결정):
  결정 사항 TITLE, 결정일 DATE, 결정자 PEOPLE,
  상태 SELECT[제안, 검토 중, 확정, 폐기], 영향도 SELECT[낮음, 보통, 높음],
  태그 MULTI_SELECT, 생성 일시 CREATED_TIME, 수정 일시 LAST_EDITED_TIME

TROUBLESHOOTING(트러블슈팅):
  이슈명 TITLE, 발생 일시 DATE, 해결 일시 DATE, 담당자 PEOPLE,
  상태 SELECT[접수, 분석 중, 해결, 보류], 심각도 SELECT[낮음, 보통, 높음, 긴급],
  재발 방지 완료 CHECKBOX, 태그 MULTI_SELECT,
  생성 일시 CREATED_TIME, 수정 일시 LAST_EDITED_TIME
```

- [ ] **Step 1: 고정 스키마 실패 테스트 작성**

`NotionDatabasePurposeTest`에서 네 enum의 제목과 Property 이름·타입·select option을 전부 고정한다. 최소 assertion은 다음 계약을 포함한다.

```java
@Test
void meetingDefinesFixedKoreanSchema() {
    assertThat(NotionDatabasePurpose.MEETING.databaseTitle()).isEqualTo("회의록");
    assertThat(NotionDatabasePurpose.MEETING.properties())
            .extracting(NotionDatabasePropertyDefinition::name)
            .containsExactly("회의명", "회의 일시", "참석자", "회의 유형", "상태", "태그", "생성 일시", "수정 일시");
}

@Test
void everyPurposeHasExactlyOneTitleProperty() {
    assertThat(Arrays.stream(NotionDatabasePurpose.values()))
            .allSatisfy(purpose -> assertThat(purpose.properties())
                    .filteredOn(property -> property.type() == NotionDatabasePropertyType.TITLE)
                    .hasSize(1));
}
```

- [ ] **Step 2: 스키마 테스트 RED 확인**

Run:

```powershell
.\gradlew.bat test --tests '*NotionDatabasePurposeTest' --console=plain
```

Expected: 신규 enum과 record가 없어 컴파일 실패.

- [ ] **Step 3: 고정 스키마 최소 구현**

ADR-0007의 이름과 option 순서를 그대로 구현한다. `options`는 방어적 복사하고, `SELECT` 이외 타입은 빈 목록만 허용한다. `people`, `created_time`, `last_edited_time`에는 초기값을 만들지 않는다.

- [ ] **Step 4: Provider 생성·조회 계약 실패 테스트 작성**

`RestClientNotionApiClientTest`에 다음 두 테스트를 추가한다.

```java
@Test
void createDatabase_sendsParentTitleAndInitialDataSourceProperties() {
    server.expect(requestTo(URI.create("https://api.notion.com/v1/databases")))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + ACCESS_TOKEN))
            .andExpect(header("Notion-Version", "2026-03-11"))
            .andExpect(content().json("""
                {
                  "parent":{"type":"page_id","page_id":"parent-page-id"},
                  "title":[{"type":"text","text":{"content":"회의록"}}],
                  "initial_data_source":{"properties":{
                    "회의명":{"title":{}},
                    "회의 일시":{"date":{}},
                    "참석자":{"people":{}},
                    "회의 유형":{"select":{"options":[
                      {"name":"정기 회의"},{"name":"기획"},{"name":"기술"},{"name":"회고"},{"name":"기타"}
                    ]}},
                    "상태":{"select":{"options":[
                      {"name":"예정"},{"name":"진행 중"},{"name":"완료"}
                    ]}},
                    "태그":{"multi_select":{"options":[]}},
                    "생성 일시":{"created_time":{}},
                    "수정 일시":{"last_edited_time":{}}
                  }}
                }
                """))
            .andRespond(withSuccess("""
                {"object":"database","id":"database-id"}
                """, MediaType.APPLICATION_JSON));

    assertThat(client.createDatabase(
            ACCESS_TOKEN, "parent-page-id", NotionDatabasePurpose.MEETING).id())
            .isEqualTo("database-id");
}

@Test
void retrieveDatabase_mapsUrlAndInitialDataSourceIds() {
    server.expect(requestTo(URI.create("https://api.notion.com/v1/databases/database-id")))
            .andExpect(method(HttpMethod.GET))
            .andRespond(withSuccess("""
                {"object":"database","id":"database-id","url":"https://www.notion.so/database-id",
                 "data_sources":[{"id":"data-source-id","name":"회의록"}]}
                """, MediaType.APPLICATION_JSON));

    assertThat(client.retrieveDatabase(ACCESS_TOKEN, "database-id"))
            .isEqualTo(new NotionDatabaseResource(
                    "database-id", "https://www.notion.so/database-id", List.of("data-source-id")));
}
```

- [ ] **Step 5: Provider Client 최소 구현**

`POST /v1/databases`와 `GET /v1/databases/{databaseId}`를 추가한다. Property DTO는 `RestClientNotionApiClient`의 private record와 `LinkedHashMap`으로 변환해 enum의 순서를 보존한다. 생성 응답은 `id`를 필수로 검증하고, 조회 응답은 `id`, `url`, 비어 있지 않은 `data_sources`를 검증한다. Token과 Provider body는 예외 메시지에 포함하지 않는다.

- [ ] **Step 6: Task 1 테스트 실행**

Run:

```powershell
.\gradlew.bat test --tests '*NotionDatabasePurposeTest' --tests '*RestClientNotionApiClientTest' --console=plain
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 7: Task 1 커밋**

```powershell
git add backend/src/main/java/com/sixmen/backend/integration/notion/database/domain backend/src/main/java/com/sixmen/backend/integration/notion/client backend/src/test/java/com/sixmen/backend/integration/notion/database/domain backend/src/test/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClientTest.java
git commit -m "feat: [S15P11A502-146] Notion Database 생성 클라이언트 추가"
```

---

### Task 2: 401 단일 갱신과 429 한 번 재시도 연결

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionRetrySleeper.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionApiException.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClient.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionApiService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthCallbackConfiguration.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClientTest.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionApiServiceTest.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/config/NotionOAuthCallbackConfigurationTest.java`

**Interfaces:**
- Consumes: Task 1의 `NotionApiClient.createDatabase`, `retrieveDatabase`.
- Produces:

```java
@FunctionalInterface
public interface NotionRetrySleeper {
    void sleep(Duration duration);
}

public Optional<Duration> retryAfter();

public NotionDatabaseResource createDatabase(
        Long notionTeamId,
        String parentPageId,
        NotionDatabasePurpose purpose);

public NotionDatabaseResource retrieveDatabase(Long notionTeamId, String databaseId);
```

- [ ] **Step 1: Retry-After 파싱 실패 테스트 작성**

`RestClientNotionApiClientTest`에서 `429` 응답의 `Retry-After: 2`가 `NotionApiException.retryAfter()`의 `Duration.ofSeconds(2)`로 변환되는지 검증한다. 숫자가 없거나 잘못된 값이면 `Optional.empty()`를 사용하고 Provider body는 보존하지 않는다.

- [ ] **Step 2: Service 복구 경계 실패 테스트 작성**

`NotionApiServiceTest`에 다음 핵심 세 경우만 추가한다.

```java
@Test void createDatabase_retriesOnceWithLatestTokenAfter401();
@Test void createDatabase_waitsRetryAfterAndRetriesRateLimitOnce();
@Test void createDatabase_propagatesSecondRateLimitWithoutThirdCall();
```

두 번째 테스트는 `NotionRetrySleeper.sleep(Duration.ofSeconds(2))` 호출과 Client 두 번 호출을 검증한다. 401과 429 횟수는 각각 최대 한 번이며 어느 순서로 발생해도 추가 횟수를 허용하지 않는다.

- [ ] **Step 3: 테스트 RED 확인**

Run:

```powershell
.\gradlew.bat test --tests '*RestClientNotionApiClientTest' --tests '*NotionApiServiceTest' --console=plain
```

Expected: retry metadata와 신규 Service method가 없어 실패.

- [ ] **Step 4: Retry-After와 복구 상태기계 구현**

`RestClientNotionApiClient.failureFor`가 상태 코드와 `Retry-After` header만 읽도록 변경한다. `NotionApiService`의 공통 실행 경계는 다음 불변식을 지킨다.

```java
boolean tokenRefreshed = false;
boolean rateLimitRetried = false;

// 401: tokenRefreshed가 false일 때만 refreshIfUnchanged 후 최신 snapshot으로 재시도
// 429: rateLimitRetried가 false일 때만 retryAfter.orElse(Duration.ofSeconds(1))만큼 대기 후 재시도
// 두 플래그가 이미 true인 동일 실패는 그대로 전파
```

기본 `NotionRetrySleeper` Bean은 `Thread.sleep(duration.toMillis())`를 사용한다. `InterruptedException`이면 interrupt flag를 복구하고 `NotionApiException(NETWORK_ERROR)`로 변환한다. 테스트는 mock sleeper를 주입해 실제 대기하지 않는다.

- [ ] **Step 5: Configuration 조립 테스트 갱신**

`NotionOAuthCallbackConfigurationTest`가 `NotionRetrySleeper`와 새 생성자의 `NotionApiService` Bean을 하나씩 조립하는지 확인한다.

- [ ] **Step 6: Task 2 테스트 실행**

Run:

```powershell
.\gradlew.bat test --tests '*RestClientNotionApiClientTest' --tests '*NotionApiServiceTest' --tests '*NotionOAuthCallbackConfigurationTest' --console=plain
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 7: Task 2 커밋**

```powershell
git add backend/src/main/java/com/sixmen/backend/integration/notion/client backend/src/main/java/com/sixmen/backend/integration/notion/service backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthCallbackConfiguration.java backend/src/test/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClientTest.java backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionApiServiceTest.java backend/src/test/java/com/sixmen/backend/integration/notion/config/NotionOAuthCallbackConfigurationTest.java
git commit -m "feat: [S15P11A502-146] Notion API 제한 재시도 추가"
```

---

### Task 3: Database 매핑 상태와 짧은 트랜잭션 멱등 처리

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabaseMapping.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabaseMappingStatus.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabaseFailureCode.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/repository/NotionDatabaseMappingRepository.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseWorkItem.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseMappingStateService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/team/repository/NotionTeamRepository.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseMappingStateServiceTest.java`

**Interfaces:**
- Consumes: Task 1의 `NotionDatabasePurpose`, 기존 `NotionTeamRepository`.
- Produces:

```java
public record NotionDatabaseWorkItem(
        Long mappingId,
        NotionDatabasePurpose purpose,
        NotionDatabaseMappingStatus status,
        String parentPageId,
        String databaseId,
        String dataSourceId,
        String url) {}

public enum NotionDatabaseMappingStatus {
    CREATING, ACTIVE, FAILED
}

public enum NotionDatabaseFailureCode {
    FORBIDDEN,
    NOT_FOUND,
    CONFLICT,
    RATE_LIMITED,
    PROVIDER_UNAVAILABLE,
    NETWORK_ERROR,
    INVALID_RESPONSE,
    CONNECTION_UNAVAILABLE,
    UNKNOWN_PROVIDER_ERROR
}

@Transactional
public List<NotionDatabaseWorkItem> prepare(Long notionTeamId, String parentPageId);

@Transactional
public void recordDatabaseId(Long mappingId, String databaseId);

@Transactional
public void activate(Long mappingId, String dataSourceId, String url);

@Transactional
public void fail(Long mappingId, NotionDatabaseFailureCode failureCode);
```

- [ ] **Step 1: 상태 Service 실패 테스트 작성**

`NotionDatabaseMappingStateServiceTest`에 아래 네 경우만 작성한다.

```java
@Test void prepare_claimsAllMissingPurposesInFixedOrder();
@Test void prepare_returnsActiveAndRetriesFailedMappings();
@Test void prepare_rejectsDifferentParentPage();
@Test void prepare_rejectsConcurrentCreatingMapping();
```

첫 테스트는 팀 row의 pessimistic lock, 네 `CREATING` 행, `(teamId, purpose)` 조합과 고정 순서를 검증한다. 두 번째 테스트는 `ACTIVE`는 유지하고 `FAILED`만 `CREATING`으로 전환하되 기존 `databaseId`를 보존하는지 확인한다.

- [ ] **Step 2: 상태 테스트 RED 확인**

Run:

```powershell
.\gradlew.bat test --tests '*NotionDatabaseMappingStateServiceTest' --console=plain
```

Expected: 신규 Entity와 Service가 없어 컴파일 실패.

- [ ] **Step 3: Entity와 Repository 최소 구현**

`notion_database_mappings`에 매핑하고 다음 제약을 둔다.

```java
@Table(
    name = "notion_database_mappings",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_notion_database_mapping_team_purpose",
        columnNames = {"notion_team_id", "purpose"}))
```

길이는 `parentPageId/databaseId/dataSourceId=255`, `title=2000`, `url=2048`, `failureCode=64`로 제한한다. `createdAt/updatedAt`은 주입된 `Clock`을 사용한다. 상태 전이는 Entity method `retry`, `recordDatabaseId`, `activate`, `fail`에서만 수행하고 빈 ID나 잘못된 상태 전이를 거부한다.

- [ ] **Step 4: 팀 row 잠금과 prepare 구현**

`NotionTeamRepository`에 다음 잠금 조회를 추가한다.

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select team from NotionTeam team where team.id = :id")
Optional<NotionTeam> findByIdForUpdate(@Param("id") Long id);
```

`prepare`는 `팀 row 잠금 → 전체 매핑 조회 → parent 충돌 확인 → CREATING 존재 확인 → ACTIVE 유지/FAILED retry/누락 생성 → saveAndFlush` 순서를 지킨다. 외부 API는 이 Service 안에서 호출하지 않는다.

- [ ] **Step 5: 상태 변경 method 구현과 테스트**

`recordDatabaseId`, `activate`, `fail`은 각각 독립 트랜잭션에서 `findById` 후 상태를 변경하고 `saveAndFlush`한다. `fail`은 기존 `databaseId`를 지우지 않아 조회 단계부터 재개할 수 있게 한다.

- [ ] **Step 6: Task 3 테스트 실행**

Run:

```powershell
.\gradlew.bat test --tests '*NotionDatabaseMappingStateServiceTest' --console=plain
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 7: Task 3 커밋**

```powershell
git add backend/src/main/java/com/sixmen/backend/integration/notion/database backend/src/main/java/com/sixmen/backend/integration/notion/team/repository/NotionTeamRepository.java backend/src/test/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseMappingStateServiceTest.java
git commit -m "feat: [S15P11A502-146] Notion Database 매핑 상태 추가"
```

---

### Task 4: 동기식 Bootstrap Service, 무버전 REST API, 문서 동기화

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/dto/NotionDatabaseBootstrapRequest.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/dto/NotionDatabaseBootstrapResponse.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/dto/NotionDatabaseParentPageResponse.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/dto/NotionDatabaseItemResponse.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/dto/NotionDatabaseOverallStatus.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/dto/NotionDatabaseItemStatus.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseBootstrapService.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/controller/NotionDatabaseController.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseBootstrapServiceTest.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/database/controller/NotionDatabaseControllerTest.java`
- Modify: `backend/docs/ERD.md`
- Modify: `backend/docs/flows/notion-integration.md`

**Interfaces:**
- Consumes: Task 2의 `NotionApiService`, Task 3의 `NotionDatabaseMappingStateService`, 기존 `NotionTeamContextService`.
- Produces:

```java
public record NotionDatabaseBootstrapRequest(@NotBlank String parentPageId) {}

public enum NotionDatabaseOverallStatus {
    COMPLETED, PARTIAL
}

public enum NotionDatabaseItemStatus {
    CREATED, EXISTING, FAILED
}

public record NotionDatabaseParentPageResponse(
        String notionPageId,
        String title,
        String notionUrl) {}

public record NotionDatabaseItemResponse(
        NotionDatabasePurpose purpose,
        Long databaseMappingId,
        String title,
        String notionDatabaseId,
        String notionDataSourceId,
        String notionUrl,
        NotionDatabaseItemStatus status,
        NotionDatabaseFailureCode failureCode) {}

public record NotionDatabaseBootstrapResponse(
        NotionDatabaseOverallStatus overallStatus,
        NotionDatabaseParentPageResponse parentPage,
        List<NotionDatabaseItemResponse> items,
        int createdCount,
        int existingCount,
        int failedCount) {}

public NotionDatabaseBootstrapResponse bootstrap(
        Long userId,
        Long notionTeamId,
        String parentPageId);
```

- [ ] **Step 1: Bootstrap Service 실패 테스트 작성**

`NotionDatabaseBootstrapServiceTest`에 다음 세 경우를 작성한다.

```java
@Test void bootstrap_ownerCreatesFourDatabasesAndStoresDataSources();
@Test void bootstrap_returnsExistingWithoutCreateAndResumesFailedDatabaseLookup();
@Test void bootstrap_continuesAfterOneProviderFailureAndReturnsPartial();
```

첫 테스트는 `requireOwner`, 부모 Page 재조회, 고정 순서의 네 create/retrieve 호출, 각 `recordDatabaseId/activate`, `COMPLETED`, count `4/0/0`을 검증한다. 두 번째 테스트는 `ACTIVE`에 외부 호출이 없고 `FAILED + databaseId`는 create 없이 retrieve부터 재개하는지 확인한다. 세 번째 테스트는 실패 mapping에 안전한 `failureCode`를 저장하고 다음 purpose를 계속 처리하며 `PARTIAL`을 반환하는지 확인한다.

- [ ] **Step 2: Bootstrap 테스트 RED 확인**

Run:

```powershell
.\gradlew.bat test --tests '*NotionDatabaseBootstrapServiceTest' --console=plain
```

Expected: 신규 Service와 DTO가 없어 컴파일 실패.

- [ ] **Step 3: 트랜잭션 없는 Orchestrator 구현**

`NotionDatabaseBootstrapService.bootstrap`에는 `@Transactional`을 붙이지 않는다. 순서는 다음으로 고정한다.

```java
contextService.requireOwner(userId, notionTeamId);
NotionPageSummary parent = notionApiService.retrievePage(notionTeamId, parentPageId);
List<NotionDatabaseWorkItem> workItems = stateService.prepare(notionTeamId, parent.id());

// ACTIVE -> EXISTING
// CREATING + databaseId == null -> createDatabase -> recordDatabaseId -> retrieveDatabase
// CREATING + databaseId != null -> retrieveDatabase
// dataSourceIds 첫 항목 확인 -> activate
// NotionApiException -> 안전한 failureCode로 fail 후 FAILED 응답, 다음 item 계속
// NotionConnectionUnavailableException -> CONNECTION_UNAVAILABLE로 fail 후 FAILED 응답
```

create 성공 후 `recordDatabaseId`가 실패하면 `notionTeamId`, `purpose`, `databaseId`만 error 로그에 남기고 예외를 다시 던진다. Token, Provider body, 예외 원문은 로그에 포함하지 않는다.

- [ ] **Step 4: 응답 집계 구현**

항목 중 `FAILED`가 하나라도 있으면 `PARTIAL`, 아니면 `COMPLETED`다. `createdCount`, `existingCount`, `failedCount`는 item status로 계산한다. 부모 응답은 서버가 다시 조회한 `pageId`, `title`, `url`만 사용한다.

- [ ] **Step 5: MVC 계약 실패 테스트 작성**

`NotionDatabaseControllerTest`에서 JWT principal, path variable, request body, 무버전 경로, 응답 집계를 검증한다.

```java
mockMvc.perform(post("/api/notion/teams/7/databases")
        .header(HttpHeaders.AUTHORIZATION, bearer())
        .contentType(MediaType.APPLICATION_JSON)
        .content("""{"parentPageId":"parent-page-id"}"""))
    .andExpect(status().isOk())
    .andExpect(jsonPath("$.data.overallStatus").value("COMPLETED"))
    .andExpect(jsonPath("$.data.items[0].purpose").value("MEETING"))
    .andExpect(jsonPath("$.data.items[0].notionDataSourceId").value("data-source-id"))
    .andExpect(jsonPath("$.data.createdCount").value(4));

verify(bootstrapService).bootstrap(userId, 7L, "parent-page-id");
```

- [ ] **Step 6: Controller와 Swagger 계약 구현**

`@RequestMapping("/api/notion/teams/{notionTeamId}/databases")`, `@PostMapping`, `@Operation`, `@Tag`를 기존 Notion controller 형식으로 추가한다. `@Valid` request body를 받고 `ApiResponse.success`로 감싼다. 권한 판정은 Controller가 아니라 Service에서 수행한다.

- [ ] **Step 7: ERD와 흐름 문서 동기화**

`docs/ERD.md` Mermaid에 `NOTION_DATABASE_MAPPINGS`와 `NOTION_TEAMS ||--o{ NOTION_DATABASE_MAPPINGS` 관계를 추가한다. 텍스트 스키마에도 unique `(notion_team_id, purpose)`, nullable Provider ID, status를 명시한다.

`docs/flows/notion-integration.md`에 `페이지 선택 → 부모 재조회 → 매핑 prepare → 누락 Database 생성 → databaseId 저장 → dataSourceId 조회 → ACTIVE/FAILED → COMPLETED/PARTIAL` 흐름과 OWNER 경계를 추가한다.

- [ ] **Step 8: Task 4 관련 테스트 실행**

Run:

```powershell
.\gradlew.bat test --tests '*NotionDatabaseBootstrapServiceTest' --tests '*NotionDatabaseControllerTest' --console=plain
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 9: Task 4 커밋**

```powershell
git add backend/src/main/java/com/sixmen/backend/integration/notion/database backend/src/test/java/com/sixmen/backend/integration/notion/database backend/docs/ERD.md backend/docs/flows/notion-integration.md
git commit -m "feat: [S15P11A502-146] Notion 기본 Database 생성 API 추가"
```

---

### Task 5: 최종 담당 범위 검증

**Files:**
- Verify only: `backend/src/main/java/com/sixmen/backend/integration/notion/**`
- Verify only: `backend/src/test/java/com/sixmen/backend/integration/notion/**`

**Interfaces:**
- Consumes: Tasks 1-4 전체 구현.
- Produces: Story 146 완료 검증 결과.

- [ ] **Step 1: 구현 계획 대비 계약 점검**

다음을 코드에서 직접 확인한다.

```text
무버전 POST API
OWNER 생성
기존 페이지 재조회
네 고정 스키마
people 초기값 미지정
unique(team, purpose)
다른 parent와 CREATING의 409
부분 성공 저장
databaseId 존재 시 retrieve부터 재개
401 1회 + 429 1회 제한
민감정보 미노출
```

- [ ] **Step 2: Notion 패키지 테스트 캐시 없이 실행**

Run:

```powershell
.\gradlew.bat test --tests 'com.sixmen.backend.integration.notion.*' --console=plain --rerun-tasks
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 3: 변경 무결성 확인**

Run:

```powershell
git diff --check
git status --short
git log --oneline --reverse a1472f7..HEAD
```

Expected: whitespace 오류 없음, `.idea`와 기존 미추적 문서는 커밋되지 않음, Tasks 1-4 커밋이 순서대로 존재함.
