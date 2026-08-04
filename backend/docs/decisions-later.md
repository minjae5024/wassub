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
| Jenkins 웹훅 payload 스키마 확정 | Notification Plugin / Generic Webhook Trigger / Pipeline post 직접 호출 중 어느 것을 표준으로 쓸지 정해지지 않았다. 표준이 정해지면 `JenkinsWebhookReceiver`의 payload 매핑을 고정한다 | P2 | [flows/jenkins-integration.md](flows/jenkins-integration.md) |
| Jenkins 웹훅 자동 등록 | 현재는 Jenkins 잡에 웹훅 URL·토큰을 수동 설정한다고 가정한다. 워크스페이스 설정 시점에 SSAGY가 Jenkins에 웹훅을 자동 등록하는 흐름이 필요 | P3 | [flows/jenkins-integration.md](flows/jenkins-integration.md) |
| Jenkins 빌드 ↔ GitLab MR/커밋 매핑 | Jenkins payload에 GitLab projectId/SHA를 포함시키면 "이 빌드가 어느 MR에 대한 것인지" 연결할 수 있다. 현재는 workspaceId까지만 연결 | P3 | [flows/jenkins-integration.md](flows/jenkins-integration.md) |
| **Jenkins 플러그인 설치 경로 미검증** | 실측 환경(notification 1.18 기설치)에서 `installNotificationPlugin` 분기가 실행되지 않았다. `uc.updateAllSites()` 호출을 포함하므로 소요 시간과 실패 모드가 확인되지 않았다. 깨끗한 Jenkins 인스턴스에서 검증해야 한다 | P1 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) |
| **Jenkins Groovy 스크립트 내부 실행 실패 미검증** | 2026-07-31 실측으로 플러그인 설치 분기(`plugin=installed`)와 인증·연결 실패(502) 경로는 확인됐으나, 인증 통과 후 스크립트 내부(Credential upsert 등)에서 예외가 나는 경우는 재현하지 못했다. 재현하려면 읽기는 되지만 admin 권한은 없는 Jenkins 계정이 필요한데 지금 없다. `parseScriptResult`의 `SIXMEN_RESULT:` 누락 시 `scriptFailed()` 처리는 코드 검토로는 정상이나 라이브 실행 확인은 아니다 | P3 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) |
| **Jenkins 연동 부분 실패 시 부작용 잔존** | `connect()`에서 플러그인 설치가 성공한 뒤 Credential 등록이나 DB 저장이 실패하면, Jenkins에는 플러그인이 남고 우리 DB에는 기록이 없다. 보상 트랜잭션이 없어 수동 정리가 필요하다. GitLab 고아 PAT와 같은 유형이다 | P2 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) |
| **Jenkins API 토큰과 비밀번호 구분 없음** | 비밀번호를 입력하면 연결 검증(GET)은 통과하고 플러그인 설치·Credential 등록(POST)에서 CSRF crumb 때문에 403이 된다. 에러 메시지가 "Admin 권한 필요"로 나와 원인을 오인하게 한다 | P2 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) |
| **Jenkins job 목록의 출처와 주입 해제 시 빌드 상태 처리** | 대시보드 job 목록을 `jenkins_build_statuses`(한 번이라도 빌드된 job만)에서 뽑을지, `jenkins_job_injections`(주입한 job 전부)에 상태를 조인할지 미정이다. 후자면 아직 빌드 안 한 job도 "감시 중"으로 보인다. 두 테이블이 `(workspace_id, job_full_name)`으로 같은 키라 조인은 가능하다([ADR-0014](adr/0014-jenkins-build-status-storage.md) 결정 1). 같은 맥락에서 주입을 해제할 때 빌드 상태 행도 지울지 정해야 한다(결정 3에 따라 현재는 남는다). 둘 다 S15P11A502-162 병합 후 판단 | P2 | [ADR-0014](adr/0014-jenkins-build-status-storage.md) |
| **Jenkins 빌드 상태가 낡았을 때의 갱신 정책** | 웹훅이 유실되면(서버 다운, `retries=3` 소진) 저장된 행이 Jenkins 실제 상태보다 뒤처진다. 목록은 `#5 FAILURE`인데 이력 조회는 `#7 SUCCESS`까지 보여주는 어긋남이 생긴다. 이력을 조회할 때 API 결과로 저장 행을 갱신하면 자기 치유가 되지만, 조회가 쓰기를 유발하는 설계가 된다 | P2 | [ADR-0014](adr/0014-jenkins-build-status-storage.md) 결정 2 |
| **Jenkins에서 사라진 job의 고아 행 표시** | job 이름이 바뀌거나 삭제되면 저장된 행이 남고 이력 API는 404가 된다. 목록에서 숨길지, "Jenkins에서 찾을 수 없음"으로 표시할지, 일정 기간 후 정리할지 미정 | P3 | [ADR-0014](adr/0014-jenkins-build-status-storage.md) |
| **SSE 프론트 클라이언트 미구현** | 프론트에 SSE 클라이언트가 아직 없다(`EventSource` 사용처 0건). **네이티브 `EventSource`로 붙이면 안 된다** — 헤더를 실을 수 없어 401이 된다. `fetch` + `ReadableStream`으로 `Authorization: Bearer`를 보내는 방식은 2026-08-03 브라우저 실측으로 동작을 확인했다(CORS preflight 통과, 스트림 버퍼링 없음, 하트비트 수신). 누가 언제 구현할지는 미정 | P2 | [ADR-0009](adr/0009-sse-notification-architecture.md) 결정 2 |
| **Jenkins full name → URL 경로 조립 방향 미구현** | 역방향(경로 → full name)은 173에서 구현·실측했다([ADR-0014](adr/0014-jenkins-build-status-storage.md) 결정 1). 정방향은 아직 없다 — 이력·로그·수동 빌드 API가 `job_full_name`으로 Jenkins를 호출하려면 필요하다. 규칙은 실측으로 정해졌다: 세그먼트별 `Util.rawEncode` 후 `/job/`으로 join하고 `job/`을 앞에 붙인다. **단순 `/`→`/job/` 치환은 멀티브랜치에서 404다.** SaaS라 사용자 Jenkins의 job 구조를 통제할 수 없으므로 폴더·멀티브랜치는 예외가 아니라 기본 가정이다. **이력·로그·수동 빌드 세 티켓의 공통 선행 조건** | P1 | [ADR-0014](adr/0014-jenkins-build-status-storage.md) 결정 1 |
| **Jenkins job 표시 이름에 인코딩이 노출됨** | 저장 키는 `Job.getFullName()`이라 멀티브랜치 브랜치 job은 `repo/feature%2Ffoo` 형태다. 그대로 화면에 쓰면 사용자가 `%2F`를 본다. 저장 없이 유도할 수 있다 — 키를 한 번 더 퍼센트 디코딩하면 `repo/feature/foo`가 되고, `%`는 수동 생성 job 이름에 쓸 수 없어(`checkGoodName`이 거부, 실측) 이 디코딩은 모호하지 않다. 백엔드가 표시용 필드를 함께 줄지, 프론트가 변환할지 미정 | P2 | [ADR-0014](adr/0014-jenkins-build-status-storage.md) 결정 1 |
| **Jenkins·플러그인 버전 다양성 미검증** | 실측은 Jenkins 2.541.3 + notification 1.18 한 조합뿐이다. SaaS라 사용자마다 버전이 다르고 payload 형태·`UrlType.SECRET` 지원 여부가 갈릴 수 있다. 파싱은 모르는 필드를 무시하고 필수값이 없으면 200으로 흘리므로 수신이 깨지지는 않지만, 어느 버전부터 지원한다고 말할 근거가 없다. 최소 지원 버전을 정하고 연동 시 검증할지 미정 | P2 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) |
| **수신 경로 토큰이 예상 못한 예외에서 노출됨** | 전역 예외 핸들러의 catch-all이 요청 경로를 로그에 담으므로, 경로에 검증 토큰을 싣는 수신 엔드포인트는 **`ResponseStatusException`이 아닌 예외가 나면 토큰이 그대로 남는다**. Jenkins 전용 advice(`JenkinsWebhookExceptionHandler`)는 `ResponseStatusException`만 처리한다 — 컨트롤러 단위 advice에 catch-all을 두면 `connect`/`disconnect`가 던지는 `JenkinsApiException`·`ToolContextException`까지 가로채 상태코드 매핑이 깨진다. 근본 해결은 수신 엔드포인트를 별도 컨트롤러로 분리해 catch-all을 안전하게 두는 것. Jira 수신 경로(`/api/jira/webhooks/{token}`)도 같은 문제다 | P2 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) 결정 1 |
| **SSE 연결 종료가 ERROR로 기록됨** | 구독자가 탭을 닫으면 `AsyncRequestNotUsableException`이 전역 핸들러의 catch-all에 걸려 ERROR + 스택트레이스로 남는다. 정상 동작이라 노이즈다. 고치려면 전역 핸들러나 `notification/sse`를 건드려야 해 173에서는 손대지 않았다 | P3 | [ADR-0009](adr/0009-sse-notification-architecture.md) |
| **Jenkins job 주입이 막힌 환경의 폴링 대비책** | 웹훅 경로는 실측으로 성립했으나 job 설정 주입이 불가능한 환경(권한 제한 등)이 나오면 폴링으로 되돌아가야 한다. `jenkins_poll.py`가 측정하려던 그 경로다 | P3 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) |
| **SSE 이벤트 버스 → Redis Pub/Sub 전환** | 현재 `SpringDashboardEventBus`(`ApplicationEvent`)는 단일 JVM 안에서만 동작한다. 인스턴스가 2대 이상이 되면 다른 인스턴스로 이벤트가 가지 않아 그 인스턴스에 연결된 브라우저가 알림을 못 받는다. `DashboardEventBus` 인터페이스를 끼워뒀으므로 `RedisDashboardEventBus` 구현체만 추가하면 발행자·SSE 리스너 코드는 안 바꿔도 된다. 다중 인스턴스 전환 **전에 반드시 선행** | P1 | [ADR-0009](adr/0009-sse-notification-architecture.md) |
| SSE 다중 탭 중복 메시지 처리 | 같은 워크스페이스를 여러 탭에서 열면 탭마다 emitter가 등록돼 같은 메시지가 중복 도달한다. SSE `id` 필드로 프론트가 중복을 잡거나, 한 탭만 연결을 유지하는 전략이 필요 | P2 | [ADR-0009](adr/0009-sse-notification-architecture.md) |
| Jenkins 웹훅 payload 스키마 확정 | ~~Notification Plugin / Generic Webhook Trigger / Pipeline post 직접 호출 중 어느 것을 표준으로 쓸지 정해지지 않았다.~~ **[ADR-0010](adr/0010-jenkins-webhook-url-path-token.md)에서 Notification Plugin + URL 경로 토큰으로 실측·확정됨 — 이 항목은 병합 후 재검토 필요** | P2 | [flows/jenkins-integration.md](flows/jenkins-integration.md) |
| Jenkins 웹훅 자동 등록 | 현재는 Jenkins 잡에 웹훅 URL·토큰을 수동 설정한다고 가정한다. 워크스페이스 설정 시점에 SSAGY가 Jenkins에 웹훅을 자동 등록하는 흐름이 필요 | P3 | [flows/jenkins-integration.md](flows/jenkins-integration.md) |
| Jenkins 빌드 ↔ GitLab MR/커밋 매핑 | Jenkins payload에 GitLab projectId/SHA를 포함시키면 "이 빌드가 어느 MR에 대한 것인지" 연결할 수 있다. 현재는 workspaceId까지만 연결 | P3 | [flows/jenkins-integration.md](flows/jenkins-integration.md) |
| Jenkins Credential 원격 삭제(연동 해제·워크스페이스 삭제 시) | 연동 해제·워크스페이스 삭제는 우리 DB의 `jenkins_connections`만 지우고 Jenkins에 등록된 Credential은 남긴다. 추가 API 호출·실패 처리 비용을 피한 MVP 방침(`JenkinsConnectionService.disconnect`·`JenkinsWorkspaceCleaner`) | P3 | [flows/account-deletion.md](flows/account-deletion.md) |
| **Multibranch 브랜치 job의 재인덱싱 생존 미검증** | 2026-07-31 실측에서 Declarative·Scripted·`properties()` 스텝 모두 주입이 유지됨을 확인했으나, Multibranch 하위 브랜치 job은 측정하지 못했다. 로컬 경로를 SCM remote로 쓴 Multibranch가 브랜치 탐색 단계에서 실패했다(인덱싱은 SUCCESS인데 브랜치가 잡히지 않음). 컨테이너 자체가 `Job`이 아니라는 것만 확인됐다. 재현하려면 접근 가능한 git remote가 필요하다. 브랜치 job은 주입 대상에 포함하되 `recomputed=true`로 표시하고 있으며, 소실되더라도 ADR-0010 결정 13의 DB↔Jenkins 대조가 재주입 경로를 제공한다 | P2 | [ADR-0010](adr/0010-jenkins-webhook-url-path-token.md) |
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
| **Jenkins 빌드 로그 정제 범위** | 실측 로그에 빌드 실행자의 **실명**, ANSI escape(`[8m`), Jenkins 콘솔 노트(`ha:////` base64 블롭)가 섞여 있다. 정제 없이 Mattermost로 보내면 깨진 문자가 노출되고, AI 에러 요약에 넘기면 실명이 외부로 나간다. `loglines=-1`은 상한도 없다 | A: 서버에서 정제 후 저장 / B: `loglines` 상한으로만 제어 / C: 둘 다 | **미정** |

## 📋 분류 필요

기존 `docs/`에서 새 구조로 옮길 때 소속이 애매한 것.

| 파일/내용 | 애매한 이유 |
|---|---|
