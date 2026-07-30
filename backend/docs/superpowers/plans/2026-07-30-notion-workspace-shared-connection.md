# Workspace 단위 Notion 공동 연결 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 기존 GitLab 기반 Workspace의 OWNER가 Notion을 한 번 연결하고 OWNER와 MEMBER가 동일한 암호화 연결을 공동 사용하도록 사용자 단위 Notion 인증을 Workspace 단위로 전환한다.

**Architecture:** 별도 NotionTeam을 만들지 않고 `WorkspaceMember`를 인가 기준으로 사용한다. `NotionConnection`과 OAuth attempt, token 조회·갱신·해제를 모두 `workspaceId` 기준으로 바꾸며, OAuth 시작과 callback에서 OWNER를 검증하고 일반 연결 조회·진단은 MEMBER에게 허용한다.

**Tech Stack:** Java 21, Spring Boot, Spring Security, Spring Data JPA, H2/PostgreSQL, JUnit 5, AssertJ, Mockito, MockMvc

## Global Constraints

- `NotionTeam`, 이메일 초대, 초대 수락, `ADMIN` 역할을 만들지 않는다.
- 역할은 기존 `WorkspaceRole.OWNER`와 `WorkspaceRole.MEMBER`만 사용한다.
- OWNER만 Notion OAuth 시작·재연결·해제를 수행한다.
- OWNER와 MEMBER는 같은 Workspace 연결로 상태 조회·진단·Notion API를 사용한다.
- access/refresh token은 서버에서 AES-256-GCM 암호화 상태로만 저장하고 응답에 노출하지 않는다.
- OAuth callback에서도 attempt에 기록된 사용자가 여전히 OWNER인지 검증한다.
- 모든 production 변경은 실패하는 테스트를 먼저 확인한 뒤 최소 구현한다.

---

### Task 1: Workspace MEMBER/OWNER 인가 경계

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/workspace/service/WorkspaceAuthorizationService.java`
- Create: `backend/src/test/java/com/sixmen/backend/workspace/service/WorkspaceAuthorizationServiceTest.java`

**Interfaces:**
- Consumes: `WorkspaceMemberRepository.findByWorkspaceIdAndUserId(Long, Long)`, `WorkspaceRole`
- Produces: `WorkspaceMember requireMember(Long userId, Long workspaceId)`, `WorkspaceMember requireOwner(Long userId, Long workspaceId)`

- [ ] **Step 1: Write failing authorization tests**

```java
@Test
void requireMemberReturnsOwnerOrMember() {
    when(repository.findByWorkspaceIdAndUserId(10L, 7L)).thenReturn(Optional.of(member));
    assertThat(service.requireMember(7L, 10L)).isSameAs(member);
}

@Test
void requireOwnerRejectsMember() {
    when(repository.findByWorkspaceIdAndUserId(10L, 7L)).thenReturn(Optional.of(member));
    assertThatThrownBy(() -> service.requireOwner(7L, 10L))
            .isInstanceOf(BusinessException.class)
            .extracting("status").isEqualTo(HttpStatus.FORBIDDEN);
}

@Test
void requireMemberHidesWorkspaceFromNonMember() {
    when(repository.findByWorkspaceIdAndUserId(10L, 7L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.requireMember(7L, 10L))
            .isInstanceOf(BusinessException.class)
            .extracting("status").isEqualTo(HttpStatus.FORBIDDEN);
}
```

- [ ] **Step 2: Verify RED**

Run: `gradlew.bat test --tests '*WorkspaceAuthorizationServiceTest' --console=plain`

Expected: compilation failure because `WorkspaceAuthorizationService` does not exist.

- [ ] **Step 3: Implement the minimal authorization service**

```java
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkspaceAuthorizationService {
    private final WorkspaceMemberRepository memberRepository;

    public WorkspaceMember requireMember(Long userId, Long workspaceId) {
        return memberRepository.findByWorkspaceIdAndUserId(workspaceId, userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.FORBIDDEN,
                        "Workspace 멤버만 접근할 수 있습니다."));
    }

    public WorkspaceMember requireOwner(Long userId, Long workspaceId) {
        WorkspaceMember member = requireMember(userId, workspaceId);
        if (member.getRole() != WorkspaceRole.OWNER) {
            throw new BusinessException(HttpStatus.FORBIDDEN,
                    "Workspace OWNER만 관리할 수 있습니다.");
        }
        return member;
    }
}
```

- [ ] **Step 4: Verify GREEN**

Run: `gradlew.bat test --tests '*WorkspaceAuthorizationServiceTest' --console=plain`

Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/java/com/sixmen/backend/workspace/service/WorkspaceAuthorizationService.java backend/src/test/java/com/sixmen/backend/workspace/service/WorkspaceAuthorizationServiceTest.java
git commit -m "feat: [S15P11A502-132] Workspace 도구 권한 경계 추가"
```

