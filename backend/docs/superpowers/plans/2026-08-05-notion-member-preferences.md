# Notion Member Preferences Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 모든 워크스페이스 멤버가 공용 Notion 템플릿과 중요문서를 관리하고, 기존 API 경로·응답을 유지하면서 즐겨찾기를 사용자별로 격리한다.

**Architecture:** 공용 중요문서와 개인 즐겨찾기를 각각 `notion_important_pages`, `notion_page_favorites` aggregate로 분리한다. 기존 preference PUT은 정확히 한 boolean 필드만 받아 principal 기준 개인 상태 또는 Workspace 공용 상태를 변경하며, 조회 응답은 기존 `favorite`·`important` 필드를 유지한다. 이 브랜치는 백엔드만 변경하고 프론트 후속 작업에 필요한 계약은 별도 handoff 문서로 제공한다.

**Tech Stack:** Java 21, Spring Boot 4.1, Spring Data JPA, Bean Validation, PostgreSQL, JUnit 5, Mockito

## Global Constraints

- 기존 `PUT /api/workspaces/{workspaceId}/integrations/notion/pages/{pageId}/preference` 경로와 `NotionPageResponse` JSON 필드를 유지한다.
- `GET /api/workspaces/{workspaceId}/integrations/notion/pages/registered?category={category}`는 기존 JSON 배열과 `pageId`, `title`, `url`, `icon`, `lastEditedTime`, `favorite`, `important` 필드 이름·타입을 그대로 유지하며 `userId`나 새 wrapper를 추가하지 않는다.
- preference 요청은 `favorite` 또는 `important` 중 정확히 하나만 포함하며 둘 다 있거나 없으면 `400`이다.
- `favorite`은 인증 principal의 개인 상태이고 `important`는 Workspace 공용 상태다.
- 템플릿 조회·등록·수정과 중요문서·즐겨찾기 mutation은 모두 `requireMember`를 사용한다.
- OAuth 연결·해제, Database 생성 권한, 최대 3개 UI 제한과 정렬 영속화는 변경하지 않는다.
- 신규 npm/Gradle 의존성이나 migration framework를 추가하지 않는다.
- `frontend/` 아래의 코드와 문서는 수정하지 않는다. 프론트 변경은 handoff 문서에만 기술한다.
- provider에서 검증한 canonical page ID와 snapshot만 저장하고 등록 목록 조회에서 페이지별 provider 재조회를 만들지 않는다.
- 최신 `develop` 기준 전체 backend test는 기존 `JiraWebhookRegistryTest` 생성자 불일치로 `compileTestJava`에서 실패한다. 이 파일은 수정하지 않고 Notion 변경과 기준선 실패를 별도로 보고한다.

---

### Task 1: 공용 중요문서와 개인 즐겨찾기 persistence 경계 추가

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/page/domain/NotionImportantPage.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/page/domain/NotionPageFavorite.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/page/repository/NotionImportantPageRepository.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/page/repository/NotionPageFavoriteRepository.java`
- Create: `backend/src/test/java/com/sixmen/backend/integration/notion/page/domain/NotionImportantPageTest.java`
- Create: `backend/src/test/java/com/sixmen/backend/integration/notion/page/domain/NotionPageFavoriteTest.java`
- Create: `backend/src/test/java/com/sixmen/backend/integration/notion/page/repository/NotionPageRegistrationRepositoryTest.java`

**Interfaces:**
- Consumes: `NotionPageSummary(String id, String title, String url, String icon, String lastEditedTime)`.
- Produces: `NotionImportantPage.create(Long workspaceId, NotionPageSummary page)`, `refreshSnapshot(NotionPageSummary page)`.
- Produces: `NotionPageFavorite.create(Long workspaceId, Long userId, NotionPageSummary page)`, `refreshSnapshot(NotionPageSummary page)`.
- Produces: important lookup by `(workspaceId, pageId)` and favorite lookup by `(workspaceId, userId, pageId)`, including collection and bulk-delete methods used by Tasks 2–4.

- [ ] **Step 1: Write failing aggregate tests**

```java
@Test
void importantPage_ownsWorkspaceSnapshot() {
    NotionImportantPage page = NotionImportantPage.create(7L, summary("page-1", "Roadmap"));

    assertThat(page.getWorkspaceId()).isEqualTo(7L);
    assertThat(page.getPageId()).isEqualTo("page-1");
    assertThat(page.getTitle()).isEqualTo("Roadmap");
}

