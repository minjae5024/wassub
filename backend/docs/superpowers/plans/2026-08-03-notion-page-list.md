# Notion Page List Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 요청 파라미터 없이 접근 가능한 일반 Notion 페이지를 최근 수정 순으로 최대 20개 반환하고 21번째 존재 여부를 `truncated`로 알린다.

**Architecture:** RestClient 경계가 Notion Search 응답의 parent를 읽어 Database/Data Source 행 Page를 제거하고 provider cursor를 보존한다. Workspace 페이지 서비스는 이 cursor를 내부 순회하며 중복 없는 일반 Page를 최대 21개 수집하고, 기존 preference를 병합한 최대 20개와 `truncated`를 반환한다.

**Tech Stack:** Java 21, Spring Boot, Spring MVC, Spring RestClient, JUnit 5, AssertJ, Mockito, MockMvc

## Global Constraints

- 공개 GET 경로는 `/api/workspaces/{workspaceId}/integrations/notion/pages`를 유지한다.
- 요청 query parameter와 body를 사용하지 않는다.
- 응답은 일반 Page 최대 20개와 `truncated`를 반환한다.
- `workspace`·`page_id` 부모 Page만 포함하고 `database_id`·`data_source_id` 부모 Page는 제외한다.
- 최근 수정 시각 내림차순을 provider 요청에 명시한다.
- 기존 MEMBER 권한과 favorite·important 병합을 유지한다.
- 링크 등록, Database 생성, `/pages/registered`, preference 변경 계약은 수정하지 않는다.

---

### Task 1: Notion Search Provider 계약

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionApiClient.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClient.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClientTest.java`

**Interfaces:**
- Produces: `NotionApiClient.searchPages(String accessToken, String startCursor, int pageSize): NotionPageSearchResult`
- Produces: Page filter와 `last_edited_time descending` sort를 포함하고 blank query를 전송하지 않는 provider 요청
- Produces: `workspace`·`page_id` parent만 포함한 `NotionPageSearchResult.pages()`와 원본 `nextCursor`

- [ ] **Step 1: provider 요청과 parent 필터 실패 테스트 작성**

`RestClientNotionApiClientTest`의 검색 테스트를 다음 계약으로 교체한다.

```java
server.expect(requestTo(URI.create("https://api.notion.com/v1/search")))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("""
                {
                  "filter":{"property":"object","value":"page"},
                  "sort":{"direction":"descending","timestamp":"last_edited_time"},
                  "page_size":100
                }
                """, true));

NotionPageSearchResult result = client.searchPages(ACCESS_TOKEN, null, 100);
assertThat(result.pages()).extracting(NotionPageSummary::id)
        .containsExactly("workspace-page", "child-page");
assertThat(result.nextCursor()).isEqualTo("cursor-2");
```

fixture에는 `parent.type`이 각각 `workspace`, `page_id`, `database_id`, `data_source_id`인 Page를 넣고 뒤의 두 Page가 제외되는지 검증한다. cursor 요청 테스트는 `start_cursor`만 추가되고 query는 여전히 없는지 검증한다.

- [ ] **Step 2: client 테스트 실패 확인**

Run:

```powershell
.\gradlew.bat test --tests '*RestClientNotionApiClientTest' --console=plain
```

Expected: 기존 `searchPages(accessToken, query, cursor, pageSize)` signature와 parent 미매핑 때문에 컴파일 또는 assertion 실패.

- [ ] **Step 3: 최소 provider 구현**

`NotionApiClient` signature를 단순화한다.

```java
NotionPageSearchResult searchPages(String accessToken, String startCursor, int pageSize);
```

`RestClientNotionApiClient` 요청 DTO에 sort와 parent를 추가한다.

```java
private record PageSort(String direction, String timestamp) {}

private record PageSearchRequest(
        PageFilter filter,
        PageSort sort,
        @JsonProperty("start_cursor") @JsonInclude(JsonInclude.Include.NON_NULL) String startCursor,
        @JsonProperty("page_size") int pageSize) {}

private record ParentResponse(
        String type,
        @JsonProperty("page_id") String pageId,
        @JsonProperty("database_id") String databaseId,
        @JsonProperty("data_source_id") String dataSourceId) {}