### Task 2: NotionConnection을 Workspace에 귀속

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/domain/NotionConnection.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/repository/NotionConnectionRepository.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionAccessTokenService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionTokenRefreshService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionApiService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionQueryService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionDisconnectService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionDisconnectTransactionService.java`
- Modify matching tests under `backend/src/test/java/com/sixmen/backend/integration/notion/{domain,repository,service}/`

**Interfaces:**
- Consumes: positive `workspaceId`
- Produces: `findByWorkspaceId`, `findByWorkspaceIdForUpdate`, and all Notion connection/token service methods using `workspaceId`

- [ ] **Step 1: Change tests first from service user ownership to Workspace ownership**

Add or update assertions so the production mutation `connection.serviceUserId` or repository lookup by user makes the tests fail:

```java
NotionConnection connection = NotionConnection.create(
        10L, "notion-workspace", "A502", null, "bot", "owner",
        "bearer", "encrypted-access", "encrypted-refresh", null, now);
assertThat(connection.getServiceWorkspaceId()).isEqualTo(10L);

when(repository.findByServiceWorkspaceIdForUpdate(10L)).thenReturn(Optional.of(connection));
assertThat(service.refresh(10L)).isEqualTo(NotionTokenRefreshOutcome.REFRESHED);
```

Repository integration tests must persist two different Workspace connections and reject a second connection for the same Workspace.

- [ ] **Step 2: Verify RED**

Run:

```bash
gradlew.bat test --tests '*NotionConnectionTest' --tests '*NotionConnectionRepositoryTest' --tests '*NotionConnectionServiceTest' --tests '*NotionAccessTokenServiceTest' --tests '*NotionTokenRefreshServiceTest' --tests '*NotionApiServiceTest' --tests '*NotionConnectionQueryServiceTest' --tests '*NotionConnectionDisconnect*Test' --console=plain
```

Expected: compilation failures for missing `getServiceWorkspaceId`, `findByServiceWorkspaceId`, and Workspace-based signatures.

- [ ] **Step 3: Implement Workspace ownership in entity and repository**

```java
@Table(name = "notion_connection",
       uniqueConstraints = @UniqueConstraint(
           name = "uk_notion_connection_service_workspace", columnNames = "service_workspace_id"))
public class NotionConnection {
    @Column(name = "service_workspace_id", nullable = false)
    private Long serviceWorkspaceId;
}
```

```java
Optional<NotionConnection> findByServiceWorkspaceId(Long serviceWorkspaceId);

@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select connection from NotionConnection connection where connection.serviceWorkspaceId = :serviceWorkspaceId")
Optional<NotionConnection> findByServiceWorkspaceIdForUpdate(
        @Param("serviceWorkspaceId") Long serviceWorkspaceId);
