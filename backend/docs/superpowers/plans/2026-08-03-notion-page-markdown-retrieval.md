# Notion Page Markdown Retrieval Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 워크스페이스 멤버가 Notion 페이지 ID로 본문을 조회하면 Notion Markdown API가 반환한 `markdown` 문자열만 변경 없이 반환한다.

**Architecture:** 기존 `NotionWorkspacePageController`와 `NotionWorkspacePageService`에 읽기 경로를 추가한다. Provider 호출은 `NotionApiClient`와 `RestClientNotionApiClient`에 추가하고, `NotionApiService.executeWithRecovery`를 재사용해 기존 401 갱신 및 429 재시도 정책을 유지한다.

**Tech Stack:** Java 21, Spring Boot, Spring RestClient, Jackson, JUnit 5, AssertJ, Mockito, MockRestServiceServer, MockMvc, Gradle

## Global Constraints

- 공개 경로는 `GET /api/workspaces/{workspaceId}/integrations/notion/pages/{pageId}/markdown`이다.
- Provider 경로는 `GET /v1/pages/{pageId}/markdown`이다.
- `Notion-Version`은 기존 설정값 `2026-03-11`을 사용한다.
- `include_transcript` query parameter를 보내지 않아 Provider 기본값 `false`를 사용한다.
- 정상 token에서는 Markdown Provider API를 한 번만 호출한다.
- 첫 `401`은 기존 token 갱신 후 한 번만 재시도한다. 기존 429 1회 대기 정책도 유지한다.
- 공개 성공 응답의 data에는 `markdown`만 포함한다.
- Markdown 문자열은 trim, 치환, 조합 또는 escape 후처리 없이 그대로 전달한다.
- `truncated`, `unknown_block_ids`, `developer_survey`, `request_id`를 공개하지 않고 추가 조회도 하지 않는다.
- access token, Provider 오류 본문, 페이지 Markdown을 오류 응답이나 로그에 포함하지 않는다.
- 현재 브랜치의 기존 페이지 모듈을 확장하며 별도 중복 Controller나 Service를 만들지 않는다.

---

## File Map

- Modify `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionApiClient.java`: Markdown 조회 Provider 계약 추가.
- Modify `backend/src/main/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClient.java`: Markdown endpoint URI, HTTP 호출, 응답 매핑 추가.
- Modify `backend/src/test/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClientTest.java`: Provider 요청과 원문 보존 계약 검증.
- Modify `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionApiService.java`: 공통 recovery 경계를 사용하는 Markdown 조회 추가.
- Modify `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionApiServiceTest.java`: 정상 1회 및 401 복구 계약 검증.
- Create `backend/src/main/java/com/sixmen/backend/integration/notion/page/dto/NotionPageMarkdownResponse.java`: 공개 `markdown` 단일 필드 DTO.
- Modify `backend/src/main/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageService.java`: 멤버 권한 검사와 API 위임 추가.
- Modify `backend/src/test/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageServiceTest.java`: 권한 선검사 및 원문 반환 검증.
- Modify `backend/src/main/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageController.java`: 공개 GET endpoint 추가.
- Modify `backend/src/test/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageControllerTest.java`: JWT 공개 응답 계약 검증.

---

### Task 1: Notion Markdown Provider Client

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionApiClient.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClient.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClientTest.java`

**Interfaces:**
- Consumes: 기존 `RestClient`, `NotionApiProperties.baseUri()`, `NotionOAuthProperties.apiVersion()`.
- Produces: `String NotionApiClient.retrievePageMarkdown(String accessToken, String pageId)`.

- [ ] **Step 1: Provider 요청과 Markdown 원문 보존 실패 테스트 작성**

`RestClientNotionApiClientTest`에 endpoint 상수와 테스트를 추가한다.

```java
private static final URI PAGE_MARKDOWN_URI =
        URI.create("https://api.notion.com/v1/pages/page-id/markdown");

@Test
void retrievePageMarkdown_sendsSingleGetAndPreservesRawMarkdown() {
    String markdown = "\n# Agenda\n\n<page url=\"https://notion.so/child\">Child</page>  \n";
    server.expect(once(), requestTo(PAGE_MARKDOWN_URI))
            .andExpect(method(HttpMethod.GET))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + ACCESS_TOKEN))
            .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE))
            .andExpect(header("Notion-Version", "2026-03-11"))
            .andRespond(withSuccess("""
                    {"object":"page_markdown","id":"page-id",
                     "markdown":"\\n# Agenda\\n\\n<page url=\\"https://notion.so/child\\">Child</page>  \\n",
                     "truncated":true,"unknown_block_ids":["unknown-id"],
                     "developer_survey":"https://example.com/survey","request_id":"req-secret"}
                    """, MediaType.APPLICATION_JSON));

    assertThat(client.retrievePageMarkdown(ACCESS_TOKEN, "page-id")).isEqualTo(markdown);
    server.verify();
}