@Test
void favorite_ownsUserScopedSnapshot() {
    NotionPageFavorite favorite = NotionPageFavorite.create(7L, 21L, summary("page-1", "Roadmap"));

    assertThat(favorite.getWorkspaceId()).isEqualTo(7L);
    assertThat(favorite.getUserId()).isEqualTo(21L);
    assertThat(favorite.getPageId()).isEqualTo("page-1");
}
```

Use a local `summary(pageId, title)` helper returning a complete `NotionPageSummary`. Add negative tests for null/zero IDs, blank page IDs, and changing an existing aggregate to a different canonical page ID.

- [ ] **Step 2: Run the new domain tests and record the expected red state**

Run:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.11.10-hotspot'
.\gradlew.bat test --tests '*NotionImportantPageTest' --tests '*NotionPageFavoriteTest' --console=plain
```

Expected project baseline: `compileTestJava` stops first at the known unrelated `JiraWebhookRegistryTest` constructor error. Confirm the new classes are also absent from the test sources before implementation; do not edit the Jira test.

- [ ] **Step 3: Implement the two focused JPA aggregates**

Use the existing snapshot lengths and validation behavior from `NotionPagePreference`, but do not add a shared base entity.

```java
@Entity
@Table(name = "notion_important_pages", uniqueConstraints = @UniqueConstraint(
        name = "uk_notion_important_page_workspace_page",
        columnNames = {"workspace_id", "page_id"}))
public class NotionImportantPage {
    private NotionImportantPage(Long workspaceId, NotionPageSummary page) {
        this.workspaceId = requirePositiveId(workspaceId, "workspaceId");
        replaceSnapshot(page);
    }

    public static NotionImportantPage create(Long workspaceId, NotionPageSummary page) {
        return new NotionImportantPage(workspaceId, page);
    }

    public void refreshSnapshot(NotionPageSummary page) {
        replaceSnapshot(page);
    }
}
```

```java
@Entity
@Table(name = "notion_page_favorites", uniqueConstraints = @UniqueConstraint(
        name = "uk_notion_page_favorite_workspace_user_page",
        columnNames = {"workspace_id", "user_id", "page_id"}),
        indexes = @Index(name = "idx_notion_page_favorite_workspace_user",
                columnList = "workspace_id,user_id"))
public class NotionPageFavorite {
    private NotionPageFavorite(Long workspaceId, Long userId, NotionPageSummary page) {
        this.workspaceId = requirePositiveId(workspaceId, "workspaceId");
        this.userId = requirePositiveId(userId, "userId");
        replaceSnapshot(page);
    }

    public static NotionPageFavorite create(Long workspaceId, Long userId, NotionPageSummary page) {
        return new NotionPageFavorite(workspaceId, userId, page);
    }

    public void refreshSnapshot(NotionPageSummary page) {
        replaceSnapshot(page);
    }
}
```

Both entities contain `id`, ownership columns, `pageId`, `title`, `url`, `icon`, and `lastEditedTime`. Keep protected no-arg constructors and prohibit changing `pageId` during refresh.

- [ ] **Step 4: Write failing repository contract tests**

```java
@DataJpaTest
class NotionPageRegistrationRepositoryTest {
    @Autowired NotionImportantPageRepository importantRepository;
    @Autowired NotionPageFavoriteRepository favoriteRepository;

    @Test
    void samePage_canBeFavoritedByDifferentUsers() {
        favoriteRepository.saveAndFlush(NotionPageFavorite.create(7L, 21L, summary("page-1")));
        favoriteRepository.saveAndFlush(NotionPageFavorite.create(7L, 22L, summary("page-1")));

        assertThat(favoriteRepository.findAllByWorkspaceIdAndUserId(7L, 21L)).hasSize(1);
        assertThat(favoriteRepository.findAllByWorkspaceIdAndUserId(7L, 22L)).hasSize(1);
    }

    @Test
    void sameUser_cannotDuplicateFavorite() {
        favoriteRepository.saveAndFlush(NotionPageFavorite.create(7L, 21L, summary("page-1")));
        assertThatThrownBy(() -> favoriteRepository.saveAndFlush(
                NotionPageFavorite.create(7L, 21L, summary("page-1"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
```