```

요청은 `new PageSort("descending", "last_edited_time")`를 사용한다. 응답 변환에서는 다음 predicate를 만족하는 Page만 `NotionPageSummary`로 바꾼다.

```java
private boolean isGeneralPage(PageResponse page) {
    return page.parent() != null
            && ("workspace".equals(page.parent().type())
            || "page_id".equals(page.parent().type()));
}
```

- [ ] **Step 4: client 테스트 통과 확인**

Run:

```powershell
.\gradlew.bat test --tests '*RestClientNotionApiClientTest' --console=plain
```

Expected: PASS.

- [ ] **Step 5: provider 계약 커밋**

```powershell
git add -- backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionApiClient.java backend/src/main/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClient.java backend/src/test/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClientTest.java
git commit -m "fix: Notion 일반 페이지 검색 계약 보완"
```

---

### Task 2: 내부 pagination과 truncated 집계

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionApiService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/page/dto/NotionPageSearchResponse.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageService.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionApiServiceTest.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageServiceTest.java`

**Interfaces:**
- Consumes: `NotionApiClient.searchPages(String, String, int)`
- Produces: `NotionApiService.searchPages(Long workspaceId, String cursor, int pageSize)`
- Produces: `NotionWorkspacePageService.search(Long userId, Long workspaceId): NotionPageSearchResponse`
- Produces: `NotionPageSearchResponse(List<NotionPageResponse> pages, boolean truncated)`

- [ ] **Step 1: token 복구 signature 실패 테스트 작성**

`NotionApiServiceTest`에서 새 signature가 최초 token과 refresh 후 token에 동일 cursor를 전달하는지 검증한다.

```java
when(apiClient.searchPages("first-access-token", "cursor-1", 100))
        .thenThrow(new NotionApiException(NotionApiFailure.UNAUTHORIZED));
when(apiClient.searchPages("latest-access-token", "cursor-1", 100)).thenReturn(expected);

assertThat(service.searchPages(SERVICE_WORKSPACE_ID, "cursor-1", 100)).isSameAs(expected);
verify(apiClient).searchPages("first-access-token", "cursor-1", 100);
verify(apiClient).searchPages("latest-access-token", "cursor-1", 100);
```

- [ ] **Step 2: 목록 집계 실패 테스트 작성**

`NotionWorkspacePageServiceTest`에 다음 독립 사례를 추가한다.

```java
when(notionApiService.searchPages(WORKSPACE_ID, null, 100))
        .thenReturn(new NotionPageSearchResult(firstPage, "cursor-2"));
when(notionApiService.searchPages(WORKSPACE_ID, "cursor-2", 100))
        .thenReturn(new NotionPageSearchResult(secondPage, null));

NotionPageSearchResponse response = service.search(USER_ID, WORKSPACE_ID);

assertThat(response.pages()).hasSize(20);
assertThat(response.truncated()).isTrue();
```

fixture는 첫 결과와 둘째 결과를 합쳐 중복 제거 후 일반 Page 21개가 되도록 구성한다. 별도 테스트에서 정확히 20개와 cursor 종료 시 `truncated=false`, 중복 ID 제거, 20개에 포함된 ID만 preference repository에 전달되는지 검증한다.

- [ ] **Step 3: service 테스트 실패 확인**

Run:

```powershell
.\gradlew.bat test --tests '*NotionApiServiceTest' --tests '*NotionWorkspacePageServiceTest' --console=plain
```

Expected: 이전 query/cursor 공개 signature와 `nextCursor` 응답 때문에 컴파일 실패.

- [ ] **Step 4: token 복구 경계와 목록 집계 구현**

`NotionApiService` signature를 변경한다.

```java
public NotionPageSearchResult searchPages(Long serviceWorkspaceId, String cursor, int pageSize) {
    return executeWithRecovery(serviceWorkspaceId,
            accessToken -> apiClient.searchPages(accessToken, cursor, pageSize));
}
```

응답 DTO를 변경한다.

```java
public record NotionPageSearchResponse(List<NotionPageResponse> pages, boolean truncated) {
    public NotionPageSearchResponse {
        pages = List.copyOf(pages);
    }
}
```

`NotionWorkspacePageService`는 상수 `PROVIDER_PAGE_SIZE=100`, `RESULT_LIMIT=20`, `LOOKAHEAD_LIMIT=21`을 두고 `LinkedHashMap<String, NotionPageSummary>`에 provider 순서대로 수집한다. 21개에 도달하거나 `nextCursor == null`일 때 반복을 끝내고 처음 20개에 대해서만 preference를 조회·병합한다.