@Test
void retrievePageMarkdown_rejectsMissingMarkdown() {
    server.expect(requestTo(PAGE_MARKDOWN_URI))
            .andRespond(withSuccess("{\"object\":\"page_markdown\",\"id\":\"page-id\"}",
                    MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> client.retrievePageMarkdown(ACCESS_TOKEN, "page-id"))
            .isInstanceOfSatisfying(NotionApiException.class, exception ->
                    assertThat(exception.failure()).isEqualTo(NotionApiFailure.INVALID_RESPONSE));
    server.verify();
}
```

- [ ] **Step 2: Client 테스트를 실행해 계약 부재로 실패하는지 확인**

Run:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.11.10-hotspot'
.\gradlew.bat test --tests '*RestClientNotionApiClientTest' --console=plain
```

Expected: `retrievePageMarkdown` 메서드가 없어 컴파일 실패.

- [ ] **Step 3: Client 계약과 최소 구현 추가**

`NotionApiClient`에 다음 메서드를 추가한다.

```java
/** Notion이 렌더링한 enhanced Markdown 문자열을 변경 없이 조회한다. */
String retrievePageMarkdown(String accessToken, String pageId);
```

`RestClientNotionApiClient`에 다음 구현과 private DTO/URI 메서드를 추가한다. 빈 Markdown은 유효한 빈 페이지이므로 `isBlank()` 검증을 하지 않고 null만 거부한다.

```java
@Override
public String retrievePageMarkdown(String accessToken, String pageId) {
    requireNonBlank(accessToken, "accessToken");
    requireNonBlank(pageId, "pageId");
    try {
        PageMarkdownResponse response = restClient.get()
                .uri(pageMarkdownUri(pageId))
                .headers(headers -> applyHeaders(headers, accessToken))
                .retrieve()
                .onStatus(status -> status.value() >= 300, (request, providerResponse) -> {
                    throw failureFor(providerResponse.getStatusCode().value(), providerResponse.getHeaders());
                })
                .body(PageMarkdownResponse.class);
        return Objects.requireNonNull(
                Objects.requireNonNull(response, "response").markdown(),
                "response.markdown");
    } catch (NotionApiException exception) {
        throw exception;
    } catch (ResourceAccessException exception) {
        throw new NotionApiException(NotionApiFailure.NETWORK_ERROR, exception);
    } catch (RestClientException | IllegalArgumentException | NullPointerException exception) {
        throw new NotionApiException(NotionApiFailure.INVALID_RESPONSE, exception);
    }
}

private URI pageMarkdownUri(String pageId) {
    return UriComponentsBuilder.fromUri(apiProperties.baseUri())
            .pathSegment("v1", "pages", pageId, "markdown")
            .build()
            .toUri();
}

private record PageMarkdownResponse(String markdown) {
}
```

- [ ] **Step 4: Client 테스트 통과 확인**

Run: `.\gradlew.bat test --tests '*RestClientNotionApiClientTest' --console=plain`

Expected: PASS. Mock server의 `once()` 검증으로 정상 요청이 한 번뿐임을 확인.

- [ ] **Step 5: Client 변경 커밋**

```powershell
git add backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionApiClient.java backend/src/main/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClient.java backend/src/test/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClientTest.java
git commit -m "feat: [S15P11A502-174] retrieve Notion page markdown"
```

---

### Task 2: Recovery와 Workspace 멤버 경계

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionApiService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageService.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/page/dto/NotionPageMarkdownResponse.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionApiServiceTest.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageServiceTest.java`

**Interfaces:**
- Consumes: Task 1의 `NotionApiClient.retrievePageMarkdown(String, String)`.
- Produces: `String NotionApiService.retrievePageMarkdown(Long serviceWorkspaceId, String pageId)`.
- Produces: `NotionPageMarkdownResponse NotionWorkspacePageService.retrieveMarkdown(Long userId, Long workspaceId, String pageId)`.
- Produces: `record NotionPageMarkdownResponse(String markdown)`.

- [ ] **Step 1: Service recovery와 권한 선검사 실패 테스트 작성**

`NotionApiServiceTest`에 다음 테스트를 추가한다.

```java
@Test
void retrievePageMarkdown_usesWorkspaceTokenAndPreservesMarkdown() {
    String markdown = "\n# Raw\n  ";
    when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT);
    when(apiClient.retrievePageMarkdown("first-access-token", "page-id")).thenReturn(markdown);

    assertThat(service.retrievePageMarkdown(SERVICE_USER_ID, "page-id")).isEqualTo(markdown);

    verify(apiClient, times(1)).retrievePageMarkdown("first-access-token", "page-id");
    verifyNoInteractions(tokenRefreshService);
}