Also assert unique `(workspaceId, pageId)` for important pages and batched `pageIdIn` lookup isolation by user.

- [ ] **Step 5: Implement repository interfaces**

```java
public interface NotionImportantPageRepository extends JpaRepository<NotionImportantPage, Long> {
    List<NotionImportantPage> findAllByWorkspaceIdAndPageIdIn(Long workspaceId, Collection<String> pageIds);
    Optional<NotionImportantPage> findByWorkspaceIdAndPageId(Long workspaceId, String pageId);
    List<NotionImportantPage> findAllByWorkspaceId(Long workspaceId);
    void deleteByWorkspaceIdAndPageId(Long workspaceId, String pageId);
    int deleteAllByWorkspaceIdInBulk(Long workspaceId);
}
```

```java
public interface NotionPageFavoriteRepository extends JpaRepository<NotionPageFavorite, Long> {
    List<NotionPageFavorite> findAllByWorkspaceIdAndUserIdAndPageIdIn(
            Long workspaceId, Long userId, Collection<String> pageIds);
    Optional<NotionPageFavorite> findByWorkspaceIdAndUserIdAndPageId(
            Long workspaceId, Long userId, String pageId);
    List<NotionPageFavorite> findAllByWorkspaceIdAndUserId(Long workspaceId, Long userId);
    void deleteByWorkspaceIdAndUserIdAndPageId(Long workspaceId, Long userId, String pageId);
    int deleteAllByWorkspaceIdInBulk(Long workspaceId);
    void deleteAllByUserId(Long userId);
}
```

Implement bulk methods with explicit `@Modifying(flushAutomatically = true)` JPQL, matching current repository conventions.

- [ ] **Step 6: Verify production compilation and document the test baseline**

Run:

```powershell
.\gradlew.bat compileJava --console=plain
.\gradlew.bat test --tests '*NotionImportantPageTest' --tests '*NotionPageFavoriteTest' --tests '*NotionPageRegistrationRepositoryTest' --console=plain
```

Expected: `compileJava` passes. Until the upstream Jira fixture is repaired, the selected test command reaches the same known `compileTestJava` Jira error; after that repair it must pass all new tests.

- [ ] **Step 7: Commit the persistence boundary**

```powershell
git add -- backend/src/main/java/com/sixmen/backend/integration/notion/page/domain/NotionImportantPage.java backend/src/main/java/com/sixmen/backend/integration/notion/page/domain/NotionPageFavorite.java backend/src/main/java/com/sixmen/backend/integration/notion/page/repository/NotionImportantPageRepository.java backend/src/main/java/com/sixmen/backend/integration/notion/page/repository/NotionPageFavoriteRepository.java backend/src/test/java/com/sixmen/backend/integration/notion/page/domain/NotionImportantPageTest.java backend/src/test/java/com/sixmen/backend/integration/notion/page/domain/NotionPageFavoriteTest.java backend/src/test/java/com/sixmen/backend/integration/notion/page/repository/NotionPageRegistrationRepositoryTest.java
git commit -m "feat: Notion 중요문서와 개인 즐겨찾기 저장소 분리"
```

### Task 2: 단일 필드 preference 계약과 사용자별 페이지 서비스 구현

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/page/dto/NotionPagePreferenceRequest.java:4`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/page/dto/NotionPageResponse.java:7-30`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageController.java:56-70`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageService.java:33-164`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageControllerTest.java`
- Rewrite: `backend/src/test/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageServiceTest.java`

**Interfaces:**
- Consumes: Task 1 repositories and aggregates.
- Produces: `NotionPagePreferenceRequest(Boolean favorite, Boolean important)` with `changesFavorite()` and `changesImportant()`.
- Produces: unchanged public service signatures and unchanged `NotionPageResponse` JSON components.

- [ ] **Step 1: Write controller tests for the XOR request contract**

Add success cases for `{"favorite":true}`, `{"favorite":false}`, `{"important":true}`, and `{"important":false}`. Add these validation failures:

```java
@Test
void preference_rejectsBothFields() throws Exception {
    mockMvc.perform(put("/api/workspaces/7/integrations/notion/pages/page-1/preference")
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .contentType("application/json")
                    .content("""{"favorite":true,"important":false}"""))
            .andExpect(status().isBadRequest());

    verifyNoInteractions(workspacePageService);
}

