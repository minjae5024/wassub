# Workspace 기반 Notion 문서 생성 구현 계획

> **Required sub-skill:** `superpowers:test-driven-development`로 각 기능을 RED-GREEN-REFACTOR 순서로 구현하고, 완료 전 `superpowers:verification-before-completion`으로 전체 검증한다.

**Goal:** Workspace의 OWNER와 MEMBER가 저장된 Markdown 템플릿을 선택해 연결된 Notion 데이터 소스에 `{템플릿 제목} - yyyy-MM-dd` 제목의 문서를 중복 없이 생성하게 한다.

**Architecture:** `feature/S15P11A502-132-notion-workspace-connection`의 Workspace/권한/연결 모델을 기준으로 삼고, 152 브랜치의 페이지·데이터베이스·템플릿 흐름을 모두 `workspaceId`에 귀속시킨다. 문서 생성은 서비스 DB에 멱등 상태를 먼저 기록한 뒤 Notion `POST /v1/pages`에 `markdown`을 직접 전달하며, 공급자 응답에 따라 COMPLETED/FAILED/RECONCILIATION_REQUIRED 상태를 별도 트랜잭션으로 확정한다.

**Tech Stack:** Java 21, Spring Boot, Spring MVC, Spring Data JPA, Bean Validation, RestClient, MySQL/H2, JUnit 5, AssertJ, Mockito, MockRestServiceServer

**Global Constraints:** 서비스 경로에 `/v1`을 넣지 않는다. 외부 Notion 경로 `/v1/pages`와 기존 설정의 `Notion-Version` 헤더는 유지한다. `NotionTeam`을 새 코드나 API에 사용하지 않는다. 권한은 `WorkspaceAuthorizationService`만 사용한다. OWNER와 MEMBER 모두 문서 생성 가능하다. 기본 템플릿을 만들지 않는다. Markdown 본문의 공백과 줄바꿈은 저장 및 전송 시 그대로 보존한다. 한 Workspace에는 네 목적의 ACTIVE 데이터베이스 매핑이 모두 존재한다는 MVP 전제를 유지한다.

---

## Task 1: Workspace 기반 연결 토대를 152 브랜치에 통합