@Test
void retrievePageMarkdown_retriesOnceWithLatestTokenAfter401() {
    when(accessTokenService.load(SERVICE_USER_ID)).thenReturn(FIRST_SNAPSHOT, LATEST_SNAPSHOT);
    when(apiClient.retrievePageMarkdown("first-access-token", "page-id"))
            .thenThrow(new NotionApiException(NotionApiFailure.UNAUTHORIZED));
    when(tokenRefreshService.refreshIfUnchanged(SERVICE_USER_ID, "first-access-ciphertext"))
            .thenReturn(NotionTokenRefreshOutcome.REFRESHED);
    when(apiClient.retrievePageMarkdown("latest-access-token", "page-id")).thenReturn("# latest");

    assertThat(service.retrievePageMarkdown(SERVICE_USER_ID, "page-id")).isEqualTo("# latest");

    verify(apiClient).retrievePageMarkdown("first-access-token", "page-id");
    verify(apiClient).retrievePageMarkdown("latest-access-token", "page-id");
}
```

`NotionWorkspacePageServiceTest`에 다음 테스트를 추가한다.

```java
@Test
void retrieveMarkdown_memberAuthorizationPrecedesProviderLookupAndPreservesMarkdown() {
    String markdown = "\n# Raw\n  ";
    when(notionApiService.retrievePageMarkdown(WORKSPACE_ID, PAGE_ID)).thenReturn(markdown);

    NotionPageMarkdownResponse response = service.retrieveMarkdown(MEMBER_ID, WORKSPACE_ID, PAGE_ID);

    assertThat(response).isEqualTo(new NotionPageMarkdownResponse(markdown));
    InOrder order = inOrder(authorizationService, notionApiService);
    order.verify(authorizationService).requireMember(MEMBER_ID, WORKSPACE_ID);
    order.verify(notionApiService).retrievePageMarkdown(WORKSPACE_ID, PAGE_ID);
}
```

- [ ] **Step 2: Service 테스트를 실행해 새 계약 부재로 실패하는지 확인**

Run:

```powershell
.\gradlew.bat test --tests '*NotionApiServiceTest' --tests '*NotionWorkspacePageServiceTest' --console=plain
```

Expected: 새 메서드와 `NotionPageMarkdownResponse`가 없어 컴파일 실패.

- [ ] **Step 3: 공통 recovery 위임과 workspace service 구현**

`NotionApiService`에 기존 private `executeWithRecovery`를 호출하는 메서드를 추가한다.

```java
/** 페이지 Markdown 조회에도 공통 401·429 제한 복구 정책을 적용한다. */
public String retrievePageMarkdown(Long serviceWorkspaceId, String pageId) {
    return executeWithRecovery(
            serviceWorkspaceId,
            accessToken -> apiClient.retrievePageMarkdown(accessToken, pageId));
}
```

공개 DTO를 생성한다. 빈 문자열은 유효하므로 validation을 추가하지 않는다.

```java
package com.sixmen.backend.integration.notion.page.dto;

public record NotionPageMarkdownResponse(String markdown) {
}
```

`NotionWorkspacePageService`에 다음 메서드를 추가한다.

```java
/** 멤버 권한을 검증한 뒤 Notion이 반환한 Markdown을 변경 없이 전달한다. */
public NotionPageMarkdownResponse retrieveMarkdown(Long userId, Long workspaceId, String pageId) {
    authorizationService.requireMember(userId, workspaceId);
    return new NotionPageMarkdownResponse(
            notionApiService.retrievePageMarkdown(workspaceId, pageId));
}
```

- [ ] **Step 4: Service 테스트 통과 확인**

Run: `.\gradlew.bat test --tests '*NotionApiServiceTest' --tests '*NotionWorkspacePageServiceTest' --console=plain`

Expected: PASS. 정상 token은 Client 1회, 첫 401만 기존 recovery 경로로 재시도.

- [ ] **Step 5: Service 변경 커밋**

```powershell
git add backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionApiService.java backend/src/main/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageService.java backend/src/main/java/com/sixmen/backend/integration/notion/page/dto/NotionPageMarkdownResponse.java backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionApiServiceTest.java backend/src/test/java/com/sixmen/backend/integration/notion/page/service/NotionWorkspacePageServiceTest.java
git commit -m "feat: [S15P11A502-174] expose workspace page markdown service"
```

---

### Task 3: 공개 HTTP Endpoint와 회귀 검증

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageController.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageControllerTest.java`
- Modify: `backend/docs/superpowers/specs/2026-08-03-notion-page-markdown-retrieval-design.md`