@Test
void preference_rejectsMissingFields() throws Exception {
    mockMvc.perform(put("/api/workspaces/7/integrations/notion/pages/page-1/preference")
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .contentType("application/json")
                    .content("{}"))
            .andExpect(status().isBadRequest());
}
```

Extend `registeredRoute_acceptsEverySupportedCategory` with one non-empty response and assert the compatibility
contract directly:

```java
mockMvc.perform(get("/api/workspaces/7/integrations/notion/pages/registered")
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .queryParam("category", "FAVORITE"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].pageId").value("page-1"))
        .andExpect(jsonPath("$.data[0].title").value("Roadmap"))
        .andExpect(jsonPath("$.data[0].url").value("https://www.notion.so/page-1"))
        .andExpect(jsonPath("$.data[0].icon").value("📌"))
        .andExpect(jsonPath("$.data[0].lastEditedTime").value("2026-08-05T00:00:00.000Z"))
        .andExpect(jsonPath("$.data[0].favorite").value(true))
        .andExpect(jsonPath("$.data[0].important").value(false))
        .andExpect(jsonPath("$.data[0].userId").doesNotExist());
```

Keep `$.data` as the same array under the existing `ApiResponse`; do not introduce `pages`, pagination, or another
response wrapper for this route.

- [ ] **Step 2: Implement the request DTO validation**

```java
public record NotionPagePreferenceRequest(Boolean favorite, Boolean important) {
    @JsonIgnore
    @AssertTrue(message = "favorite 또는 important 중 하나만 전달해야 합니다.")
    public boolean isSinglePreferenceChange() {
        return (favorite == null) != (important == null);
    }

    public boolean changesFavorite() { return favorite != null; }
    public boolean changesImportant() { return important != null; }
}
```

Keep `@Valid` on the controller request body. Do not accept a `userId` in the request.

Add an `@Operation` description to the existing PUT handler stating that exactly one of `favorite` and `important`
is required, `favorite` uses the authenticated principal, `important` is Workspace-shared, and the response keeps
both booleans.

- [ ] **Step 3: Replace service tests with personal/shared behavior tests**

Use `MEMBER_A_ID` and `MEMBER_B_ID` fixtures and write these named tests:

- `search_mergesCurrentUserFavoriteAndWorkspaceImportant`: return one favorite for A and one important row for the
  same provider page; assert one response with both booleans true and verify both collection repositories receive
  exactly the visible page ID list.
- `favoriteUpdate_memberStoresOnlyPrincipalFavorite`: submit `new NotionPagePreferenceRequest(true, null)` as A;
  capture the saved favorite and assert its `userId` is A, then verify the important repository never saves or deletes.
- `favoriteRemoval_doesNotDeleteOtherUsersFavoriteOrImportantPage`: submit
  `new NotionPagePreferenceRequest(false, null)` as A; verify deletion key `(workspaceId, A, pageId)` and no B-scoped
  call or important delete.
- `importantUpdate_memberStoresWorkspaceSharedPage`: submit
  `new NotionPagePreferenceRequest(null, true)` and capture an important row keyed only by Workspace and page.
- `importantRemoval_doesNotDeleteAnyFavorite`: verify only `(workspaceId, pageId)` important deletion.
- `listRegistered_favoriteReturnsOnlyCurrentUserRows`: stub A and B lists separately; call as A and assert only A's
  page appears with all seven existing response fields populated from the stored snapshot.
- `listRegistered_allMergesSamePageWithBothFlags`: return the same page ID from A's favorites and Workspace important
  rows; assert one response with both booleans true.

Every mutation test verifies `requireMember` and `never().requireOwner`. Every registered-list test verifies
`verifyNoInteractions(notionApiService)`.

- [ ] **Step 4: Refactor response factories around booleans and snapshots**

Use explicit state inputs instead of importing the legacy aggregate:

```java
public static NotionPageResponse from(NotionPageSummary page, boolean favorite, boolean important) {
    return new NotionPageResponse(page.id(), page.title(), page.url(), page.icon(),
            page.lastEditedTime(), favorite, important);
}

public static NotionPageResponse from(NotionImportantPage page, boolean favorite) {
    return new NotionPageResponse(page.getPageId(), page.getTitle(), page.getUrl(), page.getIcon(),
            page.getLastEditedTime(), favorite, true);
}

public static NotionPageResponse from(NotionPageFavorite page, boolean important) {
    return new NotionPageResponse(page.getPageId(), page.getTitle(), page.getUrl(), page.getIcon(),
            page.getLastEditedTime(), true, important);
}
```

When `ALL` contains the same page in both repositories, choose one stored snapshot deterministically and return both flags as true. Preserve the record components and JSON names exactly.

- [ ] **Step 5: Implement batched search and registered-list merge**

In `search(userId, workspaceId)`:

```java
authorizationService.requireMember(userId, workspaceId);
List<String> pageIds = visiblePages.stream().map(NotionPageSummary::id).toList();
Map<String, NotionImportantPage> importantByPageId = importantRepository
        .findAllByWorkspaceIdAndPageIdIn(workspaceId, pageIds).stream()
        .collect(Collectors.toMap(NotionImportantPage::getPageId, Function.identity()));
Map<String, NotionPageFavorite> favoriteByPageId = favoriteRepository
        .findAllByWorkspaceIdAndUserIdAndPageIdIn(workspaceId, userId, pageIds).stream()
        .collect(Collectors.toMap(NotionPageFavorite::getPageId, Function.identity()));
```

Map each provider page with `favoriteByPageId.containsKey(page.id())` and
`importantByPageId.containsKey(page.id())`. Preserve the existing cursor collection and 20-page limit.

In `listRegistered`, query only the repository needed for `FAVORITE` or `IMPORTANT`. For `ALL`, merge into a `LinkedHashMap<String, NotionPageResponse>` so a page present in both lists appears once with both flags true. Do not call `NotionApiService` for registered lists.

- [ ] **Step 6: Implement principal-scoped mutation branches**

Keep provider validation before persistence so the response has a verified current snapshot.

```java
@Transactional
public NotionPageResponse updatePreference(
        Long userId, Long workspaceId, String pageId, NotionPagePreferenceRequest request) {
    authorizationService.requireMember(userId, workspaceId);
    NotionPageSummary page = notionApiService.retrievePage(workspaceId, pageId);

    if (request.changesFavorite()) {
        updateFavorite(workspaceId, userId, page, request.favorite());
    } else {
        updateImportant(workspaceId, page, request.important());
    }

    boolean favorite = favoriteRepository
            .findByWorkspaceIdAndUserIdAndPageId(workspaceId, userId, page.id()).isPresent();
    boolean important = importantRepository
            .findByWorkspaceIdAndPageId(workspaceId, page.id()).isPresent();
    return NotionPageResponse.from(page, favorite, important);
}
```

Each `true` branch creates or refreshes its own aggregate; each `false` branch deletes only its own key. Repeated true/false requests are successful.

- [ ] **Step 7: Run focused checks**

```powershell
.\gradlew.bat compileJava --console=plain
.\gradlew.bat test --tests '*NotionWorkspacePageControllerTest' --tests '*NotionWorkspacePageServiceTest' --console=plain
```

Expected: main compilation passes. Record the known Jira `compileTestJava` blocker if still present; once repaired upstream, all selected Notion tests must pass.

- [ ] **Step 8: Commit the API and service behavior**

```powershell
git add -- backend/src/main/java/com/sixmen/backend/integration/notion/page/dto/NotionPagePreferenceRequest.java backend/src/main/java/com/sixmen/backend/integration/notion/page/dto/NotionPageResponse.java backend/src/main/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageController.java backend/src/main/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageService.java backend/src/test/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageControllerTest.java backend/src/test/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageServiceTest.java
git commit -m "feat: Notion 페이지 설정을 멤버별 범위로 처리"
```

### Task 3: 연결 해제·Workspace 삭제·회원 탈퇴 정리 전환

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionWorkspaceResourceResetService.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionWorkspaceResourceResetServiceTest.java`
- Modify: `backend/src/main/java/com/sixmen/backend/user/service/UserDataEraser.java:22-47`
- Modify: `backend/src/test/java/com/sixmen/backend/user/service/UserDataEraserTest.java`
- Delete: `backend/src/main/java/com/sixmen/backend/integration/notion/page/domain/NotionPagePreference.java`
- Delete: `backend/src/main/java/com/sixmen/backend/integration/notion/page/repository/NotionPagePreferenceRepository.java`
- Delete: `backend/src/test/java/com/sixmen/backend/integration/notion/page/domain/NotionPagePreferenceTest.java`

**Interfaces:**
- Consumes: `deleteAllByWorkspaceIdInBulk` and `deleteAllByUserId` from Task 1.
- Produces: no runtime reference to the legacy `NotionPagePreference` type or repository.

- [ ] **Step 1: Write cleanup-order tests**

Update the reset test to require:

```java
var order = inOrder(templateRepository, databaseRepository, favoriteRepository, importantRepository);
order.verify(templateRepository).deleteAllByWorkspaceIdInBulk(7L);
order.verify(databaseRepository).deleteAllByWorkspaceIdInBulk(7L);
order.verify(favoriteRepository).deleteAllByWorkspaceIdInBulk(7L);
order.verify(importantRepository).deleteAllByWorkspaceIdInBulk(7L);
```

Update `UserDataEraserTest` to verify `favoriteRepository.deleteAllByUserId(USER_ID)` occurs before
`memberRepository.deleteAllByUserId(USER_ID)` and `userRepository.deleteById(USER_ID)`.

- [ ] **Step 2: Implement Workspace and user cleanup**

Replace the legacy page repository in `NotionWorkspaceResourceResetService` with both new repositories and delete personal rows before shared rows. Inject `NotionPageFavoriteRepository` into `UserDataEraser` and delete the withdrawing user's favorites before membership deletion.

- [ ] **Step 3: Remove the legacy Java persistence model**

Delete the old entity, repository, and domain test. Run:

```powershell
rg -n "NotionPagePreference|NotionPagePreferenceRepository" backend/src/main backend/src/test
```

Expected: only `NotionPagePreferenceRequest` references remain; no legacy entity/repository imports remain.

- [ ] **Step 4: Run cleanup checks**

```powershell
.\gradlew.bat compileJava --console=plain
.\gradlew.bat test --tests '*NotionWorkspaceResourceResetServiceTest' --tests '*UserDataEraserTest' --console=plain
```

Expected: `compileJava` passes, with the known Jira test-compilation caveat applied to the selected tests.

- [ ] **Step 5: Commit lifecycle cleanup**

```powershell
git add -- backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionWorkspaceResourceResetService.java backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionWorkspaceResourceResetServiceTest.java backend/src/main/java/com/sixmen/backend/user/service/UserDataEraser.java backend/src/test/java/com/sixmen/backend/user/service/UserDataEraserTest.java backend/src/main/java/com/sixmen/backend/integration/notion/page/domain/NotionPagePreference.java backend/src/main/java/com/sixmen/backend/integration/notion/page/repository/NotionPagePreferenceRepository.java backend/src/test/java/com/sixmen/backend/integration/notion/page/domain/NotionPagePreferenceTest.java
git commit -m "fix: Notion 개인 즐겨찾기 삭제 수명 주기 반영"
```

### Task 4: 기존 공용 preference 데이터 전환 스크립트 제공

**Files:**
- Create: `backend/db/manual/2026-08-05-migrate-notion-member-preferences.sql`

**Interfaces:**
- Consumes: legacy `notion_page_preferences` and `workspace_members`.
- Produces: Task 1 schema-compatible `notion_important_pages` and `notion_page_favorites` rows; preserves the legacy table for rollback inspection.

- [ ] **Step 1: Write the transactional preflight and schema creation**

Start with `BEGIN;` and a PostgreSQL `DO $preflight$` block that rejects execution unless:

```sql
to_regclass(format('%I.%I', current_schema(), 'notion_page_preferences')) IS NOT NULL
AND to_regclass(format('%I.%I', current_schema(), 'workspace_members')) IS NOT NULL
```

Verify legacy columns `workspace_id`, `page_id`, `title`, `url`, `icon`, `last_edited_time`, `favorite`, and `important`, plus `workspace_members.workspace_id` and `workspace_members.user_id`. Then create both target tables with the exact lengths from Task 1, named unique constraints, and favorite lookup index. Use `CREATE TABLE IF NOT EXISTS` and `CREATE INDEX IF NOT EXISTS`.

- [ ] **Step 2: Add idempotent data copy statements**

```sql
INSERT INTO notion_important_pages
    (workspace_id, page_id, title, url, icon, last_edited_time)
SELECT workspace_id, page_id, title, url, icon, last_edited_time
FROM notion_page_preferences
WHERE important = TRUE
ON CONFLICT (workspace_id, page_id) DO NOTHING;
```

```sql
INSERT INTO notion_page_favorites
    (workspace_id, user_id, page_id, title, url, icon, last_edited_time)
SELECT preference.workspace_id, member.user_id, preference.page_id,
       preference.title, preference.url, preference.icon, preference.last_edited_time
FROM notion_page_preferences preference
JOIN workspace_members member ON member.workspace_id = preference.workspace_id
WHERE preference.favorite = TRUE
ON CONFLICT (workspace_id, user_id, page_id) DO NOTHING;
```

- [ ] **Step 3: Add post-copy completeness assertions**

Use a second `DO $verify$` block. Raise an exception if any legacy `important=true` source lacks a matching important target, or if any `(legacy favorite × current member)` tuple lacks a matching favorite target. Finish with `COMMIT;`. Do not drop or mutate the legacy table in this expand/migrate script.

- [ ] **Step 4: Validate in a disposable PostgreSQL database**

Seed one Workspace with two members and one legacy page having both flags. Run the script twice:

```powershell
psql -v ON_ERROR_STOP=1 -f backend/db/manual/2026-08-05-migrate-notion-member-preferences.sql
psql -v ON_ERROR_STOP=1 -f backend/db/manual/2026-08-05-migrate-notion-member-preferences.sql
```

Verify exactly one important row and two favorite rows. To exercise the failure guard, begin a transaction, delete one
copied favorite, execute only the script's final `DO $verify$` block, and confirm PostgreSQL raises the expected
exception; rollback that transaction afterward. Running the full script would restore the missing row before the
verification block and therefore is not the failure-path check.

- [ ] **Step 5: Commit the migration script**

```powershell
git add -- backend/db/manual/2026-08-05-migrate-notion-member-preferences.sql
git commit -m "chore: Notion 공용 즐겨찾기 개인화 전환 스크립트 추가"
```

### Task 5: 템플릿 mutation을 모든 멤버에게 허용

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/template/service/NotionTemplateSettingService.java:44-50`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/template/service/NotionTemplateSettingServiceTest.java`

**Interfaces:**
- Consumes: existing `WorkspaceAuthorizationService.requireMember(Long userId, Long workspaceId)`.
- Produces: unchanged template GET/PUT routes and DTOs with member-authorized update.

- [ ] **Step 1: Change the service test expectation first**

Rename the OWNER update test to member terminology and assert:

```java
NotionTemplateSettingResponse response = service.update(MEMBER_ID, WORKSPACE_ID, request);

verify(authorizationService).requireMember(MEMBER_ID, WORKSPACE_ID);
verify(authorizationService, never()).requireOwner(any(), any());
assertThat(response.title()).isEqualTo("회의 템플릿");
```

Keep the ACTIVE Database mapping requirement and conflict behavior unchanged.

- [ ] **Step 2: Replace only the authorization gate**

In `NotionTemplateSettingService.update`, replace `requireOwner` with `requireMember`. Do not change list, repository, mapping lock, DTO, or controller behavior.

- [ ] **Step 3: Run template checks**

```powershell
.\gradlew.bat compileJava --console=plain
.\gradlew.bat test --tests '*NotionTemplateSettingServiceTest' --tests '*NotionTemplateSettingControllerTest' --console=plain
```

Expected: main compilation passes; selected tests pass after the known Jira baseline compile error is repaired upstream.

- [ ] **Step 4: Commit template authorization**

```powershell
git add -- backend/src/main/java/com/sixmen/backend/integration/notion/template/service/NotionTemplateSettingService.java backend/src/test/java/com/sixmen/backend/integration/notion/template/service/NotionTemplateSettingServiceTest.java
git commit -m "fix: Notion 템플릿 수정을 모든 멤버에게 허용"
```

### Task 6: ERD·권한·API·프론트 handoff 문서 동기화와 최종 검증

**Files:**
- Modify: `backend/docs/ERD.md`
- Modify: `backend/docs/flows/notion-integration.md`
- Modify: `backend/docs/handoffs/2026-08-05-notion-member-preferences-frontend.md`

**Interfaces:**
- Consumes: Tasks 1–5 final schema, authorization, and API semantics.
- Produces: backend documentation matching the shipped code and a self-contained frontend implementation contract.

- [ ] **Step 1: Update the ERD**

Replace `notion_page_preferences` with `notion_important_pages` and `notion_page_favorites`. Document both unique keys, the favorite `(workspace_id, user_id)` index, snapshot columns, and ownership meanings. State that the migration script preserves the legacy table until the separate contract step.

- [ ] **Step 2: Update the backend Notion flow**

In the endpoint permission table, change page preference PUT and template PUT from OWNER to MEMBER. Rewrite the page classification section so important is shared, favorite is principal-scoped, and request XOR validation is explicit. Add the connection-reset deletion order: templates → Database mappings → personal favorites → important pages.

- [ ] **Step 3: Verify the in-code OpenAPI contract without changing response fields**

Review the Task 2 Controller `@Operation` and request DTO validation message. Confirm they document `400` for
both/neither fields and define response meanings:

```text
favorite: 현재 인증 사용자의 개인 즐겨찾기 여부
important: Workspace 공용 중요문서 여부
```

Keep all response fields and category names unchanged.

- [ ] **Step 4: Synchronize the frontend handoff document**

Review `backend/docs/handoffs/2026-08-05-notion-member-preferences-frontend.md` against the implemented Controller,
DTO, and service behavior. Keep these exact sections synchronized:

- 변경 요약: template/important/favorite 권한과 데이터 범위.
- preference PUT: unchanged route, exactly-one-field request examples, both/neither `400`, unchanged response example.
- registered GET: unchanged route and seven-field array response; `FAVORITE`, `IMPORTANT`, `ALL` semantics.
- 프론트 반영 체크리스트: exclusive TypeScript union, selected-field-only bodies, MEMBER UI visibility, unchanged OAuth/Database OWNER controls.
- 배포 주의: current frontend's two-field body is incompatible; coordinate the release in one maintenance window and run mutation smoke tests after both deployments.

- [ ] **Step 5: Run final repository checks**

Backend:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.11.10-hotspot'
.\gradlew.bat compileJava --console=plain
.\gradlew.bat test --tests 'com.sixmen.backend.integration.notion.page.*' --tests '*NotionTemplateSettingServiceTest' --tests '*NotionWorkspaceResourceResetServiceTest' --tests '*UserDataEraserTest' --console=plain
```

Repository:

```powershell
git diff --check
git status --short
```

Expected: production compilation passes. If the unchanged Jira test still blocks `compileTestJava`, attach the exact baseline error and do not claim backend tests passed; rerun the full selected backend suite as soon as the upstream fixture is corrected. Confirm `git diff --name-only` contains no `frontend/` path.

- [ ] **Step 6: Commit documentation**

```powershell
git add -- backend/docs/ERD.md backend/docs/flows/notion-integration.md backend/docs/handoffs/2026-08-05-notion-member-preferences-frontend.md
git commit -m "docs: Notion 멤버 권한과 개인 즐겨찾기 계약 동기화"
```

- [ ] **Step 7: Review the completed branch against the design**

Compare the final diff with `backend/docs/superpowers/specs/2026-08-05-notion-member-preferences-design.md`. Confirm every response field remains stable, no non-Notion OWNER gate changed, migration retains the legacy table, no `frontend/` file changed, and the working tree contains no generated artifacts or unrelated files.
