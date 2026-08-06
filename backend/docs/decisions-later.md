# Decisions Later — 미결정 사항

> ADR이 아닌 것들의 거주지. 해결 시 → ADR 승격 또는 항목 삭제.
> 작성 형식은 [`templates/decisions-later.md`](templates/decisions-later.md) 참조.

## 🕐 고도화 백로그 (나중에 할 것)

방향은 합의됐고 시점만 미룬 것. MVP 범위 밖.

| 항목 | 배경 | 우선순위 | 관련 |
|---|---|---|---|
| OAuth2 state/authorization request Redis 이전 | 현재 Spring Security 세션(`IF_REQUIRED`)에 보관. 다중 인스턴스·오토스케일 **전에 반드시 선행**해야 함 | P1 | [ADR-0001](adr/0001-authentication-and-oauth-state.md) 1단계 |
| 세션 → 쿠키/STATELESS 전환 | state가 Redis로 넘어간 뒤에야 가능. 전환 조건 자체도 미정 | P2 | [ADR-0001](adr/0001-authentication-and-oauth-state.md) 2단계 |
| AT 블랙리스트 (즉각 로그아웃) | 현재 로그아웃 후에도 AT는 만료(1시간)까지 유효 | P2 | [ADR-0002](adr/0002-refresh-token-redis-storage.md) |
| 다중 디바이스 RT 지원 | 현재 userId당 RT 1개. deviceId 발급 방식과 key 설계가 별도로 필요 | P2 | [ADR-0002](adr/0002-refresh-token-redis-storage.md) |
| JWT 서명 키 교체(rotation) 정책 | 현재 단일 secret 고정 (`JWT_SECRET`) | P2 | [ADR-0001](adr/0001-authentication-and-oauth-state.md) |
| Redis 운영 설정 (AUTH, TLS, 클러스터/센티넬) | 로컬·개발 단계는 평문 단독 인스턴스 | P2 | [ADR-0002](adr/0002-refresh-token-redis-storage.md) |
| Actuator 도입 | health endpoint로 애플리케이션 상태를 확인할 수 없음 (의존성 미추가) | P2 | — |
| `JwtAuthenticationFilter` DB 재조회 | 현재 클레임만으로 Authentication 생성. 사용자 삭제/권한 즉시 회수가 필요해지면 DB 조회로 전환 | P2 | — |
| 대시보드/인프라/알림/스크럼 모듈 분리 | 요구사항 확정 후 별도 모듈로 추가. 현재 모듈은 `global`, `auth`, `user`, `integration`, `notion`, `workspace`, `ai`(공지 분석부터 시작, [`architecture/overview.md`](architecture/overview.md#ai-어시스턴스-도메인)) | P2 | [project-overview.md](project-overview.md) |
| DB 마이그레이션 도구 도입 | `ddl-auto=update`는 컬럼 삭제·타입 축소를 반영하지 않아 스키마가 조용히 어긋난다 | P2 | [erd.md](erd.md) |
| `users` 프로필 컬럼 확장 | 닉네임·아바타 등. `updated_at`도 없다 | P3 | — |
| 외부 도구 토큰 동시 갱신 조율 | `GitLabTokenService`가 같은 사용자에 대해 동시 갱신되면 마지막 쓰기가 이긴다. **현재 이 서비스는 호출부가 없다**(GitLab이 로그인 수단이 되어 장기 토큰을 저장하지 않음, ADR-0005) — Jira·Notion이 이 서비스를 쓰기 시작할 때 재검토 | P2 | [flows/gitlab-integration.md](flows/gitlab-integration.md) |
| 연동 해제 API | `ExternalOAuthTokenRepository.deleteAllByUserId`는 있으나 호출하는 엔드포인트가 없다 | P2 | — |
| 외부 도구 토큰 암호화 키 교체 절차 | 키를 바꾸면 기존 암호문을 복호화할 수 없다. 재암호화 절차가 없다. Notion은 키 교체 시 `REAUTH_REQUIRED`로 떨어져 전원 재연동이 필요하다 | P1 | [flows/notion-integration.md](flows/notion-integration.md) |
| Notion 연동 해제 API | `NotionConnectionRepository`에 삭제 메서드도, 해제 엔드포인트도 없다. GitLab도 동일 | P2 | — |
| Notion 연결 진단 외 실사용 API | 현재 Notion 호출은 `/connection/diagnosis`(`/users/me`) 하나뿐이다. 실제 데이터 수집 API가 붙어야 갱신 경로가 검증된다 | P2 | — |
| GitLab 프로젝트 멤버 변경 재동기화 | 워크스페이스 생성 시점 GitLab 프로젝트 멤버 스냅샷(`workspace_member_candidates`)이 이후 GitLab 쪽 멤버 추가·제거·권한 변경과 재동기화되지 않는다 | P2 | [ADR-0006](adr/0006-workspace-role-not-synced-with-gitlab.md) |
| 워크스페이스 종료 API | `Workspace.end()`는 구현됐으나 호출하는 엔드포인트가 없다 | P2 | [flows/workspace-setup.md](flows/workspace-setup.md) |
| 워크스페이스 멤버 탈퇴/제거 API | `WorkspaceMember`를 삭제하거나 탈퇴시키는 API가 없다 | P2 | [flows/workspace-setup.md](flows/workspace-setup.md) |
| 워크스페이스 소유권 이전(OWNER 변경) | 최초 연결한 사용자만 영구 `OWNER`다. 이전이 필요해지는 상황(탈퇴 등)에 대한 API 여부 미정 | P2 | [ADR-0006](adr/0006-workspace-role-not-synced-with-gitlab.md) |
| **만료된 GitLab PAT 복구 경로** | PAT rotate는 회전 대상 토큰 자신으로 인증하므로, 21일 만료를 넘기면 self-rotate가 불가능해져 **해당 워크스페이스 대시보드를 복구할 수 없다.** 현재는 잔여 7일 이하일 때 설정 화면 경고만 있다. 필요한 것: OWNER 재인증 기반 PAT 재발급 API 또는 만료 임박 자동 rotate 스케줄러. MVP(3주 데모) 기간 내에는 만료가 발생하지 않아 의도적으로 미룬 상태 | P1 | [ADR-0007](adr/0007-gitlab-project-access-token-for-dashboard.md) |
| GitLab 고아 PAT 정리 | `WorkspaceSetupService.create`에서 PAT 생성이 GitLab에서 성공한 뒤 트랜잭션이 롤백되면 DB에는 기록이 없고 GitLab에는 PAT가 남는다. 보상 트랜잭션(revoke)이 없어 수동 정리가 필요 | P2 | [ADR-0007](adr/0007-gitlab-project-access-token-for-dashboard.md) |
| 활성 워크스페이스 전환 UI | 프론트 `ActiveWorkspaceProvider`가 "참여 중인 첫 번째 non-readonly 워크스페이스"를 자동 선택한다. 여러 워크스페이스 소속 시 선택·전환 UI가 없다 | P2 | — |
| 대시보드 경로에 workspaceId 부재 | 프론트 라우트가 `/dashboard`로 workspaceId를 담지 않는다. 여러 워크스페이스 소속 시 북마크·새로고침·링크 공유가 어느 워크스페이스인지 특정하지 못한다. `/dashboard/{workspaceId}` 형태가 필요 | P2 | 위 "활성 워크스페이스 전환 UI"와 같은 문제의 다른 면 |
| 도구 컨텍스트 조회 이원화 | GitLab은 `WorkspaceGitLabContextService`(PAT rotate·webhook 등 GitLab 전용 상태 포함), 나머지 도구는 신규 `WorkspaceToolContextService`를 쓴다. 동작하는 GitLab 경로를 깨지 않으려고 의도적으로 남긴 중복이다. GitLab 전용 상태를 어떻게 수용할지 정해지면 통합 검토 | P2 | [erd.md](erd.md) "도구별 데이터 연동 규약" |
| `provider_user_id` 이름 통일 | `user_tool_accounts`·`workspace_member_candidates`는 `provider_user_id`로 바꿨으나, `external_oauth_tokens`는 같은 의미를 `provider_id`로 부른다. 통일하려면 GitLab/Jira 토큰 코드까지 건드려야 해 미뤘다 | P3 | — |
| 이메일 매칭 실패 사용자의 수동 짝짓기 | GitLab 이메일과 Jira 이메일이 다르게 설정된 사용자(SSAFY 발급 계정 vs 개인 Atlassian 계정), 또는 Atlassian에서 이메일을 비공개로 둔 사용자는 자동 매칭이 실패한다. 보완 경로가 없다 — "내 Jira 계정은 이것" 선택 UI와 저장 위치가 필요 | P2 | [ADR-0008](adr/0008-cross-tool-user-matching-by-email.md) |
| Jira 연동을 온보딩 필수로 둘지 | 도구 간 지표에는 본인 Jira 연동이 필요하지만 단일 도구 화면은 연동 없이 동작한다. 온보딩에서 필수로 요구할지, 도구 간 지표를 볼 때만 유도할지 미정 | P2 | [ADR-0008](adr/0008-cross-tool-user-matching-by-email.md) |
| 도구 간 매칭 결과 저장 여부 | 조회 시점에 이메일로 매칭할지, 별도 테이블에 결과를 저장할지. 저장하면 이메일 변경 시 갱신 경로가 필요하고, 조회 시점 계산은 사람 수만큼 비교가 반복된다 | P3 | [ADR-0008](adr/0008-cross-tool-user-matching-by-email.md) |
| **SSE 이벤트 버스 → Redis Pub/Sub 전환** | 현재 `SpringDashboardEventBus`(`ApplicationEvent`)는 단일 JVM 안에서만 동작한다. 인스턴스가 2대 이상이 되면 다른 인스턴스로 이벤트가 가지 않아 그 인스턴스에 연결된 브라우저가 알림을 못 받는다. `DashboardEventBus` 인터페이스를 끼워뒀으므로 `RedisDashboardEventBus` 구현체만 추가하면 발행자·SSE 리스너 코드는 안 바꿔도 된다. 다중 인스턴스 전환 **전에 반드시 선행** | P1 | [ADR-0009](adr/0009-sse-notification-architecture.md) |
| SSE 다중 탭 중복 메시지 처리 | 같은 워크스페이스를 여러 탭에서 열면 탭마다 emitter가 등록돼 같은 메시지가 중복 도달한다. SSE `id` 필드로 프론트가 중복을 잡거나, 한 탭만 연결을 유지하는 전략이 필요 | P2 | [ADR-0009](adr/0009-sse-notification-architecture.md) |
| Jenkins 웹훅 자동 등록 | 현재는 Jenkins 잡에 웹훅 URL·토큰을 수동 설정한다고 가정한다. 워크스페이스 설정 시점에 WASSUB가 Jenkins에 웹훅을 자동 등록하는 흐름이 필요 | P3 | [flows/jenkins-integration.md](flows/jenkins-integration.md) |
| Jenkins 빌드 ↔ GitLab MR/커밋 매핑 | Jenkins payload에 GitLab projectId/SHA를 포함시키면 "이 빌드가 어느 MR에 대한 것인지" 연결할 수 있다. 현재는 workspaceId까지만 연결 | P3 | [flows/jenkins-integration.md](flows/jenkins-integration.md) |
| **느린 Jenkins·네트워크에서 연동 timeout 재조정** | setup 전용 read timeout을 55초로 잡은 근거는 우리 환경 실측이다(플러그인 0개 인스턴스에서 셋 보장 40.5초, 위저드 통과형 29.7초). 사용자 네트워크가 1.4배 느리면 55초로도 부족하다. 더 늘리려면 배포 nginx의 `proxy_read_timeout`(기본 60초)을 함께 올려야 하고, 그 위는 비동기 전환이 답이다. **서버의 실제 nginx conf는 확인하지 못했다** — 저장소의 `scratch_default.conf`에 해당 지시어가 없어 기본값 60초로 추정했다 | P2 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) |
| **Jenkins Groovy 스크립트 내부 실행 실패 미검증** | 2026-07-31 실측으로 플러그인 설치 분기(`plugin=installed`)와 인증·연결 실패(502) 경로는 확인됐으나, 인증 통과 후 스크립트 내부(Credential upsert 등)에서 예외가 나는 경우는 재현하지 못했다. 재현하려면 읽기는 되지만 admin 권한은 없는 Jenkins 계정이 필요한데 지금 없다. `parseScriptResult`의 `SIXMEN_RESULT:` 누락 시 `scriptFailed()` 처리는 코드 검토로는 정상이나 라이브 실행 확인은 아니다 | P3 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) |
| **Jenkins 연동 부분 실패 시 부작용 잔존** | `connect()`에서 플러그인 설치가 성공한 뒤 Credential 등록이나 DB 저장이 실패하면, Jenkins에는 플러그인이 남고 우리 DB에는 기록이 없다. 보상 트랜잭션이 없어 수동 정리가 필요하다. GitLab 고아 PAT와 같은 유형이다. setup을 스크립트 둘로 나눈 뒤로 **1단계(플러그인 설치) 성공 + 2단계(Credential) 실패**가 이 상태를 만드는 명시적 경로가 됐다. 재시도는 멱등하므로(실측: 재연동 0.18초) 당장 깨지지는 않는다 | P2 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) |
| **주입 해제 시 빌드 상태 행이 남음** | 주입을 해제해도 `jenkins_build_statuses` 행은 남는다([ADR-0014](adr/0014-jenkins-build-status-storage.md) 결정 3의 의도된 결과). 드롭다운은 `jenkins_job_injections`를 기준으로 조인하므로 화면에는 안 보이지만 고아 행이 쌓인다. 지울지, 남겨서 재주입 때 이어 쓸지 미정 | P3 | [ADR-0014](adr/0014-jenkins-build-status-storage.md) 결정 3 |
| **Jenkins에서 사라진 job의 화면 표시 방식** | Jenkins에서 직접 삭제한 job은 주입 기록이 남아 드롭다운에 계속 보이고, 호버하면 이력 조회가 404를 준다([ADR-0017](adr/0017-jenkins-build-history-heals-stored-status.md) 결정 3에 따라 조회는 DB를 지우지 않는다). 그 404를 프론트가 회색·경고로 표시할지, 목록에서 숨길지 미정 — 백엔드 쪽 결정은 끝났다 | P3 | [ADR-0017](adr/0017-jenkins-build-history-heals-stored-status.md) |
| **SSE 프론트 클라이언트 미구현** | 프론트에 SSE 클라이언트가 아직 없다(`EventSource` 사용처 0건). **네이티브 `EventSource`로 붙이면 안 된다** — 헤더를 실을 수 없어 401이 된다. `fetch` + `ReadableStream`으로 `Authorization: Bearer`를 보내는 방식은 2026-08-03 브라우저 실측으로 동작을 확인했다(CORS preflight 통과, 스트림 버퍼링 없음, 하트비트 수신). 누가 언제 구현할지는 미정 | P2 | [ADR-0009](adr/0009-sse-notification-architecture.md) 결정 2 |
| **Jenkins job 표시 이름에 인코딩이 노출됨** | 저장 키는 `Job.getFullName()`이라 멀티브랜치 브랜치 job은 `repo/feature%2Ffoo` 형태다. 그대로 화면에 쓰면 사용자가 `%2F`를 본다. 저장 없이 유도할 수 있다 — 키를 한 번 더 퍼센트 디코딩하면 `repo/feature/foo`가 되고, `%`는 수동 생성 job 이름에 쓸 수 없어(`checkGoodName`이 거부, 실측) 이 디코딩은 모호하지 않다. 백엔드가 표시용 필드를 함께 줄지, 프론트가 변환할지 미정 | P2 | [ADR-0014](adr/0014-jenkins-build-status-storage.md) 결정 1 |
| **Jenkins·플러그인 버전 다양성 미검증** | 실측은 Jenkins 2.541.3 + notification 1.18 한 조합뿐이다. SaaS라 사용자마다 버전이 다르고 payload 형태·`UrlType.SECRET` 지원 여부가 갈릴 수 있다. 파싱은 모르는 필드를 무시하고 필수값이 없으면 200으로 흘리므로 수신이 깨지지는 않지만, 어느 버전부터 지원한다고 말할 근거가 없다. 최소 지원 버전을 정하고 연동 시 검증할지 미정 | P2 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) |
| **수신 경로 토큰이 예상 못한 예외에서 노출됨** | 전역 예외 핸들러의 catch-all이 요청 경로를 로그에 담으므로, 경로에 검증 토큰을 싣는 수신 엔드포인트는 **`ResponseStatusException`이 아닌 예외가 나면 토큰이 그대로 남는다**. Jenkins 전용 advice(`JenkinsWebhookExceptionHandler`)는 `ResponseStatusException`만 처리한다 — 컨트롤러 단위 advice에 catch-all을 두면 `connect`/`disconnect`가 던지는 `JenkinsApiException`·`ToolContextException`까지 가로채 상태코드 매핑이 깨진다. 근본 해결은 수신 엔드포인트를 별도 컨트롤러로 분리해 catch-all을 안전하게 두는 것. Jira 수신 경로(`/api/jira/webhooks/{token}`)도 같은 문제다 | P2 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) 결정 1 |
| **SSE 연결 종료가 ERROR로 기록됨** | 구독자가 탭을 닫으면 `AsyncRequestNotUsableException`이 전역 핸들러의 catch-all에 걸려 ERROR + 스택트레이스로 남는다. 정상 동작이라 노이즈다. 고치려면 전역 핸들러나 `notification/sse`를 건드려야 해 173에서는 손대지 않았다 | P3 | [ADR-0009](adr/0009-sse-notification-architecture.md) |
| **Jenkins job 주입이 막힌 환경의 폴링 대비책** | 웹훅 경로는 실측으로 성립했으나 job 설정 주입이 불가능한 환경(권한 제한 등)이 나오면 폴링으로 되돌아가야 한다. `jenkins_poll.py`가 측정하려던 그 경로다 | P3 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) |
| **수동 빌드에 `OTHER` 파라미터 종류 미검증** | 형태를 실측한 것은 `String`/`Boolean`/`Choice`/`Password` 넷뿐이고 나머지는 `OTHER`로 내려가 화면에서 문자열 입력으로 다뤄진다. 플러그인 종류 중 `FileParameterDefinition`처럼 문자열로 보낼 수 없는 것이 섞이면 어떻게 동작하는지 측정하지 않았다. 값이 무시될 뿐인지, 빌드가 깨지는지 확인이 필요하다 | P3 | [ADR-0016](adr/0016-jenkins-manual-build.md) 결정 6 |
| **빌드 유발자를 조회할 수 없음** | "누가 이 빌드를 돌렸나"에 답할 수 없다. Jenkins REST에는 유발자가 없고(`causes[]`·`parameters[]`·`EnvActionImpl` 세 곳 모두 확인), 우리가 트리거한 빌드는 워크스페이스 공용 자격증명 계정으로만 남는다. 188은 대신 **커밋 작성자**(`changeSets[].items[].author.fullName`)를 `commitAuthor`로 내보낸다 — 이름이 다른 이유가 이것이며 둘은 같은 값이 아니다. 수동 빌드 요청자는 애플리케이션 로그에 `user=`로만 남는다. 저장 테이블을 둘지, `cicd.build` 이벤트에 실을지 미정 | P2 | [ADR-0016](adr/0016-jenkins-manual-build.md) 결정 4 |
| **원격 Jenkins 왕복 지연 미측정** | 실측은 전부 `localhost`였고 실사용은 사용자 EC2다. 수동 빌드는 1회에 왕복 2회를 쓰고([ADR-0016](adr/0016-jenkins-manual-build.md) 결정 1), 빌드 이력·상세는 왕복 1회지만 **드롭다운 호버마다** 일어나 빈도가 훨씬 높다. `JenkinsRestClientConfig`의 connect 3초 / read 30초가 적절한지 근거가 없다. **데브 서버 실사용에서 실측하기로 했다** — 필요하면 캐시나 타임아웃 조정을 검토한다 | P2 | [ADR-0016](adr/0016-jenkins-manual-build.md) 결정 1 |
| **빌드 원인 클래스 일부 미확인** | `triggerType`을 `causes[]._class`로 판정하는데 FQCN을 실측한 것은 셋이다 — `Cause$UserIdCause`(USER), `GitLabWebHookCause`(WEBHOOK), `jenkins.branch.BranchIndexingCause`(SYSTEM). **SCM 폴링·업스트림 트리거·타이머는 측정하지 않아 `OTHER`로 떨어진다.** 화면에 필요해지면 그때 실측해 매핑을 늘린다 | P3 | [ADR-0017](adr/0017-jenkins-build-history-heals-stored-status.md) |
| **같은 초에 만든 커밋들 사이의 순서 미확인** | `GitChangeSet`이 `timestamp`를 주는 것은 실측으로 확인했다(`1785901241000`). 그런데 **같은 초에 만든 커밋은 값이 같아** 그때는 배열 순서가 어느 커밋을 화면에 쓸지 정한다. 배열이 시간순이라는 보장은 확인하지 못했다. 한 번에 여러 커밋을 푸시했을 때 "가장 최근"이 어긋날 수 있다 | P3 | [ADR-0017](adr/0017-jenkins-build-history-heals-stored-status.md) 결정 5 |
| **`commitAuthor`가 커밋 작성자가 아니라 committer다** | git 플러그인이 `author.fullName`에 기본적으로 committer를 담는다(실측: author=`minjae5024`인 커밋을 Jenkins가 `developersmminwoo`로 보고). job에 `AuthorInChangelog`를 켜면 작성자가 오지만 사용자 job 설정을 우리가 통제할 수 없다. 기획 용어가 "커밋한 사람"이라 요구와 어긋나지는 않으나 필드 이름은 어긋난다. 이름을 바꿀지, 설명만 둘지 미정 | P3 | [ADR-0017](adr/0017-jenkins-build-history-heals-stored-status.md) 결정 7 |
| **MR 소스 브랜치 접두사의 의미 미확인** | MR 빌드의 소스 브랜치가 `s15-webmobile1-sub1/bugfix/S15P11A502-186-sse-fix`로 온다. 앞부분이 GitLab 그룹명인지 소스 프로젝트 경로인지 확인하지 못해 **떼지 않고 그대로 내보낸다**. 포크 MR에서 어떻게 달라지는지도 모른다. 규칙이 확인되면 표시용으로 다듬을지 정한다 | P3 | [ADR-0017](adr/0017-jenkins-build-history-heals-stored-status.md) |
| Jenkins Credential 원격 삭제(연동 해제·워크스페이스 삭제 시) | 연동 해제·워크스페이스 삭제는 우리 DB의 `jenkins_connections`만 지우고 Jenkins에 등록된 Credential은 남긴다. 추가 API 호출·실패 처리 비용을 피한 MVP 방침(`JenkinsConnectionService.disconnect`·`JenkinsWorkspaceCleaner`) | P3 | [flows/account-deletion.md](flows/account-deletion.md) |
| **AI worker가 job type과 무관하게 GitLab PAT를 요구함** | `ai/jobs/worker.py`의 `_process_job`이 분기 없이 `fetch_credential`을 부른다. Jenkins 분석 executor(`runner.py`의 `_run_jenkins_sync`)는 그 PAT를 **쓰지 않는데** 호출은 일어난다. 실측: GitLab 미연동 워크스페이스에서 409 ×3 → requeue ×3 → `FAILED`(`errorCode=UNKNOWN`)로 **분석이 시작조차 하지 않는다**. 연동이 있으면 200으로 통과하지만 그때도 쓰지 않는 PAT가 프로세스 경계를 넘는다. AI 파트에 job type별 분기를 요청했다 | **P1** | [ADR-0018](adr/0018-jenkins-build-log-ai-analysis.md) 결과 |
| **`target.triggerUser`에 커밋 작성자가 들어감** | Jenkins REST에 유발자가 없어 계약의 `triggerUser` 자리에 `commitAuthor`를 보낸다([ADR-0018](adr/0018-jenkins-build-log-ai-analysis.md) 결정 10). 값은 전달되지만 **이름과 뜻이 어긋난다**. AI 파트에 필드명을 `commitAuthor`로 바꾸자고 제안했다 — 받아들여지지 않아도 동작에는 영향이 없다 | P3 | [ADR-0018](adr/0018-jenkins-build-log-ai-analysis.md) 결정 10 |
| **AI 전송 상한 128 KiB의 적정값 미검증** | 실측 로그 최대(28.5 KB)의 4.5배로 잡았을 뿐 실사용 분포를 다 본 것은 아니다([ADR-0018](adr/0018-jenkins-build-log-ai-analysis.md) 결정 3). 넘으면 조용히 잘리지 않고 에러 앵커 추출로 떨어지므로 안전하게 실패하지만, 그 폴백이 실제로 얼마나 자주 발동하는지 모른다. `mode`가 `ANCHORED`·`TAIL`로 내려간 빈도를 보고 조정한다 | P3 | [ADR-0018](adr/0018-jenkins-build-log-ai-analysis.md) 결정 3 |
| **AI 서비스의 내부 키 미설정이 '전부 허용'이 됨** | `core/security.py`의 `verify_internal_api_key`가 `hmac.compare_digest(헤더, settings.internal_api_key)`만 비교한다. `INTERNAL_API_KEY`가 미설정이면 `""`가 되고 **빈 헤더가 통과**한다. Spring은 같은 함정을 실측 후 막아 뒀다(`InternalApiKeyFilter.isValidKey` — 미설정이면 전부 거부). AI 파트에 알렸다 | P2 | [ADR-0018](adr/0018-jenkins-build-log-ai-analysis.md) 실측 |
| **AI 서비스가 Windows 로컬에서 문서대로 기동되지 않음** | `python -m uvicorn main:app`으로 띄우면 psycopg async pool이 `ProactorEventLoop`를 거부해 DB 연결이 무한 실패한다. `main.py`가 `WindowsSelectorEventLoopPolicy`를 설정하지만 **uvicorn이 자기 루프를 먼저 만들어 무효화**된다. `asyncio.run(server.serve(), loop_factory=SelectorEventLoop)` 런처로 우회했다. 운영은 Docker(Linux)라 드러나지 않는다 | P3 | `ai/docs/review/README.md` 기동 절차 |
| **연동 상태 응답에 주입된 job 수 없음** | `GET /jenkins/jobs`로는 주입 현황을 볼 수 있으나 `GET /jenkins/connection` 응답에는 없다. 연동 성공이 알림 동작을 보장하지 않으므로, 연동 화면만 보는 사용자는 "연동했는데 알림이 안 온다"의 원인을 알 수 없다 | P2 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) |