**Interfaces:**
- Consumes: Task 2의 `NotionWorkspacePageService.retrieveMarkdown(Long, Long, String)`.
- Produces: `GET /api/workspaces/{workspaceId}/integrations/notion/pages/{pageId}/markdown`와 `ApiResponse<NotionPageMarkdownResponse>`.

- [ ] **Step 1: 공개 응답 계약 실패 테스트 작성**

`NotionWorkspacePageControllerTest`에 다음 테스트를 추가한다.

```java
@Test
void retrieveMarkdown_returnsOnlyRawMarkdownInData() throws Exception {
    String markdown = "\n# Agenda\n\n<unknown url=\"https://notion.so/x\"/>  \n";
    when(workspacePageService.retrieveMarkdown(userId, 7L, "page-id"))
            .thenReturn(new NotionPageMarkdownResponse(markdown));

    mockMvc.perform(get("/api/workspaces/7/integrations/notion/pages/page-id/markdown")
                    .header(HttpHeaders.AUTHORIZATION, bearer()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.markdown").value(markdown))
            .andExpect(jsonPath("$.data.truncated").doesNotExist())
            .andExpect(jsonPath("$.data.unknownBlockIds").doesNotExist())
            .andExpect(jsonPath("$.data.requestId").doesNotExist());

    verify(workspacePageService).retrieveMarkdown(userId, 7L, "page-id");
}

@Test
void retrieveMarkdown_withoutJwtReturnsUnauthorized() throws Exception {
    mockMvc.perform(get("/api/workspaces/7/integrations/notion/pages/page-id/markdown"))
            .andExpect(status().isUnauthorized());

    verifyNoInteractions(workspacePageService);
}
```

- [ ] **Step 2: Controller 테스트를 실행해 route 부재로 실패하는지 확인**

Run: `.\gradlew.bat test --tests '*NotionWorkspacePageControllerTest' --console=plain`

Expected: Markdown route가 없어 404 또는 새 메서드 부재로 컴파일 실패.

- [ ] **Step 3: 기존 Page Controller에 GET endpoint 추가**

`NotionWorkspacePageController`에 DTO import와 다음 메서드를 추가한다.

```java
/** Notion이 렌더링한 페이지 Markdown을 후처리 없이 반환한다. */
@GetMapping("/{pageId}/markdown")
public ApiResponse<NotionPageMarkdownResponse> retrieveMarkdown(
        @AuthenticationPrincipal Long userId,
        @PathVariable Long workspaceId,
        @PathVariable String pageId) {
    return ApiResponse.success(workspacePageService.retrieveMarkdown(userId, workspaceId, pageId));
}
```

- [ ] **Step 4: Controller와 전체 Notion 테스트 통과 확인**

Run:

```powershell
.\gradlew.bat test --tests '*NotionWorkspacePageControllerTest' --console=plain
.\gradlew.bat test --tests 'com.sixmen.backend.integration.notion.*' --console=plain --rerun-tasks
```

Expected: PASS.

- [ ] **Step 5: 전체 백엔드와 정적 변경 검증**

Run:

```powershell
.\gradlew.bat test --console=plain --rerun-tasks
git diff --check
rg -n "secret-access-token|req-secret|developer_survey|unknown_block_ids" backend/src/main
```

Expected: `BUILD SUCCESSFUL`, `git diff --check` 출력 없음, production code에 테스트 fixture나 Provider 메타데이터 노출 없음.

- [ ] **Step 6: 명세 구현 구조 보정과 HTTP 변경 커밋**

명세가 최신 develop의 기존 `NotionWorkspacePageController`와 `NotionWorkspacePageService` 확장을 가리키는지 확인한 뒤 커밋한다.

```powershell
git add backend/src/main/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageController.java backend/src/test/java/com/sixmen/backend/integration/notion/page/controller/NotionWorkspacePageControllerTest.java backend/docs/superpowers/specs/2026-08-03-notion-page-markdown-retrieval-design.md
git commit -m "feat: [S15P11A502-174] add page markdown endpoint"
```

## Done Criteria

- 공개 endpoint가 인증된 workspace 멤버에게 Markdown 단일 필드를 반환한다.
- 정상 token에서 Provider Markdown endpoint가 한 번만 호출된다.
- Notion Markdown 문자열은 시작·끝 공백과 확장 태그를 포함해 그대로 보존된다.
- Provider 메타데이터와 token이 공개 응답에 포함되지 않는다.
- 첫 401 및 429에 대한 기존 제한 recovery 정책이 유지된다.
- 새 단위·통합 테스트, 전체 Notion 테스트, 전체 backend 테스트가 통과한다.
