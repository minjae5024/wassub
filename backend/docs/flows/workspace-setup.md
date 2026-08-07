# GitLab 프로젝트 발견 · 워크스페이스 생성 · 참여

## 개요

Maintainer가 자신의 GitLab 프로젝트를 발견해(로그인 시 발급된 setup ticket으로
`GET /api/workspaces/setup/projects`) 워크스페이스를 만들면(`POST /api/workspaces`), 같은
GitLab 프로젝트의 나머지 멤버는 로그인 후 명시적으로 참여한다
(`POST /api/workspaces/{workspaceId}/join`). 워크스페이스는 GitLab 프로젝트 하나와 유일하게
연결되며, 자동으로 선택되거나 자동으로 참여되지 않는다.

워크스페이스 생성 시 **GitLab Project Access Token(PAT)이 함께 발급**되어 대시보드 조회에
쓰인다 ([ADR-0007](../adr/0007-gitlab-project-access-token-for-dashboard.md)).

용어(워크스페이스/워크스페이스 멤버/참여 후보/setup ticket)는
[`../CONTEXT.md`](../CONTEXT.md#워크스페이스) 참조. 스키마는 [`../erd.md`](../erd.md) 참조.
GitLab OAuth 진입/콜백 자체는 [`gitlab-integration.md`](gitlab-integration.md) 참조 —
이 문서는 그 위에서 이뤄지는 워크스페이스 생성·참여만 다룬다.

## 1. GitLab 프로젝트 발견 (setup ticket 발급)

setup ticket은 **로그인 흐름에서 발급된다** — 로그인 성공 시 워크스페이스에 참여하지 않은
사용자에게만 `GitLabOAuthSuccessHandler`가 GitLab AT를 암호화해 Redis에 5분간 보관하고,
`/auth/callback?code=...&setupTicket=...`으로 함께 전달한다. 자세한 분기는
[`service-authentication.md`](service-authentication.md) 5단계 참조.

> **종전 `GET /api/workspaces/setup/gitlab/authorize`(purpose=`WORKSPACE_CREATE_DISCOVERY`)는
> 삭제되었다.** 로그인 시 이미 같은 scope의 GitLab 토큰을 쥐고 있으므로, 그것을 버린 뒤
> 프로젝트 조회를 위해 OAuth를 다시 타는 것은 아무것도 얻지 못하는 왕복이었다. 이제 GitLab
> OAuth 경로는 로그인(`purpose=LOGIN`) 하나뿐이다. ticket이 만료(5분)되면 재로그인으로 복구한다.

GitLab access token 자체는 응답에 노출하지 않고, Redis에 암호화해 담은 setup ticket만
프론트엔드로 전달한다.

```mermaid
sequenceDiagram
    participant Client
    participant Controller as WorkspaceSetupController
    participant TicketService as GitLabSetupAuthorizationService
    participant DiscoveryService as GitLabProjectDiscoveryService

    Note over Client: 로그인 시 /auth/callback?code=...&setupTicket=... 으로 ticket 수신<br/>(service-authentication.md 5단계)

    Client->>Controller: GET /api/workspaces/setup/projects?ticket=... (AT 필요)
    Controller->>TicketService: accessTokenFor(userId, ticket)
    Note over TicketService: 조회만 하고 삭제하지 않는다 — 후보 목록을 여러 번 다시 볼 수 있다.<br/>복호화는 이 서비스 안에서 처리한다.
    TicketService-->>Controller: 복호화된 AT
    Controller->>DiscoveryService: recommend(AT)
    DiscoveryService-->>Controller: 추천 프로젝트 후보 목록 (자동 선택 없음)
    Controller-->>Client: 200 ApiResponse<List<ProjectCandidateResponse>>
```

## 2. 워크스페이스 생성

`WorkspaceSetupService.create`가 setup ticket으로 프로젝트를 **다시** 재검증하고
(`verifyForWorkspaceCreate` — Maintainer 권한과 archived 여부를 재확인), 워크스페이스와
GitLab 연결, 후보 전원을 하나의 트랜잭션으로 저장한다.

```mermaid
sequenceDiagram
    participant Client
    participant Controller as WorkspaceController
    participant Service as WorkspaceSetupService
    participant ConnRepo as WorkspaceToolConnectionRepository
    participant TicketService as GitLabSetupAuthorizationService
    participant DiscoveryService as GitLabProjectDiscoveryService
    participant ApiClient as GitLabApiClient
    participant DB

    Client->>Controller: POST /api/workspaces {projectId, setupTicket} (AT 필요)
    Controller->>Service: create(userId, request)
    Service->>ConnRepo: existsByProviderAndInstanceIdAndExternalProjectId(GITLAB, instanceId, projectId)
    alt 이미 다른 워크스페이스에 연결됨
        Service-->>Controller: WorkspaceAlreadyConnectedException
        Controller-->>Client: 409
    else 미연결
        Service->>TicketService: consumeAccessToken(userId, setupTicket)
        Note over TicketService: 소유자 검증 후 즉시 삭제 + 복호화 — 성공·실패 관계없이 ticket은 여기서 끝난다
        TicketService-->>Service: 복호화된 GitLab AT
        Service->>DiscoveryService: verifyForWorkspaceCreate(AT, projectId)
        Note over DiscoveryService: archived / Maintainer 미만이면 IllegalArgumentException(400)
        DiscoveryService-->>Service: VerifiedGitLabProject (멤버 목록 포함)
        Service->>ApiClient: createProjectAccessToken(AT, projectId, "wassub-dashboard",<br/>[api, self_rotate], 40, 오늘+21일)
        Note over ApiClient: 실패 시 트랜잭션 전체 롤백 — PAT 없는 워크스페이스는 대시보드가 동작하지 않는다.<br/>단, GitLab 쪽 생성이 성공한 뒤 롤백되면 고아 PAT가 남는다(수동 정리 필요).
        ApiClient-->>Service: GitLabProjectAccessToken (토큰 원문 포함)
        Service->>DB: Workspace 저장 (ACTIVE)
        Service->>DB: WorkspaceMember.owner(workspace, creator) 저장
        Service->>ConnRepo: WorkspaceToolConnection.gitLab(..., accessTokenId,<br/>암호화된 PAT, 만료 시각) 저장
        Note over ConnRepo: unique(provider, instance_id, external_project_id) 위반 시 저장 계층에서도 409
        Service->>DB: GitLab 멤버 전원을 WorkspaceMemberCandidate로 saveAll
        Note over DB: 생성자 본인도 GitLab 멤버 목록에 있으면 후보로 함께 저장된다 (MEMBER로 자동 참여하지는 않음)
        Service-->>Controller: WorkspaceResponse(workspaceId, name, ACTIVE, OWNER)
        Controller-->>Client: 200 ApiResponse<WorkspaceResponse>
    end
```

## 3. 팀원 참여

`WorkspaceMembershipService.join`은 자동 입장이 없다 — 로그인한 사용자의 GitLab 외부 ID가
해당 워크스페이스의 참여 후보와 일치할 때만 `MEMBER`가 된다.

```mermaid
sequenceDiagram
    participant Client
    participant Controller as WorkspaceController
    participant Service as WorkspaceMembershipService
    participant WorkspaceRepo as WorkspaceRepository
    participant MemberRepo as WorkspaceMemberRepository
    participant AccountRepo as UserToolAccountRepository
    participant CandidateRepo as WorkspaceMemberCandidateRepository

    Client->>Controller: POST /api/workspaces/{workspaceId}/join (AT 필요)
    Controller->>Service: join(userId, workspaceId)
    Service->>WorkspaceRepo: findById(workspaceId)
    alt 워크스페이스 없음
        Service-->>Client: 400 (IllegalArgumentException)
    else ENDED
        Service-->>Client: 409 (WorkspaceMembershipException.WORKSPACE_ENDED)
    else ACTIVE
        Service->>MemberRepo: existsByWorkspaceIdAndUserId(workspaceId, userId)
        alt 이미 참여
            Service-->>Client: 409 (WorkspaceMembershipException.ALREADY_MEMBER)
        else 미참여
            Service->>AccountRepo: findByUserIdAndProviderAndInstanceId(userId, GITLAB, instanceId)
            alt GitLab 계정 없음
                Service-->>Client: 403 (WorkspaceMembershipException.NOT_CANDIDATE)
            else 있음
                Service->>CandidateRepo: existsByWorkspaceIdAndProviderAndProviderUserId(workspaceId, GITLAB, providerUserId)
                alt 후보 아님
                    Service-->>Client: 403 (WorkspaceMembershipException.NOT_CANDIDATE)
                else 후보 맞음
                    Service->>MemberRepo: WorkspaceMember.member(workspace, user) 저장
                    Service-->>Controller: JoinWorkspaceResponse(workspaceId, MEMBER, joinedAt)
                    Controller-->>Client: 200 ApiResponse<JoinWorkspaceResponse>
                end
            end
        end
    end
```

- 후보 목록 자체는 참여 시점에 지우거나 바꾸지 않는다 — 같은 사용자가 같은 워크스페이스에
  두 번 참여하는 것은 `existsByWorkspaceIdAndUserId` 확인으로 막힌다.
- GitLab 프로젝트 access level은 참여 조건으로 쓰지 않는다. 후보 목록에 있는지만 본다
  ([ADR-0006](../adr/0006-workspace-role-not-synced-with-gitlab.md)).

## 4. 로그인 후 접근 상태 조회

프론트엔드가 로그인 직후 "이 사용자에게 워크스페이스 화면에서 무엇을 보여줄지" 판단하는
용도다. `WorkspaceAccessService.getAccess`는 4가지 상태 중 하나를 우선순위대로 반환한다.

> **실제로 반환되는 것은 3가지다.** `NO_GITLAB_PROJECT`는 로그인한 사용자에게 도달하지
> 않는다(아래 다이어그램 Note 참조). 프론트엔드는 `JOINED` · `JOIN_AVAILABLE` ·
> `PROJECT_OWNER_CONNECTION_PENDING` 세 가지만 실제 분기로 다루면 된다.

```mermaid
sequenceDiagram
    participant Client
    participant Controller as WorkspaceController
    participant Service as WorkspaceAccessService
    participant MemberRepo as WorkspaceMemberRepository
    participant AccountRepo as UserToolAccountRepository
    participant CandidateRepo as WorkspaceMemberCandidateRepository

    Client->>Controller: GET /api/workspaces/access (AT 필요)
    Controller->>Service: getAccess(userId)
    Service->>MemberRepo: findAllByUserId(userId)
    alt 실제 참여 이력 있음
        Service-->>Client: JOINED + 참여 워크스페이스 목록 (ENDED도 포함, readonly=true)
    else 참여 이력 없음
        Service->>AccountRepo: findByUserIdAndProviderAndInstanceId(userId, GITLAB, instanceId)
        alt GitLab 계정 없음
            Note over Service,AccountRepo: 도달 불가 — 이 엔드포인트는 AT가 필요하고,<br/>로그인이 findOrCreate로 user_tool_accounts 행을 항상 보장한다
            Service-->>Client: NO_GITLAB_PROJECT
        else 있음
            Service->>CandidateRepo: findAllByProviderAndInstanceIdAndProviderUserId(GITLAB, instanceId, providerUserId)
            alt 일치하는 후보 있음
                Service-->>Client: JOIN_AVAILABLE + 참여 가능한 워크스페이스 목록
            else 없음
                Service-->>Client: PROJECT_OWNER_CONNECTION_PENDING
            end
        end
    end
```

- `PROJECT_OWNER_CONNECTION_PENDING`은 "참여 이력이 없고 참여 후보에도 없다"만 뜻한다.
  오류가 아니지만, **서로 반대되는 두 상황이 같은 값으로 합쳐진다.**

  | 실제 상황 | 이 사용자가 해야 할 일 |
  |---|---|
  | 팀원이 Maintainer보다 먼저 로그인했다 | 담당자가 워크스페이스를 만들 때까지 기다린다 |
  | **Maintainer 본인이 처음 로그인했다** | **직접 워크스페이스를 만든다** |

  `getAccess`는 둘을 구분할 수 없다. 구분하려면 "이 사용자가 Maintainer인 GitLab 프로젝트가
  이미 연동됐는지"를 알아야 하는데, 이 서비스에는 GitLab 토큰이 없다
  ([ADR-0005](../adr/0005-gitlab-id-based-login-no-password.md)).

  > **프론트엔드는 이 상태를 단정적으로 안내하면 안 된다.** "담당자를 기다리세요"만 보여주면
  > 직접 만들 수 있는 Maintainer가 화면에서 막힌다. 실제 판별은
  > `GET /api/workspaces/setup/projects`가 한다 — 후보 목록이 비어 있으면 그때가 진짜
  > "기다려야 하는" 상태다(Maintainer 권한을 가진 프로젝트가 없다는 뜻).
- `JOINED` 목록에는 `ENDED` 워크스페이스도 포함하되 `readonly=true`로 표시한다. 과거
  참여 이력을 숨기지 않는다.

## 예외

| 상황 | 응답 |
|---|---|
| AT 없이 발견/생성/참여/접근 엔드포인트 호출 | 401 |
| 무효하거나 다른 사용자 소유의 setup ticket | 401 (`InvalidTokenException`) |
| 이미 다른 워크스페이스에 연결된 GitLab 프로젝트 | 409 (`WorkspaceAlreadyConnectedException`, DB unique 위반도 동일하게 변환) |
| 재검증 시 GitLab 프로젝트가 archived/Maintainer 미만 | 400 (`IllegalArgumentException`) |
| 존재하지 않는 워크스페이스로 참여 시도 | 400 (`IllegalArgumentException`) |
| GitLab 계정 미연동 또는 참여 후보 아님 | 403 (`WorkspaceMembershipException.NOT_CANDIDATE`) |
| 이미 참여했거나 종료된 워크스페이스에 참여 시도 | 409 (`WorkspaceMembershipException.ALREADY_MEMBER` \| `WORKSPACE_ENDED`) |

> `WorkspaceAlreadyConnectedException`/`WorkspaceMembershipException`은 `GlobalExceptionHandler`에
> 전용 핸들러가 있어 고정 메시지로 응답한다 (예외 자체의 메시지는 서버 로그에만 남고 응답에는
> 노출하지 않는다) — `GitLabIntegrationException` 등 다른 연동 예외가 500으로 새는 것과 다르다
> ([`../decisions-later.md`](../decisions-later.md) 참조).

## 관련 문서

- [ADR-0006](../adr/0006-workspace-role-not-synced-with-gitlab.md) — 워크스페이스 역할과 GitLab 권한 비동기화
- [`../CONTEXT.md`](../CONTEXT.md#워크스페이스) — 워크스페이스/참여 후보/setup ticket 용어
- [`../erd.md`](../erd.md) — `workspaces`/`workspace_members`/`workspace_member_candidates`/`workspace_tool_connections` 스키마
- [`gitlab-integration.md`](gitlab-integration.md) — GitLab OAuth 진입점·콜백 목적 분기 (공유 인프라)