```

- [ ] **Step 4: Propagate `workspaceId` through connection and token services**

Rename public parameters and repository calls without changing refresh/revoke behavior:

```java
public NotionConnection saveOrUpdate(Long workspaceId, NotionTokenExchangeResult tokenResult);
public NotionAccessTokenSnapshot load(Long workspaceId);
public NotionTokenRefreshOutcome refresh(Long workspaceId);
public NotionTokenRefreshOutcome refreshIfCurrent(Long workspaceId, String failedCiphertext);
public NotionBotUser retrieveCurrentBot(Long workspaceId);
public NotionConnectionInfo getConnection(Long workspaceId);
public NotionConnectionDisconnectOutcome disconnect(Long workspaceId);
```

- [ ] **Step 5: Verify GREEN and scan for old ownership**

Run the focused command from Step 2, then:

```bash
rg -n "serviceUserId|findByServiceUserId" backend/src/main/java/com/sixmen/backend/integration/notion backend/src/test/java/com/sixmen/backend/integration/notion
```

Expected: focused tests PASS; remaining `serviceUserId` occurrences are limited to OAuth attempt code scheduled for Task 3.

- [ ] **Step 6: Commit**

```bash
git add backend/src/main/java/com/sixmen/backend/integration/notion backend/src/test/java/com/sixmen/backend/integration/notion
git commit -m "feat: [S15P11A502-132] Notion 연결을 Workspace에 귀속"
```

### Task 3: OAuth attempt에 Workspace 문맥 보존 및 callback OWNER 재검증

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/domain/NotionOAuthAttempt.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/domain/NotionOAuthAttemptFactory.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/security/AesGcmNotionOAuthAttemptCookieCodec.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionOAuthStartService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionOAuthCallbackService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthCallbackConfiguration.java`
- Modify matching domain/security/service/config tests

**Interfaces:**
- Consumes: authenticated `userId`, authorized `workspaceId`
- Produces: `NotionOAuthAttempt(state, userId, workspaceId, returnPath, createdAt, expiresAt)` and callback-side OWNER revalidation

- [ ] **Step 1: Write failing attempt and codec tests**

```java
NotionOAuthAttempt attempt = factory.create(7L, 10L, "/notion/complete");
assertThat(attempt.userId()).isEqualTo(7L);
assertThat(attempt.workspaceId()).isEqualTo(10L);

String encoded = codec.encode(attempt);
assertThat(codec.decode(encoded)).contains(attempt);
```

Also assert zero/negative user or Workspace IDs are rejected and tampered/legacy malformed cookies are rejected.

- [ ] **Step 2: Verify RED for attempt shape**

Run:

```bash
gradlew.bat test --tests '*NotionOAuthAttemptTest' --tests '*NotionOAuthAttemptFactoryTest' --tests '*AesGcmNotionOAuthAttemptCookieCodecTest' --tests '*NotionOAuthAttemptCookieRepositoryTest' --console=plain
```

Expected: compilation failure for missing `userId`, `workspaceId`, or the new factory signature.

- [ ] **Step 3: Implement attempt and cookie format**

```java
public record NotionOAuthAttempt(
        String state,
        long userId,
        long workspaceId,
        String returnPath,
        Instant createdAt,
        Instant expiresAt
) { }
```

Write and read both IDs in the authenticated AES-GCM payload. Any old-format cookie must fail closed as an invalid attempt.

- [ ] **Step 4: Write failing callback authorization tests**

```java
when(cookieRepository.consume(request, response)).thenReturn(Optional.of(attempt));
doThrow(new BusinessException(HttpStatus.FORBIDDEN, "Workspace OWNER만 관리할 수 있습니다."))
        .when(authorizationService).requireOwner(7L, 10L);

assertThatThrownBy(() -> service.handle("code", "state", null, request, response))
        .isInstanceOf(BusinessException.class);
verifyNoInteractions(tokenClient, connectionService);
```

Success must call `connectionService.saveOrUpdate(10L, tokenResult)` after `requireOwner(7L, 10L)`.

- [ ] **Step 5: Verify RED for callback authorization**

Run: `gradlew.bat test --tests '*NotionOAuthStartServiceTest' --tests '*NotionOAuthCallbackServiceTest' --console=plain`

Expected: constructor/signature failures because authorization dependency and Workspace context are absent.

- [ ] **Step 6: Implement start/callback Workspace propagation**

```java
public NotionOAuthStartResult start(long userId, long workspaceId,
                                    String returnPath, HttpServletResponse response) {
    NotionOAuthAttempt attempt = attemptFactory.create(userId, workspaceId, returnPath);
    cookieRepository.save(attempt, response);
    return new NotionOAuthStartResult(authorizationUrlFactory.create(attempt.state()));
}
```

