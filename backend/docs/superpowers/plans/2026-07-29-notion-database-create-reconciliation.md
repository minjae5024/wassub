# Notion Database 생성 결과 조정 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Notion Database 생성 결과가 불확실하거나 프로세스가 중단돼도 자동 POST를 반복하지 않고, 안전한 항목은 계속 생성·조회하도록 복구 경계를 보강한다.

**Architecture:** 누락 매핑은 `PENDING`으로 준비하고 각 목적을 외부 호출 직전에 `CREATING`으로 선점한다. 10분이 지난 `CREATING`은 `databaseId` 보유 여부로 조회 재개 또는 `RECONCILIATION_REQUIRED`로 분기하며, 생성 호출의 불확실한 실패도 자동 재시도 금지 상태로 저장한다. Bootstrap orchestration은 신규 POST 여부를 별도로 기억해 `CREATED`와 `EXISTING`을 정확히 집계한다.

**Tech Stack:** Java 21, Spring Boot, Spring Data JPA, JUnit 5, Mockito, AssertJ

## Global Constraints

- 서비스 API 경로에 버전을 추가하지 않는다.
- 외부 Notion 호출은 장기 DB 트랜잭션 밖에서 수행한다.
- 생성 결과를 확정할 수 없는 경우 안전성 우선으로 자동 POST를 금지한다.
- `CREATING` lease는 `updatedAt` 기준 정확히 10분이다.
- `RECONCILIATION_REQUIRED` 항목 때문에 다른 목적 처리를 중단하지 않는다.
- provider token, 응답 본문, 예외 메시지를 로그나 API 응답에 노출하지 않는다.
- 기존 상세 Javadoc 및 `ponytail:` 주석 형식을 유지한다.
- `.idea`와 기존 untracked 문서는 수정하거나 stage하지 않는다.
- 핵심 상태 전이와 orchestration 테스트만 실행한다.

---

### Task 1: 안전한 생성 선점·복구 상태와 Bootstrap 분기

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabaseMappingStatus.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabaseFailureCode.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabaseMapping.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseMappingStateService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseBootstrapService.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseMappingStateServiceTest.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseBootstrapServiceTest.java`
- Modify: `backend/docs/ERD.md`
- Modify: `backend/docs/flows/notion-integration.md`
- Modify: `backend/docs/adr/0007-notion-default-database-bootstrap.md`

**Interfaces:**
- Consumes: `NotionDatabaseMappingRepository.findByIdForUpdate(Long)`, `NotionApiService.createDatabase(...)`, `NotionApiService.retrieveDatabase(...)`
- Produces: `NotionDatabaseMappingStateService.claim(Long): NotionDatabaseWorkItem`
- Produces: `NotionDatabaseMappingStateService.requireReconciliation(Long): void`
- Preserves: `POST /api/notion/teams/{notionTeamId}/databases` request/response shape

- [ ] **Step 1: 상태 모델 RED 테스트 작성**

`NotionDatabaseMappingStateServiceTest`에 다음을 추가하거나 기존 기대값을 변경한다.

```java
@Test
void prepare_createsMissingMappingsAsPending() {
    // 누락 네 목적은 PENDING으로만 저장하고 외부 호출 전에 선점하지 않는다.
}

@Test
void claim_movesPendingAndFailedToCreatingWhileKeepingDatabaseId() {
    // PENDING/FAILED만 CREATING으로 전환하고 FAILED의 databaseId는 보존한다.
}

@Test
void prepare_rejectsCreatingWithinTenMinuteLease() {
    // updatedAt 이후 10분 미만인 CREATING은 409다.
}

@Test
void prepare_marksExpiredCreatingWithoutDatabaseIdForReconciliation() {
    // 10분이 지난 CREATING + databaseId 없음은 RECONCILIATION_REQUIRED다.
}

@Test
void prepare_releasesExpiredCreatingWithDatabaseIdForRetrieveRetry() {
    // 10분이 지난 CREATING + databaseId 있음은 ID를 유지하고 조회 재개 가능한 상태가 된다.
}
```

테스트용 stale 상태는 별도 setter나 reflection 없이, 과거 `Clock`으로 엔티티를 생성·선점하고 현재 `Clock`을 주입한 service로 `prepare`하여 만든다.

- [ ] **Step 2: 상태 모델 RED 확인**

Run from `backend`:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.11.10-hotspot'
.\gradlew.bat test --tests '*NotionDatabaseMappingStateServiceTest' --console=plain
```