**Files:**
- Merge from: `feature/S15P11A502-132-notion-workspace-connection`
- Keep from 132: `backend/src/main/java/com/sixmen/backend/workspace/**`
- Keep from 132: `backend/src/main/java/com/sixmen/backend/integration/notion/{controller,domain,repository,service,security}/**` 중 연결/OAuth/토큰 소유권 관련 파일
- Preserve for later refactor: `backend/src/main/java/com/sixmen/backend/integration/notion/{page,database,template,document}/**`
- Develop sync checkpoint: 최신 `origin/develop`의 Workspace/Auth/Jira/GitLab 기반을 먼저 동기화하고, 보존한 139~152 리소스는 후속 Task에서 Workspace 계약으로 전환한다.
- Test: `backend/src/test/java/com/sixmen/backend/workspace/**`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/**`

1. 현재 기준선을 기록한다.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.11.10-hotspot'
.\gradlew.bat test --tests 'com.sixmen.backend.integration.notion.*' --console=plain
git status --short
```

기대 결과: 기존 152 Notion 테스트가 통과하고 작업 트리는 이 계획 문서 외에 깨끗하다.

2. Workspace 연결 브랜치를 명시적 merge commit으로 통합한다.

```powershell
git merge --no-ff --no-commit feature/S15P11A502-132-notion-workspace-connection
```

충돌 해결 기준은 다음과 같이 고정한다.

- 인증·사용자·GitLab·Workspace·공통 보안 설정은 132 구현을 채택한다.
- `NotionConnection.workspaceId`, Workspace 단위 토큰 조회, `WorkspaceAuthorizationService`를 사용하는 132 연결/OAuth 구현을 채택한다.
- 152의 page/database/template/document 패키지는 삭제하지 않고 다음 Task에서 Workspace 기준으로 변환한다.
- 설정 파일의 Notion API 버전과 타임아웃은 현재 152 값을 보존하되 중복 키는 하나만 남긴다.
- 같은 클래스가 양쪽에 있으면 연결/OAuth/토큰 클래스는 132, 페이지/DB/템플릿/문서 클래스는 152를 기준으로 수동 병합한다.

3. 통합 결과에서 Workspace 권한 계약을 확인하는 테스트를 실행한다.

```powershell
.\gradlew.bat test --tests '*WorkspaceAuthorizationServiceTest' --tests '*NotionConnectionControllerTest' --tests '*NotionOAuthControllerTest' --console=plain
```

기대 결과: OWNER만 연결 관리가 가능하고 OWNER/MEMBER가 연결 조회를 공유하는 테스트가 통과한다.

4. merge commit을 확정한다.

```powershell
git add backend
git commit
```

---

## Task 2: Notion 페이지 선택을 Workspace 소유로 전환

> 사용자 결정: legacy NotionTeam 데이터는 자동 이관하지 않고, 최종 배포 직전 수동 reset 후 Workspace 기준으로 새로 생성한다.

**Files:**
- Rename: `backend/src/main/java/com/sixmen/backend/integration/notion/page/controller/NotionTeamPageController.java` → `NotionWorkspacePageController.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/page/domain/NotionPagePreference.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/page/repository/NotionPagePreferenceRepository.java`
- Rename: `backend/src/main/java/com/sixmen/backend/integration/notion/page/service/NotionTeamPageService.java` → `NotionWorkspacePageService.java`
- Rename tests: page controller/service tests to the corresponding Workspace names
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/page/domain/NotionPagePreferenceTest.java`

1. `NotionPagePreference`와 API가 `workspaceId`를 요구하는 실패 테스트를 먼저 작성한다.

```java
@Test
void workspace가_선택한_루트_페이지를_저장한다() {
    NotionPagePreference preference = NotionPagePreference.create(
            10L, NotionPageCategory.DATABASE_ROOT, "page-1", "Team Space");

    assertThat(preference.getWorkspaceId()).isEqualTo(10L);
}
```

컨트롤러 테스트는 `/api/workspaces/10/integrations/notion/pages`를 호출하고, MEMBER 조회·OWNER 변경 허용 및 MEMBER 변경 403을 검증한다.

2. 실패를 확인한다.

```powershell
.\gradlew.bat test --tests '*NotionWorkspacePage*' --tests '*NotionPagePreferenceTest' --console=plain
```

기대 결과: 아직 Workspace 기반 클래스와 필드가 없어 컴파일 또는 계약 검증이 실패한다.

3. 엔티티/리포지토리/서비스/컨트롤러를 다음 계약으로 변경한다.

```java
Optional<NotionPagePreference> findByWorkspaceIdAndCategory(
        Long workspaceId, NotionPageCategory category);

List<NotionPageSearchResponse> search(Long workspaceId, Long userId, String query);

NotionPageResponse saveRootPage(
        Long workspaceId, Long userId, NotionPagePreferenceRequest request);
```

- 조회와 검색은 `workspaceAuthorizationService.requireMember(workspaceId, userId)`를 호출한다.
- 루트 페이지 저장/변경은 `requireOwner`를 호출한다.
- Notion 호출은 `notionApiService.searchPages(workspaceId, query)`처럼 Workspace 연결을 사용한다.
- DB unique key를 `(workspace_id, category)`로 바꾼다.

4. 테스트 통과를 확인하고 커밋한다.

```powershell
.\gradlew.bat test --tests '*NotionWorkspacePage*' --tests '*NotionPagePreference*' --console=plain
git add backend/src/main/java/com/sixmen/backend/integration/notion/page backend/src/test/java/com/sixmen/backend/integration/notion/page
git commit -m "refactor: [S15P11A502-152] Notion 페이지를 Workspace에 연결"
```

---

## Task 3: 네 개 데이터베이스 매핑과 생성을 Workspace 소유로 전환

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/database/controller/NotionDatabaseController.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabaseMapping.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/database/domain/NotionDatabasePurpose.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/database/repository/NotionDatabaseMappingRepository.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseBootstrapService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseMappingStateService.java`
- Modify tests under: `backend/src/test/java/com/sixmen/backend/integration/notion/database/**`

1. Workspace 권한과 title 속성 계약을 실패 테스트로 추가한다.

```java
@ParameterizedTest
@EnumSource(NotionDatabasePurpose.class)
void 각_목적은_정확히_하나의_title_속성을_제공한다(NotionDatabasePurpose purpose) {
    assertThat(purpose.titlePropertyName()).isNotBlank();
    assertThat(purpose.properties())
            .filteredOn(p -> p.type() == NotionDatabasePropertyType.TITLE)
            .hasSize(1);
}
```

서비스/컨트롤러 테스트는 다음을 검증한다.

- OWNER는 `/api/workspaces/{workspaceId}/integrations/notion/databases`에서 네 DB를 생성할 수 있다.
- MEMBER는 상태를 조회할 수 있으나 생성 요청은 403이다.
- 매핑 조회와 상태 갱신의 키가 `workspaceId + purpose`이다.

2. 실패를 실행한다.

```powershell
.\gradlew.bat test --tests '*NotionDatabase*' --console=plain
```

3. 구현을 Workspace 계약으로 변경한다.

```java
public String titlePropertyName() {
    return properties.stream()
            .filter(property -> property.type() == NotionDatabasePropertyType.TITLE)
            .map(NotionDatabasePropertyDefinition::name)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("title property is required"));
}
```

```java
Optional<NotionDatabaseMapping> findByWorkspaceIdAndPurpose(
        Long workspaceId, NotionDatabasePurpose purpose);

List<NotionDatabaseMapping> findAllByWorkspaceIdOrderByPurpose(Long workspaceId);
```

- `NotionDatabaseMapping.notionTeamId`를 `workspaceId`로 교체하고 unique key를 `(workspace_id, purpose)`로 변경한다.
- 생성은 `requireOwner`, 상태 조회는 `requireMember`를 사용한다.
- 부모 페이지는 Task 2의 Workspace preference에서 읽는다.
- `NotionApiService.createDatabase` 첫 인자는 `workspaceId`이다.
- 네 목적 전체 생성 및 기존 PROCESSING/ACTIVE/FAILED/RECONCILIATION_REQUIRED 복구 규칙은 유지한다.

4. 테스트를 통과시키고 커밋한다.

```powershell
.\gradlew.bat test --tests '*NotionDatabase*' --console=plain
git add backend/src/main/java/com/sixmen/backend/integration/notion/database backend/src/test/java/com/sixmen/backend/integration/notion/database
git commit -m "refactor: [S15P11A502-152] Notion 데이터베이스를 Workspace에 연결"
```

---

## Task 4: 기본 템플릿을 제거하고 Workspace별 사용자 템플릿만 저장

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/template/controller/NotionTemplateSettingController.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/template/domain/NotionTemplateSetting.java`
- Delete: `backend/src/main/java/com/sixmen/backend/integration/notion/template/domain/NotionTemplateSource.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/template/dto/NotionTemplateSettingRequest.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/template/dto/NotionTemplateSettingResponse.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/template/repository/NotionTemplateSettingRepository.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/template/service/NotionTemplateSettingService.java`
- Delete: `backend/src/main/java/com/sixmen/backend/integration/notion/team/**`
- Modify tests under: `backend/src/test/java/com/sixmen/backend/integration/notion/template/**`
- Delete tests under: `backend/src/test/java/com/sixmen/backend/integration/notion/team/**`

1. 기본값 부재와 Markdown 원문 보존을 테스트한다.

```java
@Test
void markdown의_앞뒤_공백과_줄바꿈을_그대로_보존한다() {
    String markdown = "\n# 회의록\n\n- 안건 1  \n";
    NotionTemplateSetting setting = NotionTemplateSetting.create(
            10L, NotionDatabasePurpose.MEETING, 20L, " 회의 템플릿 ", markdown);

    assertThat(setting.getTitle()).isEqualTo("회의 템플릿");
    assertThat(setting.getMarkdown()).isEqualTo(markdown);
}
```

서비스 테스트는 다음을 검증한다.

- 저장 전 목록은 빈 배열이다.
- 저장된 목적만 목록에 노출된다.
- ACTIVE 데이터베이스 매핑이 없으면 409이다.
- OWNER만 저장/수정할 수 있고 MEMBER는 목록을 볼 수 있다.
- 빈 Markdown은 거절하지만 100,000자 이하 원문은 trim하지 않는다.

2. 실패를 확인한다.

```powershell
.\gradlew.bat test --tests '*NotionTemplateSetting*' --console=plain
```

3. 엔티티와 API를 다음 계약으로 구현한다.

```java
public record NotionTemplateSettingRequest(
        @NotNull NotionDatabasePurpose purpose,
        @NotBlank @Size(max = 200) String title,
        @NotBlank @Size(max = 100000) String markdown) {
}
```

```java
public static NotionTemplateSetting create(
        Long workspaceId,
        NotionDatabasePurpose purpose,
        Long databaseMappingId,
        String title,
        String markdown) {
    return new NotionTemplateSetting(
            workspaceId,
            purpose,
            databaseMappingId,
            requireTitle(title),
            requireMarkdown(markdown));
}
```

- `requireTitle`은 `trim()`한 값으로 저장한다.
- `requireMarkdown`은 `isBlank()`와 길이만 검사하고 원문을 반환한다.
- unique key는 `(workspace_id, purpose)`로 둔다.
- 템플릿 행은 ACTIVE인 `NotionDatabaseMapping.id`를 보유한다.
- endpoint는 `/api/workspaces/{workspaceId}/integrations/notion/templates`이다.
- request/response에서 `source`, `serviceDefault`, 기본 제목/본문을 모두 제거한다.
- 목록은 repository에 실제 저장된 행만 반환한다.
- 모든 페이지/DB/템플릿 참조가 사라진 뒤 `integration/notion/team` 패키지를 삭제하고 `rg -n "NotionTeam|notionTeamId|notion_team_id" backend/src` 결과가 비어 있음을 확인한다.

4. 테스트 및 잔존 참조 검사를 통과시키고 커밋한다.

```powershell
.\gradlew.bat test --tests '*NotionTemplateSetting*' --tests '*NotionWorkspacePage*' --tests '*NotionDatabase*' --console=plain
rg -n "NotionTeam|notionTeamId|notion_team_id" backend/src
git add backend/src/main backend/src/test
git commit -m "refactor: [S15P11A502-152] 기본 템플릿과 NotionTeam 제거"
```

기대 결과: `rg`는 exit code 1과 빈 출력으로 종료한다.

---

## Task 5: Notion Create Page 요청에 Markdown을 직접 전달

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionApiClient.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClient.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionApiFailure.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionApiService.java`
- Delete: `backend/src/main/java/com/sixmen/backend/integration/notion/document/MarkdownTemplateRenderer.java`
- Delete: `backend/src/main/java/com/sixmen/backend/integration/notion/document/NotionDocumentBlock.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClientTest.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionApiServiceTest.java`
- Delete: `backend/src/test/java/com/sixmen/backend/integration/notion/document/MarkdownTemplateRendererTest.java`

1. HTTP 계약 테스트를 RED로 작성한다.

```java
server.expect(requestTo("https://api.notion.com/v1/pages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer token"))
        .andExpect(header("Notion-Version", configuredVersion))
        .andExpect(jsonPath("$.parent.data_source_id").value("ds-1"))
        .andExpect(jsonPath("$.properties.Name.title[0].text.content").value("회의 템플릿 - 2026-07-31"))
        .andExpect(jsonPath("$.markdown").value("# 제목\n\n- 항목"))
        .andExpect(jsonPath("$.children").doesNotExist());
```

추가로 400이 `BAD_REQUEST`, 401이 `UNAUTHORIZED`, 429가 `RATE_LIMITED`, 빈 page id/url 응답이 `INVALID_RESPONSE`가 되는 테스트를 둔다.

2. 실패를 확인한다.

```powershell
.\gradlew.bat test --tests '*RestClientNotionApiClientTest' --tests '*NotionApiServiceTest' --console=plain
```

3. 인터페이스와 요청 DTO를 변경한다.

```java
NotionCreatedPage createPage(
        String accessToken,
        String dataSourceId,
        String titlePropertyName,
        String title,
        String markdown);
```

```java
private record CreatePageRequest(
        PageParent parent,
        Map<String, TitleProperty> properties,
        String markdown) {
}
```

- `children` 생성 로직과 block 모델을 모두 제거한다.
- 외부 경로 `/v1/pages`와 기존 설정의 `Notion-Version` 헤더를 유지한다.
- 서비스의 모든 공개 메서드는 `workspaceId`로 토큰을 찾는다.
- `NotionApiFailure.BAD_REQUEST`를 추가하고 HTTP 400에 매핑한다.
- 401 토큰 refresh 1회, 429 backoff retry 1회라는 기존 정책은 유지한다.

4. 테스트를 통과시키고 커밋한다.

```powershell
.\gradlew.bat test --tests '*RestClientNotionApiClientTest' --tests '*NotionApiServiceTest' --console=plain
git add backend/src/main/java/com/sixmen/backend/integration/notion/client backend/src/main/java/com/sixmen/backend/integration/notion/service backend/src/main/java/com/sixmen/backend/integration/notion/document backend/src/test/java/com/sixmen/backend/integration/notion/client backend/src/test/java/com/sixmen/backend/integration/notion/service backend/src/test/java/com/sixmen/backend/integration/notion/document
git commit -m "refactor: [S15P11A502-152] Markdown으로 Notion 페이지 생성"
```

---

## Task 6: 문서 생성 멱등 상태를 영속화

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/document/domain/NotionDocumentCreation.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/document/domain/NotionDocumentCreationStatus.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/document/domain/NotionDocumentCreationFailureCode.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/document/repository/NotionDocumentCreationRepository.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/document/domain/NotionDocumentCreationTest.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/document/repository/NotionDocumentCreationRepositoryTest.java`

1. 상태 전이와 unique key 테스트를 먼저 작성한다.

```java
@Test
void 완료하면_Notion_페이지_정보를_기록한다() {
    NotionDocumentCreation creation = NotionDocumentCreation.start(
            10L, 100L, NotionDatabasePurpose.MEETING, 20L, 30L,
            "request-1", "회의 템플릿 - 2026-07-31");

    creation.complete("page-1", "https://notion.so/page-1");

    assertThat(creation.getStatus()).isEqualTo(NotionDocumentCreationStatus.COMPLETED);
    assertThat(creation.getNotionPageId()).isEqualTo("page-1");
}
```

repository 테스트는 `(workspace_id, idempotency_key)`가 중복 저장되지 않고 다른 Workspace에서는 같은 key를 허용함을 검증한다.

2. 실패를 확인한다.

```powershell
.\gradlew.bat test --tests '*NotionDocumentCreationTest' --tests '*NotionDocumentCreationRepositoryTest' --console=plain
```

3. 다음 필드와 전이를 구현한다.

```text
id, workspaceId, requestedByUserId, purpose,
databaseMappingId, templateSettingId, idempotencyKey, title,
status, notionPageId, url, failureCode, createdAt, updatedAt
```

- 상태: `PROCESSING`, `COMPLETED`, `FAILED`, `RECONCILIATION_REQUIRED`.
- failure code: `BAD_REQUEST`, `AUTHENTICATION_REQUIRED`, `ACCESS_DENIED`, `RESOURCE_NOT_FOUND`, `RATE_LIMITED`, `PROVIDER_UNAVAILABLE`, `NETWORK_ERROR`, `INVALID_RESPONSE`, `UNKNOWN_PROVIDER_ERROR`.
- `complete`는 PROCESSING에서만 가능하고 page id/url을 필수로 저장한다.
- `fail`과 `requireReconciliation`은 PROCESSING에서만 가능하다.
- DB unique key는 `(workspace_id, idempotency_key)`, idempotency key 최대 길이는 128이다.
- repository에는 `findByWorkspaceIdAndIdempotencyKey`와 pessimistic lock 조회 메서드를 둔다.

4. 테스트를 통과시키고 커밋한다.

```powershell
.\gradlew.bat test --tests '*NotionDocumentCreationTest' --tests '*NotionDocumentCreationRepositoryTest' --console=plain
git add backend/src/main/java/com/sixmen/backend/integration/notion/document backend/src/test/java/com/sixmen/backend/integration/notion/document
git commit -m "feat: [S15P11A502-152] 문서 생성 멱등 상태 저장"
```

---

## Task 7: 멱등 선점과 결과 확정을 트랜잭션으로 분리

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/document/service/NotionDocumentCreationStateService.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/document/service/NotionDocumentCreationClaim.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/document/service/NotionDocumentCreationStateServiceTest.java`

1. 다음 시나리오를 실패 테스트로 작성한다.

- 새 key는 PROCESSING 행을 만들고 `newRequest=true`를 반환한다.
- COMPLETED key 재요청은 저장된 결과와 `replayed=true`를 반환한다.
- 같은 key에 다른 purpose를 보내면 409다.
- 진행 중 key는 409다.
- FAILED key는 동일 요청으로 다시 선점 가능하다.
- RECONCILIATION_REQUIRED key는 자동 재호출하지 않고 409다.

```java
NotionDocumentCreationClaim claim = stateService.claim(
        workspaceId, userId, purpose, mappingId, templateId, key, title);
```

2. 실패를 확인한다.

```powershell
.\gradlew.bat test --tests '*NotionDocumentCreationStateServiceTest' --console=plain
```

3. `REQUIRES_NEW` 트랜잭션으로 구현한다.

```java
@Transactional(propagation = Propagation.REQUIRES_NEW)
public NotionDocumentCreationClaim claim(...) { ... }

@Transactional(propagation = Propagation.REQUIRES_NEW)
public NotionDocumentCreation complete(Long id, String pageId, String url) { ... }

@Transactional(propagation = Propagation.REQUIRES_NEW)
public void fail(Long id, NotionDocumentCreationFailureCode code) { ... }

@Transactional(propagation = Propagation.REQUIRES_NEW)
public void requireReconciliation(Long id, NotionDocumentCreationFailureCode code) { ... }
```

- idempotency key는 trim 후 빈 값과 128자 초과를 거절한다.
- unique constraint 경합 시 다시 조회해 같은 멱등 판정을 수행한다.
- Notion 네트워크 호출은 이 서비스의 트랜잭션 밖에서 수행한다.

4. 테스트를 통과시키고 커밋한다.

```powershell
.\gradlew.bat test --tests '*NotionDocumentCreationStateServiceTest' --console=plain
git add backend/src/main/java/com/sixmen/backend/integration/notion/document/service backend/src/test/java/com/sixmen/backend/integration/notion/document/service
git commit -m "feat: [S15P11A502-152] 문서 생성 멱등 처리"
```

---

## Task 8: Workspace MEMBER용 문서 생성 오케스트레이션 구현

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/document/dto/NotionDocumentCreateRequest.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/document/dto/NotionDocumentCreateResponse.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/document/service/NotionDocumentCreationService.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/document/service/NotionDocumentCreationServiceTest.java`

1. Clock을 고정한 핵심 흐름 테스트를 RED로 작성한다.

```java
Clock clock = Clock.fixed(
        Instant.parse("2026-07-30T15:00:00Z"), ZoneId.of("Asia/Seoul"));

assertThat(result.title()).isEqualTo("회의 템플릿 - 2026-07-31");
verify(notionApiService).createPage(
        workspaceId,
        "data-source-1",
        "이름",
        "회의 템플릿 - 2026-07-31",
        storedMarkdown);
```

다음도 검증한다.

- OWNER와 MEMBER 모두 `requireMember` 검사를 통과하면 생성할 수 있다.
- ACTIVE 매핑이 없거나 템플릿이 없으면 Notion을 호출하지 않고 409다.
- 템플릿의 `databaseMappingId`가 현재 ACTIVE 매핑과 다르면 409다.
- replay는 Notion을 다시 호출하지 않는다.
- Markdown이 한 글자도 변형되지 않고 클라이언트로 전달된다.
- 공급자 결과가 확정된 400/403/404/429는 FAILED로 기록된다.
- 네트워크 오류, 5xx, 잘못된 응답, 알 수 없는 공급자 오류는 `RECONCILIATION_REQUIRED`로 기록된다.

2. 실패를 확인한다.

```powershell
.\gradlew.bat test --tests '*NotionDocumentCreationServiceTest' --console=plain
```

3. 다음 순서로 오케스트레이션한다.

```java
public NotionDocumentCreateResponse create(
        Long workspaceId,
        Long userId,
        String idempotencyKey,
        NotionDocumentCreateRequest request) {
    workspaceAuthorizationService.requireMember(workspaceId, userId);
    NotionDatabaseMapping mapping = requireActiveMapping(workspaceId, request.purpose());
    NotionTemplateSetting template = requireTemplate(workspaceId, request.purpose(), mapping.getId());
    String title = template.getTitle() + " - "
            + LocalDate.now(clock.withZone(ZoneId.of("Asia/Seoul")));
    NotionDocumentCreationClaim claim = stateService.claim(
            workspaceId, userId, request.purpose(), mapping.getId(), template.getId(),
            idempotencyKey, title);
    if (claim.replayed()) {
        return NotionDocumentCreateResponse.replayed(claim.creation());
    }
    return createInNotionAndFinalize(claim.creation(), mapping, template);
}
```

- `NotionDatabasePurpose.titlePropertyName()`으로 title property를 얻는다.
- `NotionApiService.createPage`에는 Workspace 연결 토큰, `dataSourceId`, 제목, Markdown 원문을 전달한다.
- 성공 시 page id/url을 확정하고 `replayed=false`로 반환한다.
- Notion 예외를 failure code로 변환한 후 상태를 먼저 저장하고 API 예외를 던진다.

4. 테스트를 통과시키고 커밋한다.

```powershell
.\gradlew.bat test --tests '*NotionDocumentCreationServiceTest' --console=plain
git add backend/src/main/java/com/sixmen/backend/integration/notion/document backend/src/test/java/com/sixmen/backend/integration/notion/document
git commit -m "feat: [S15P11A502-152] Workspace Notion 문서 생성"
```

---

## Task 9: 버전 없는 서비스 API와 오류 응답 완성

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/document/controller/NotionDocumentController.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/document/service/NotionDocumentCreationException.java`
- Modify: `backend/src/main/java/com/sixmen/backend/global/exception/GlobalExceptionHandler.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/document/controller/NotionDocumentControllerTest.java`

1. MockMvc 계약 테스트를 RED로 작성한다.

```java
mockMvc.perform(post("/api/workspaces/{workspaceId}/integrations/notion/documents", 10L)
        .header("Idempotency-Key", "request-1")
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"purpose\":\"MEETING\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.title").value("회의 템플릿 - 2026-07-31"))
        .andExpect(jsonPath("$.data.replayed").value(false));
```

동일 key replay는 200과 `replayed=true`, header 누락/blank는 400, 권한 없음은 403을 검증한다. 경로에 `/v1`이 없는 것도 테스트 문자열로 고정한다.

2. 실패를 확인한다.

```powershell
.\gradlew.bat test --tests '*NotionDocumentControllerTest' --console=plain
```

3. endpoint와 상태 코드를 구현한다.

```java
@PostMapping("/api/workspaces/{workspaceId}/integrations/notion/documents")
public ResponseEntity<ApiResponse<NotionDocumentCreateResponse>> create(
        @PathVariable Long workspaceId,
        @AuthenticationPrincipal CustomUserPrincipal principal,
        @RequestHeader("Idempotency-Key") String idempotencyKey,
        @Valid @RequestBody NotionDocumentCreateRequest request) {
    NotionDocumentCreateResponse response = service.create(
            workspaceId, principal.getUserId(), idempotencyKey, request);
    HttpStatus status = response.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
    return ResponseEntity.status(status).body(ApiResponse.success(response));
}
```

오류 매핑은 다음으로 고정한다.

| 조건 | HTTP |
|---|---:|
| 매핑/템플릿 없음, 진행 중 key, reconcile 필요 key | 409 |
| Notion 400/403/404 | 502 |
| 401 refresh 후에도 실패 | 409 |
| 429 재시도 소진, 5xx, network, invalid response | 503 |

4. 테스트를 통과시키고 커밋한다.

```powershell
.\gradlew.bat test --tests '*NotionDocumentControllerTest' --tests '*NotionDocumentCreationServiceTest' --console=plain
git add backend/src/main/java/com/sixmen/backend/integration/notion/document backend/src/main/java/com/sixmen/backend/global/exception/GlobalExceptionHandler.java backend/src/test/java/com/sixmen/backend/integration/notion/document
git commit -m "feat: [S15P11A502-152] Notion 문서 생성 API 제공"
```

---

## Task 10: ERD/API 문서와 전체 회귀 검증

**Files:**
- Modify: `backend/docs/ERD.md`
- Create: `backend/docs/notion-document-api.md`
- Modify: `backend/docs/superpowers/specs/2026-07-30-notion-document-creation-design.md` only if implementation discovered a verified contract correction
- Test: all backend tests

1. 문서에 최종 데이터 관계와 API 예시를 기록한다.

```text
Workspace 1 --- 1 NotionConnection
Workspace 1 --- 4 NotionDatabaseMapping
NotionDatabaseMapping 1 --- 0..1 NotionTemplateSetting
Workspace 1 --- N NotionDocumentCreation
```

API 문서에는 요청 header/body, 201 최초 응답, 200 replay 응답, 오류 표, `Asia/Seoul` 제목 규칙, Markdown 직접 전송, OWNER/MEMBER 권한을 포함한다.

2. 금지된 모델과 경로가 남지 않았는지 검사한다.

```powershell
rg -n "NotionTeam|notionTeamId|notion_team_id|/api/v1|serviceDefault|NotionTemplateSource|MarkdownTemplateRenderer|NotionDocumentBlock" backend/src backend/docs
```

기대 결과: 역사적 설계 문서 인용을 제외한 소스/현재 API 문서에서는 빈 결과다. 역사적 문서에 남아 있다면 해당 문서가 폐기된 설계임을 제목 아래에 명시한다.

3. 전체 검증을 실행한다.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.11.10-hotspot'
.\gradlew.bat test --console=plain --rerun-tasks
git diff --check
git status --short
```

기대 결과: 모든 테스트 통과, whitespace 오류 없음, 의도한 파일만 변경됨.

4. 문서를 커밋한다.

```powershell
git add backend/docs
git commit -m "docs: [S15P11A502-152] Notion 문서 생성 API 정리"
```

5. 최종 커밋 범위와 원격 차이를 확인한다.

```powershell
git log --oneline --decorate origin/feature/S15P11A502-152-notion-document-creation..HEAD
git diff --stat origin/feature/S15P11A502-152-notion-document-creation...HEAD
```