Inject `WorkspaceAuthorizationService` into `NotionOAuthCallbackService`, call
`requireOwner(attempt.userId(), attempt.workspaceId())` before token exchange, and save by
`attempt.workspaceId()`.

- [ ] **Step 7: Verify GREEN and commit**

Run all Task 3 focused tests, then:

```bash
git add backend/src/main/java/com/sixmen/backend/integration/notion backend/src/test/java/com/sixmen/backend/integration/notion
git commit -m "feat: [S15P11A502-132] Notion OAuth에 Workspace 권한 적용"
```

### Task 4: Workspace 경로의 OWNER/MEMBER Notion API

**Files:**
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/controller/WorkspaceNotionOAuthController.java`
- Create: `backend/src/test/java/com/sixmen/backend/integration/notion/controller/WorkspaceNotionOAuthControllerTest.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/controller/NotionOAuthController.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/controller/NotionConnectionController.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/controller/NotionOAuthControllerTest.java`
- Modify: `backend/src/test/java/com/sixmen/backend/integration/notion/controller/NotionConnectionControllerTest.java`

**Interfaces:**
- Consumes: JWT principal and path `workspaceId`
- Produces: Workspace-scoped authorize, connection, diagnosis, disconnect endpoints; callback remains public

- [ ] **Step 1: Write failing MockMvc tests for route and role contracts**

```java
mockMvc.perform(post("/api/workspaces/10/integrations/notion/oauth/authorize")
        .with(authentication(jwt(7L)))
        .contentType(APPLICATION_JSON)
        .content("{\"returnPath\":\"/notion/complete\"}"))
    .andExpect(status().isOk());
verify(authorizationService).requireOwner(7L, 10L);
verify(startService).start(7L, 10L, "/notion/complete", response);
```

Add tests proving:

- MEMBER authorize returns 403 and start service is not called.
- MEMBER GET connection and diagnosis are allowed after `requireMember`.
- MEMBER DELETE is 403 and disconnect service is not called.
- OWNER DELETE returns 204 and disconnects by `workspaceId`.
- callback remains `GET /api/notion/oauth/callback` without JWT.

- [ ] **Step 2: Verify RED**

Run: `gradlew.bat test --tests '*WorkspaceNotionOAuthControllerTest' --tests '*NotionOAuthControllerTest' --tests '*NotionConnectionControllerTest' --console=plain`

Expected: new route is 404 or new controller does not compile.

- [ ] **Step 3: Implement exact endpoint mappings**

```java
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/integrations/notion/oauth")
@RequiredArgsConstructor
public class WorkspaceNotionOAuthController {
    private final WorkspaceAuthorizationService authorizationService;
    private final NotionOAuthStartService startService;

    @PostMapping("/authorize")
    public ApiResponse<NotionOAuthAuthorizeResponse> authorize(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @Valid @RequestBody NotionOAuthAuthorizeRequest request,
            HttpServletResponse response) {
        authorizationService.requireOwner(userId, workspaceId);
        NotionOAuthStartResult result = startService.start(
                userId, workspaceId, request.returnPath(), response);
        return ApiResponse.success(NotionOAuthAuthorizeResponse.from(result));
    }
}
```

```java
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/integrations/notion/connection")
@RequiredArgsConstructor
public class NotionConnectionController {
    private final WorkspaceAuthorizationService authorizationService;
    private final NotionApiService notionApiService;
    private final NotionConnectionDisconnectService disconnectService;
    private final NotionConnectionQueryService queryService;

    @GetMapping
    public ApiResponse<NotionConnectionResponse> getConnection(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId) {
        authorizationService.requireMember(userId, workspaceId);
        return ApiResponse.success(NotionConnectionResponse.from(
                queryService.getConnection(workspaceId)));
    }

    @GetMapping("/diagnosis")
    public ApiResponse<NotionConnectionDiagnosisResponse> diagnose(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId) {
        authorizationService.requireMember(userId, workspaceId);
        return ApiResponse.success(NotionConnectionDiagnosisResponse.from(
                notionApiService.retrieveCurrentBot(workspaceId)));
    }