## ⚠️ 보류/조율 (지금 갈등이거나 미정인 것)

방향이 안 정해진 것. 해결되면 ADR로 승격.

| 항목 | 쟁점 | 옵션 | 상태 |
|---|---|---|---|
| 외부 도구 AT/RT 암호화 방식 | 구현은 `AES/GCM/NoPadding` + 환경변수 키로 확정됐으나 ADR 기록이 없다. 키 교체 절차도 미정 | — | **사후 ADR 필요** |
| 외부 refresh token 폐기 정책 | 연동 해제·만료 시 외부 RT를 어떻게 폐기할지 | — | 미정 |
| provider별 OAuth scope | provider마다 필요한 최소 scope가 다름. 과도한 scope 요청은 권한 리스크 | — | 미정 |
| 외부 도구 장애 격리 방식 | 한 도구 연동 실패가 대시보드 전체 장애로 전파되지 않아야 한다는 원칙만 있음 | A: 부분 응답 / B: 캐시 fallback / C: 서킷 브레이커 | 미정 |
| ADR-0001·0002 상태 승격 | 두 ADR이 `제안` 상태인데 코드는 이미 그 결정대로 구현됨 | `승인`으로 올릴지 팀 확인 | 미정 |
| 외부 도구 토큰 저장 구조 이원화 | GitLab은 `external_oauth_tokens`, Notion은 `notion_connections` 별도 테이블을 쓴다. Notion 고유 필드(workspace, bot) 때문이지만 provider가 늘면 판단 기준이 필요 | A: 공통 테이블 + provider별 확장 / B: 현행 유지 | 미정 |
| **도구 토큰의 소유 단위 (사용자 vs 워크스페이스)** | GitLab만 워크스페이스 공용 PAT([ADR-0007](adr/0007-gitlab-project-access-token-for-dashboard.md))이고, Jira는 `external_oauth_tokens`·Notion은 `notion_connection`에 **사용자별**로 저장한다. 팀장이 한 번 연동하면 팀원 전원이 쓰는 방식으로 통일하려면 `JiraApiClient`가 `userId` 대신 `workspaceId`로 토큰을 찾도록 바꿔야 한다. 신규 `WorkspaceToolContextService`는 워크스페이스 공용 토큰을 전제로 이미 만들어 뒀다 | A: 전부 워크스페이스 공용으로 이동 / B: 현행(도구별 제각각) 유지 | **미정 — 각 도구 담당자 조율 필요** |
| **Jira/Notion 라우트에 workspaceId 부재** | GitLab만 `/api/workspaces/{workspaceId}/gitlab/**`이고 Jira는 `/api/jira/boards/{boardId}/**`, Notion은 `/api/v1/notion/**`이다. Jira는 지금 "요청자 본인 토큰으로 호출하므로 볼 수 없는 보드면 Jira가 403" 방식으로 **권한 검사를 Jira에 위임**한다(`JiraApiClient.board()` 주석). 팀장 토큰 공용 방식으로 바꾸면 이 위임이 무너져(팀장이 볼 수 있는 모든 보드에 접근됨) 우리가 직접 검증해야 하고, 그러려면 URL에 `workspaceId`가 필요하다 | A: `/api/workspaces/{workspaceId}/jira/**`로 이동 / B: boardId 소유권을 별도 검증 | **미정 — 위 "토큰 소유 단위"와 함께 결정** |
| 팀원의 비-GitLab 도구 계정 식별 | GitLab은 로그인 수단이라 매핑이 자동이지만, Jira는 팀장 토큰으로 **남의 이메일을 가져올 수 없다**(실측: `/users/search` 39명 전원 `emailAddress` 없음, `/user/email`은 401 `scope does not match`). `read:email-address:jira`는 Forge/Connect 앱 전용이고 3LO 앱은 쓸 수 없다. `/myself`는 본인 이메일을 준다 | A: 팀원도 Jira OAuth 1회 → `/myself`로 `accountId` 확보(토큰은 버림) / B: 후보 목록에서 팀원이 직접 선택 / C: 매핑 안 함(개인 단위 조회 포기) | **미정 — A가 구현이 가장 적고 정확도 100%** |
| 연동 구현 방식 이원화 | GitLab은 Spring Security OAuth2 Client + 세션, Notion은 직접 구현 + 암호화 쿠키([ADR-0003](adr/0003-notion-oauth-cookie-based-flow.md)). 각 결정은 기록됐으나 **새 provider가 어느 쪽을 따를지** 기준이 없다 | A: Notion 방식으로 통일 / B: GitLab 방식으로 통일 / C: provider 특성에 따라 선택 | 미정 |
| 토큰 갱신 전략 이원화 | GitLab은 만료 5분 전 사전 갱신, Notion은 401 기반 사후 갱신([ADR-0004](adr/0004-notion-token-refresh-on-401.md)). Notion은 provider가 만료 시각을 주지 않아서였지만 통일 여부는 미정 | A: 통일 / B: provider 응답에 따라 선택 | 미정 |
| 토큰 암호화 구현 이원화 | `OAuthTokenCipher`(GitLab)와 `AesGcmNotionTokenCipher`(Notion)가 별개다. 후자만 목적별 AAD와 버전 접두사를 쓴다 | A: Notion 구현으로 통일 / B: 현행 유지 | 미정 |
| `users.role` 타입 | `String`이라 값 집합 검증 지점이 없다. 권한이 늘면 오타가 런타임까지 통과 | A: enum 전환 / B: 현행 유지 | 미정 |
| 연동 예외의 HTTP 매핑 | `GitLabIntegrationException`·`OAuthTokenException`에 `GlobalExceptionHandler` 전용 핸들러가 없어 500으로 나간다. Notion 예외는 502/503/409로 매핑돼 있어 일관되지 않다 | A: GitLab도 502 매핑 / B: 공통 연동 예외 도입 | 미정 |
| GitLab 설정 경로 이원화 | `spring.security.oauth2.client`와 `integration.gitlab`이 client-id/secret을 각각 참조한다. 같은 환경변수지만 설정 지점이 둘이어서 한쪽만 바꾸면 어긋난다 | A: 통합 / B: 현행 유지 | 미정 |
| **`/internal/**` 경로가 API 규약과 어긋남** | [`conventions/api.md`](conventions/api.md) 「예외 경로」는 *"`/api/` 접두사를 쓰지 않는 경로는 프레임워크·운영 도구가 정한 것뿐"* 이고 *"새 엔드포인트를 이 목록에 추가하지 않는다"* 라고 못 박는다. 그런데 192/195가 만든 `/internal/ai-review/callbacks`·`/internal/ai-review/jobs/*/gitlab-credential`이 그 표에 없고, 165의 `/internal/jenkins-analysis/callbacks`도 같은 계열로 붙었다(경로 소유자는 AI 서비스이고 JWT가 아니라 내부 키로 인증한다). **코드가 규약을 앞질러 간 상태다** — 규약을 고칠지, 경로를 `/api/internal/**`로 옮길지 미정. 규약 파일은 임의로 고치지 않았다 | A: 「예외 경로」에 `/internal/**`을 내부 호출 계열로 추가 / B: `/api/internal/**`로 이동(양쪽 서비스 동시 변경) / C: 현행 유지 | **미정 — 규약 소유자와 조율 필요** |
| **AI 서비스 DB의 로그 보관 기간** | Jenkins 분석 요청은 콘솔 로그 전문을 `ai_job.target`에 남긴다 — worker가 재시도할 때 다시 읽어야 하는 그쪽의 의도된 설계다([ADR-0018](adr/0018-jenkins-build-log-ai-analysis.md) 결정 4). 그런데 `DELETE`가 없어 **무기한** 남는다. 재시도는 분 단위이므로 재시도 근거가 무기한 보관까지 정당화하지는 않는다. MR 리뷰도 같은 표를 쓰므로 Jenkins만의 문제가 아니다 | A: TTL 배치로 `target`만 비운다 / B: 완료된 job의 `target`을 콜백 시점에 비운다 / C: 현행 유지 | **미정 — AI 파트와 조율 필요** |

## 📋 분류 필요

기존 `docs/`에서 새 구조로 옮길 때 소속이 애매한 것.

| 파일/내용 | 애매한 이유 |
|---|---|