Expected: `PENDING`, `RECONCILIATION_REQUIRED`, `claim` 또는 새 domain 전이 부재로 compile/test FAIL.

- [ ] **Step 3: 매핑 상태와 전이 구현**

상태와 실패 코드를 정확히 추가한다.

```java
public enum NotionDatabaseMappingStatus {
    PENDING,
    CREATING,
    ACTIVE,
    FAILED,
    RECONCILIATION_REQUIRED
}
```

```java
public enum NotionDatabaseFailureCode {
    FORBIDDEN,
    NOT_FOUND,
    CONFLICT,
    RATE_LIMITED,
    PROVIDER_UNAVAILABLE,
    NETWORK_ERROR,
    INVALID_RESPONSE,
    CONNECTION_UNAVAILABLE,
    UNKNOWN_PROVIDER_ERROR,
    CREATE_OUTCOME_UNKNOWN
}
```

`NotionDatabaseMapping`은 신규 생성 시 `PENDING`으로 시작하고 아래 domain method를 제공한다.

```java
public void claim(Clock clock);                  // PENDING 또는 FAILED -> CREATING
public void expireForRetrieveRetry(Clock clock); // CREATING + databaseId 있음 -> FAILED
public void requireReconciliation(Clock clock);  // CREATING -> RECONCILIATION_REQUIRED / CREATE_OUTCOME_UNKNOWN
public boolean isCreatingLeaseActive(Clock clock, Duration lease);
```

`claim`은 기존 `databaseId`를 지우지 않는다. `expireForRetrieveRetry`도 ID를 유지하며 실패 코드는 `UNKNOWN_PROVIDER_ERROR`로 기록한다. `requireReconciliation`은 ID·Data Source·URL을 변경하지 않는다.

`NotionDatabaseMappingStateService`에 다음을 구현한다.

```java
private static final Duration CREATING_LEASE = Duration.ofMinutes(10);

@Transactional
public List<NotionDatabaseWorkItem> prepare(Long notionTeamId, String parentPageId);

@Transactional
public NotionDatabaseWorkItem claim(Long mappingId);

@Transactional
public void requireReconciliation(Long mappingId);
```

`prepare` 순서는 팀 row lock → parent 충돌 검사 → 기존 `CREATING` lease 판정 → 누락 목적 `PENDING` 생성 → flush → enum 순서 반환이다.

- 유효한 `CREATING`: 아무 상태도 바꾸지 않고 409.
- 만료 + `databaseId == null`: `RECONCILIATION_REQUIRED`.
- 만료 + `databaseId != null`: 조회 재개용 `FAILED`, ID 보존.
- `FAILED`, `PENDING`, `RECONCILIATION_REQUIRED`는 `prepare`에서 자동 선점하지 않는다.
- `claim`은 row lock 뒤 `PENDING`/`FAILED`만 `CREATING`으로 바꾸고 최신 work item을 반환한다.

- [ ] **Step 4: 상태 모델 GREEN 확인**

Run the Step 2 command. Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: 상태 모델 중간 커밋**

```powershell
git add -- backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabaseMappingStatus.java backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabaseFailureCode.java backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabaseMapping.java backend/src/main/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseMappingStateService.java backend/src/test/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseMappingStateServiceTest.java
git commit -m "fix: [S15P11A502-146] Notion Database 생성 선점 복구"
```

- [ ] **Step 6: Bootstrap 불확실 결과 RED 테스트 작성**

`NotionDatabaseBootstrapServiceTest`에서 다음 계약을 검증한다.

```java
@ParameterizedTest
@EnumSource(value = NotionApiFailure.class, names = {
        "NETWORK_ERROR", "PROVIDER_UNAVAILABLE", "INVALID_RESPONSE", "UNKNOWN_PROVIDER_ERROR"
})
void uncertainCreateFailureRequiresReconciliationAndDoesNotRetryPost(NotionApiFailure failure) {
    // create가 불확실하게 실패하면 requireReconciliation을 호출하고 fail은 호출하지 않는다.
    // 다음 prepare가 RECONCILIATION_REQUIRED를 반환하면 createDatabase를 다시 호출하지 않는다.
}

@Test
void reconciliationRequiredItemFailsButNextPendingItemContinues() {
    // 첫 항목은 FAILED/CREATE_OUTCOME_UNKNOWN, 다음 항목은 claim 후 정상 생성한다.
}

@Test
void deterministicCreateFailureRemainsRetryableFailed() {
    // FORBIDDEN 등 확정 실패는 기존 fail 경로를 사용한다.
}

@Test
void resumedDatabaseIdIsCountedAsExisting() {
    // databaseId가 이미 있는 항목은 조회·활성화 후 EXISTING이며 createdCount는 증가하지 않는다.
}
```