    @DeleteMapping
    public ResponseEntity<Void> disconnect(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId) {
        authorizationService.requireOwner(userId, workspaceId);
        disconnectService.disconnect(workspaceId);
        return ResponseEntity.noContent().build();
    }
}
```

Keep `NotionOAuthController` callback-only at `/api/notion/oauth/callback`.

- [ ] **Step 4: Verify GREEN and security behavior**

Run Task 4 focused tests plus:

```bash
gradlew.bat test --tests '*NotionOAuthSecurityConfigTest' --tests '*NotionOAuthCallbackIntegrationTest' --console=plain
```

Expected: PASS; authorize requires JWT, callback remains public.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/java/com/sixmen/backend/integration/notion/controller backend/src/test/java/com/sixmen/backend/integration/notion/controller backend/src/test/java/com/sixmen/backend/integration/notion/security
git commit -m "feat: [S15P11A502-132] Workspace Notion 연결 API 제공"
```

### Task 5: 문서·스키마 계약 동기화와 회귀 검증

**Files:**
- Modify: `backend/docs/CONTEXT.md`
- Modify: `backend/docs/ERD.md`
- Modify: `backend/docs/flows/notion-integration.md`
- Create: `backend/docs/adr/0009-notion-workspace-owned-shared-connection.md`
- Modify: `backend/db/init/01-schema.sql` if it explicitly defines `notion_connection`
- Modify: schema/documentation tests only when an executable contract exists

**Interfaces:**
- Consumes: completed Workspace-based API and schema
- Produces: one authoritative ownership/authorization description without NotionTeam or invitation flows

- [ ] **Step 1: Update executable schema contract if present**

Use `service_workspace_id BIGINT NOT NULL` and `UNIQUE (service_workspace_id)` for `notion_connection`; retain the existing provider `workspace_id`, remove the user ownership column and constraint, and do not add invitation tables.

- [ ] **Step 2: Update ADR and flows**

Document these exact decisions:

```text
Workspace is the sole service team boundary.
OWNER manages one Workspace-scoped Notion OAuth connection.
MEMBER reuses the shared connection without separate OAuth.
Email invitation, acceptance, ADMIN, and NotionTeam are out of scope.
```

- [ ] **Step 3: Verify no stale ownership or team model remains**

Run:

```bash
rg -n "NotionTeam|NotionTeamInvitation|findByServiceUserId|service_user_id" backend/src/main backend/src/test backend/docs backend/db
```

Expected: no production/test reference to the removed Notion team or user-owned connection model; historical superseded docs must be explicitly marked if retained.

- [ ] **Step 4: Run focused Notion and Workspace suites**

```bash
gradlew.bat test --tests 'com.sixmen.backend.integration.notion.*' --tests 'com.sixmen.backend.workspace.*' --console=plain --rerun-tasks
```

Expected: PASS.

- [ ] **Step 5: Run the full backend suite**

```bash
gradlew.bat test --console=plain --rerun-tasks
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 6: Commit**

```bash
git add backend/docs backend/db backend/src/main backend/src/test
git commit -m "docs: [S15P11A502-132] Workspace Notion 인증 흐름 동기화"
```

### Task 6: 최종 변경 감사

**Files:**
- Review all files changed since `develop`

**Interfaces:**
- Consumes: Tasks 1–5
- Produces: review-ready branch with no unplanned feature scope

- [ ] **Step 1: Inspect branch diff and whitespace**

```bash
git diff --check develop...HEAD
git diff --stat develop...HEAD
git status --short
```

Expected: no whitespace errors and clean status.

- [ ] **Step 2: Confirm scope exclusions**

Verify no email invitation, invitation acceptance, ADMIN, or new NotionTeam code exists.

- [ ] **Step 3: Confirm TDD evidence and tests**

Review the task log to confirm every production behavior was preceded by its focused RED failure, followed by focused GREEN and the final full-suite pass.

- [ ] **Step 4: Prepare handoff**

Report branch name, commits, test commands/results, API changes, schema migration warning, and any remaining frontend integration work.