```java
public NotionPageSearchResponse search(Long userId, Long workspaceId) {
    authorizationService.requireMember(userId, workspaceId);
    LinkedHashMap<String, NotionPageSummary> pages = collectPages(workspaceId);
    boolean truncated = pages.size() > RESULT_LIMIT;
    List<NotionPageSummary> visible = pages.values().stream().limit(RESULT_LIMIT).toList();
    return new NotionPageSearchResponse(mergePreferences(workspaceId, visible), truncated);
}
```

cursor가 반복되는 잘못된 provider 응답으로 무한 루프가 생기지 않도록 이미 사용한 cursor를 `HashSet`으로 추적하고 같은 cursor가 다시 나오면 `IllegalStateException`을 던진다.

- [ ] **Step 5: service 테스트 통과 확인**

Run:

```powershell
.\gradlew.bat test --tests '*NotionApiServiceTest' --tests '*NotionWorkspacePageServiceTest' --console=plain
```

Expected: PASS.

- [ ] **Step 6: service 계약 커밋**

```powershell
git add -- backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionApiService.java backend/src/main/java/com/sixmen/backend/integration/notion/page/dto/NotionPageSearchResponse.java backend/src/main/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageService.java backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionApiServiceTest.java backend/src/test/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageServiceTest.java
git commit -m "fix: Notion 페이지 목록을 최대 20개로 집계"
```

---

### Task 3: HTTP 계약과 운영 문서

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageController.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageControllerTest.java`
- Modify: `backend/docs/flows/notion-integration.md`

**Interfaces:**
- Consumes: `NotionWorkspacePageService.search(Long, Long)`
- Produces: parameter 없는 `GET /api/workspaces/{workspaceId}/integrations/notion/pages`
- Produces: JSON `data.pages`와 `data.truncated`

- [ ] **Step 1: parameter 없는 MVC 실패 테스트 작성**

```java
when(workspacePageService.search(userId, 7L)).thenReturn(
        new NotionPageSearchResponse(List.of(page), true));

mockMvc.perform(get("/api/workspaces/7/integrations/notion/pages")
                .header(HttpHeaders.AUTHORIZATION, bearer()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.pages[0].pageId").value("page-id"))
        .andExpect(jsonPath("$.data.truncated").value(true))
        .andExpect(jsonPath("$.data.nextCursor").doesNotExist());

verify(workspacePageService).search(userId, 7L);
```

기존 query/cursor/pageSize 전달 검증은 제거한다.

- [ ] **Step 2: controller 테스트 실패 확인**

Run:

```powershell
.\gradlew.bat test --tests '*NotionWorkspacePageControllerTest' --console=plain
```

Expected: Controller가 이전 service signature를 호출해 컴파일 또는 verify 실패.

- [ ] **Step 3: Controller 최소 구현과 flow 갱신**

Controller method를 다음 형태로 단순화한다.

```java
@GetMapping
public ApiResponse<NotionPageSearchResponse> search(
        @AuthenticationPrincipal Long userId,
        @PathVariable Long workspaceId) {
    return ApiResponse.success(workspacePageService.search(userId, workspaceId));
}
```

`docs/flows/notion-integration.md`의 페이지 분류 절에 parameter 없는 조회, 일반 Page 최대 20개, 최근 수정 순, Database 행 제외, `truncated` 의미를 기록한다.

- [ ] **Step 4: 관련 테스트와 전체 Notion 도메인 테스트 실행**

Run:

```powershell
.\gradlew.bat test --tests 'com.sixmen.backend.integration.notion.*' --console=plain
```

Expected: PASS, 0 failures.

- [ ] **Step 5: diff와 계약 잔존 검사**

Run:

```powershell
git diff --check
rg -n "nextCursor|RequestParam.*query|RequestParam.*cursor|RequestParam.*pageSize" backend/src/main/java/com/sixmen/backend/integration/notion/page backend/src/test/java/com/sixmen/backend/integration/notion/page
```

Expected: `git diff --check` 성공. 공개 page Controller·DTO·테스트에 이전 cursor 계약이 남지 않음.

- [ ] **Step 6: 최종 구현 커밋**

```powershell
git add -- backend/src/main/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageController.java backend/src/test/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageControllerTest.java backend/docs/flows/notion-integration.md
git commit -m "fix: Notion 페이지 목록 API 단순화"
```