기존 신규 생성 성공 테스트는 각 `PENDING` work item마다 `stateService.claim(mappingId)`이 먼저 호출되고 결과가 `CREATING`인 것을 반영한다.

- [ ] **Step 7: Bootstrap RED 확인**

Run from `backend`:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.11.10-hotspot'
.\gradlew.bat test --tests '*NotionDatabaseBootstrapServiceTest' --console=plain
```

Expected: `claim`, `requireReconciliation`, 불확실 결과 분기 또는 `EXISTING` 집계 부재로 compile/test FAIL.

- [ ] **Step 8: Bootstrap 최소 구현**

처리 시작 시 work item을 다음처럼 분기한다.

```java
if (workItem.status() == ACTIVE) {
    return existingItem(workItem);
}
if (workItem.status() == RECONCILIATION_REQUIRED) {
    return failedItem(workItem, CREATE_OUTCOME_UNKNOWN);
}
NotionDatabaseWorkItem claimed = stateService.claim(workItem.mappingId());
```

`claimed.databaseId() == null`일 때만 POST를 호출한다. POST 호출만 별도 `try/catch`로 감싸 다음 실패를 `stateService.requireReconciliation(mappingId)`로 보낸다.

```java
private static boolean isCreateOutcomeUnknown(NotionApiFailure failure) {
    return switch (failure) {
        case NETWORK_ERROR, PROVIDER_UNAVAILABLE, INVALID_RESPONSE, UNKNOWN_PROVIDER_ERROR -> true;
        default -> false;
    };
}
```

`NotionConnectionUnavailableException`과 나머지 provider 실패는 원격 생성이 수행되지 않은 확정 실패로 `stateService.fail`을 호출한다. 생성 성공 후에는 기존처럼 `databaseId`를 즉시 저장한다. 이후 retrieve 실패는 `databaseId`가 있으므로 모두 `FAILED`로 기록하고 다음 요청에서 조회부터 재개한다.

처리 전에 아래 값을 고정한다.

```java
boolean createdThisRequest = claimed.databaseId() == null;
```

활성화 성공 응답은 `createdThisRequest ? CREATED : EXISTING`으로 결정한다.

- [ ] **Step 9: 문서와 focused GREEN 갱신**

`ERD.md`, `flows/notion-integration.md`, ADR-0007의 기존 `CREATING/FAILED` 설명을 ADR-0008 상태와 10분 lease 흐름에 맞춘다. ADR-0008의 결정은 변경하지 않는다.

Run from `backend`:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.11.10-hotspot'
.\gradlew.bat test --tests '*NotionDatabaseMappingStateServiceTest' --tests '*NotionDatabaseBootstrapServiceTest' --console=plain
```

Expected: `BUILD SUCCESSFUL` with no failing tests.

- [ ] **Step 10: Bootstrap 중간 커밋**

```powershell
git add -- backend/src/main/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseBootstrapService.java backend/src/test/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseBootstrapServiceTest.java backend/docs/ERD.md backend/docs/flows/notion-integration.md backend/docs/adr/0007-notion-default-database-bootstrap.md
git commit -m "fix: [S15P11A502-146] Notion Database 중복 생성 차단"
```

- [ ] **Step 11: Notion 패키지 최종 검증**

Run from `backend`:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.11.10-hotspot'
.\gradlew.bat test --tests 'com.sixmen.backend.integration.notion.*' --console=plain --rerun-tasks
```

Expected: `BUILD SUCCESSFUL`.

Run from repository root:

```powershell
git diff --check
git status --short
git log --oneline -10
```

Expected: Story 146 복구 커밋 두 개가 보이고, `.idea`와 기존 untracked docs 외에 미커밋 task 파일이 없다.
