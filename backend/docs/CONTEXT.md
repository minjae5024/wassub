# CONTEXT — 도메인 용어집

이 프로젝트에서 각 개념을 **어떤 단어로 부를지** 확정한다.
우리 서비스와 외부 도구(GitLab·Jira·Mattermost·Jenkins·Notion) 양쪽에 같은 이름의 개념이
있어 혼동되는 것들이 대상이다.

> `_Avoid_`는 코드 리뷰에서 기계적으로 판단할 수 있어야 한다
> ("이 단어는 `_Avoid_`에 있으니 바꿔주세요"로 끝나야 함).
> 형식은 [`templates/context.md`](templates/context.md) 참조.

## 사용자

**서비스 사용자**:
우리 시스템에 가입한 사용자. `users` 테이블의 레코드이며, 코드에서는 `userId` 또는
`service_user_id`로 참조된다.
_Avoid_: 회원, 계정 (외부 도구 계정과 혼동)

**외부 계정**:
사용자가 연동한 외부 도구 쪽 계정. `external_oauth_tokens.provider_id`로 식별한다.
_Avoid_: 계정 (수식어 없이 쓰지 말 것)

**도구 계정 (Tool Account)**:
SSAGY 내부 사용자(`users.id`)와 외부 도구 사용자를 연결하는 `user_tool_accounts`의 한 행.
`(provider, instance_id, provider_user_id)`로 유일하게 식별하며, GitLab 로그인은 이 값으로
기존 내부 사용자를 찾거나 새로 만든다 ([ADR-0005](adr/0005-gitlab-id-based-login-no-password.md)).
외부 도구 토큰(`external_oauth_tokens`)과는 별개다 —
도구 계정은 "누구인지" 연결이고, 외부 도구 토큰은 "그 사람 대신 API를 호출할 권한"이다.
_Avoid_: 외부 계정 (도구 계정은 로그인 식별용, 외부 계정은 연동 토큰 문맥)

**instance_id**:
같은 provider가 여러 인스턴스로 존재할 수 있어 도구 계정을 유일하게 만드는 보조 키
(GitLab self-hosted: `lab.ssafy.com`). provider 하나에 인스턴스가 하나뿐이어도 항상 필요하다.
_Avoid_: 테넌트, workspace (Notion의 워크스페이스, 그리고 아래 "워크스페이스"(SSAGY 프로젝트 방)와도 다른 개념)

## 외부 도구 연동

**연동 (Integration)**:
사용자가 외부 도구 계정을 자기 SSAGY 계정에 연결해 해당 도구의 API 호출 권한을 얻는 것.
**GitLab은 예외다** — GitLab은 SSAGY의 로그인 수단 자체이므로 "GitLab 연동"이라 부르지 않는다
(→ 위 "도구 계정"). Notion 등 다른 도구는 여전히 로그인과 무관한 연동이다.
_Avoid_: (Notion 등에 한해) 소셜 로그인, OAuth 로그인

**Provider**:
외부 도구를 식별하는 대문자 문자열. `user_tool_accounts.provider`(로그인/도구 계정 식별)와
`external_oauth_tokens.provider`(연동 토큰 식별) 양쪽에 쓰이며 현재 `GITLAB`뿐이다.
_Avoid_: 벤더, 서비스, 플랫폼

**외부 도구 토큰**:
외부 도구가 발급한 OAuth access/refresh token. DB에 암호화해 저장하며 우리 서비스의 AT/RT와
완전히 별개다. 응답 DTO에 포함하지 않는다.
_Avoid_: 그냥 "토큰" (우리 AT/RT와 혼동됨 — 항상 "외부 도구"를 앞에 붙일 것)

**연결 (Connection)**:
Notion 연동의 저장 단위. SSAGY 워크스페이스 하나가 공유하는 Notion 워크스페이스·Bot
정보와 암호화된 토큰을 함께 보관하며, SSAGY 워크스페이스당 1개다. OWNER가 연결·재연결·
해제하고 MEMBER는 같은 연결을 조회하고 사용한다. GitLab 연동은 "연결"이라 부르지 않는다.
_Avoid_: 세션, 링크

**Attempt**:
Notion OAuth 시작부터 callback까지 유지하는 일회성 시도 정보(state, 사용자 ID, SSAGY
워크스페이스 ID, 복귀 경로, 만료 시각). 암호화된 쿠키에 담기며 callback에서 한 번만
소비된다. callback에서는 시작한 사용자가 여전히 해당 워크스페이스 OWNER인지 다시 확인한다.
_Avoid_: 세션, 요청 컨텍스트

**재인증 필요 (REAUTH_REQUIRED)**:
토큰을 갱신할 수 없어 사용자가 직접 다시 연동해야 하는 연결 상태.
_Avoid_: 만료, 비활성 (만료는 토큰의 상태, 이건 연결의 상태)

## 워크스페이스

> **주의**: 이 섹션의 "워크스페이스"는 위 "외부 도구 연동"의 Notion 워크스페이스(Notion
> 자체의 tenant 개념, `notion_connections.workspace_id`)와 **다른 개념**이다. 이름이
> 우연히 겹친다 — 문맥 없이 "워크스페이스"라고만 쓰지 말고, 헷갈릴 수 있는 곳에서는
> "SSAGY 워크스페이스" / "Notion 워크스페이스"로 명시한다.

**워크스페이스 (Workspace)**:
GitLab 프로젝트 하나에 대응하는 SSAGY 쪽 활동 단위("방"). `workspaces`의 한 행이며
`ACTIVE`\|`ENDED` 상태를 가진다. GitLab 프로젝트 자체와는 다르다 — GitLab 프로젝트는
외부 도구 쪽 개념이고, 워크스페이스는 그것과 연결된 SSAGY 쪽 개념이다.
_Avoid_: 프로젝트 (GitLab 프로젝트와 혼동됨. 구분 필요 시 "GitLab 프로젝트"라 명시), Notion 워크스페이스와 혼동해서 쓰기

**워크스페이스 멤버 (Workspace Member)**:
실제로 워크스페이스에 참여한 SSAGY 사용자. `workspace_members`의 한 행이며 `OWNER`\|`MEMBER`
역할을 가진다. 최초 연결한 사용자만 `OWNER`이고, 역할은 생성 이후 바뀌지 않는다
([ADR-0006](adr/0006-workspace-role-not-synced-with-gitlab.md)).
_Avoid_: 참여자 단독 사용 (아래 "참여 후보"와 구분 안 됨 — 실제로 참여를 마친 사람만 이 용어를 쓴다)

**참여 후보 (Workspace Member Candidate)**:
워크스페이스 **생성 시점**에 발견한 GitLab 프로젝트 멤버의 스냅샷. `workspace_member_candidates`의
한 행이며, 아직 로그인 후 명시적으로 참여하지 않은 사람이다. 이후 GitLab 쪽 멤버 변경과
재동기화되지 않는다.
_Avoid_: 멤버 (워크스페이스 멤버와 혼동됨 — 후보는 아직 참여자가 아니다)

**워크스페이스 도구 연결 (Workspace Tool Connection)**:
워크스페이스 하나와 GitLab 프로젝트 하나를 유일하게 묶는 `workspace_tool_connections`의
한 행. GitLab 프로젝트 ID(`external_project_id`)가 연결 키이고, namespace는 표시용
스냅샷일 뿐 연결 키가 아니다.
_Avoid_: 문맥 없이 "연결"만 쓰기 (위 "연결(Connection)"은 **SSAGY 워크스페이스 1개 ↔
Notion 워크스페이스 1개**를 가리키는 별개 개념이다 — 이건 **SSAGY 워크스페이스 1개 ↔
GitLab 프로젝트 1개**를 가리킨다)

**GitLab Project Webhook**:
워크스페이스의 GitLab 프로젝트에서 SSAGY 수신 주소로 이벤트를 보내도록 등록한 webhook.
워크스페이스당 하나이며, ID·callback base URL·수신 검증 secret은 해당 워크스페이스 도구
연결에 속한다. 이벤트 payload나 전달 이력 자체를 뜻하지 않는다.
_Avoid_: 웹훅 (문맥 없이 쓰지 말 것), 이벤트 로그

**setup ticket**:
GitLab 프로젝트 발견부터 워크스페이스 생성까지, 사용자의 GitLab access token을 임시로
들고 다니는 일회용 식별자. Redis에 암호화된 GitLab AT와 함께 보관되며, 워크스페이스
생성 시 조회 즉시 삭제되어 한 번만 쓰인다. **로그인 시 워크스페이스에 참여하지 않은
사용자에게만** 발급되어 `/auth/callback?...&setupTicket=`으로 전달된다(TTL 5분).
_Avoid_: (OAuth) code (로그인용 일회용 코드와는 용도가 다르다 — code는 SSAGY 로그인,
ticket은 워크스페이스 생성용 GitLab AT 전달), 세션

## 실시간 알림

**SSE 알림 (SSE Notification)**:
워크스페이스 단위로 열린 단방향 서버→클라이언트 연결(`text/event-stream`)을 통해 외부
도구 이벤트를 브라우저로 실시간 전달하는 기능. `GET /api/workspaces/{id}/sse/events`로
연결을 열고(JWT 인증 + 멤버십 확인), 닫을 때까지 유지한다(장수명). 한 연결에 모든 도구
이벤트가 `type`으로 구분되어 섞여 들어온다.
_Avoid_: WebSocket(우리는 양방향이 아닌 단방향 SSE를 쓴다), Push 알림(모바일/브라우저 푸시와
다르다 — 여기선 열린 페이지 안에서만 동작한다)

**이벤트 버스 (Event Bus)**:
웹훅 발행자(GitLab·Jenkins 리시버)와 SSE 구독 인프라 사이의 중간 매개. 발행자는
`DashboardEventBus.publish(WorkspaceEvent)`만 알고 SSE 인프라를 모른다. 현재 구현은
`SpringDashboardEventBus`(스프링 `ApplicationEvent`, 단일 JVM 안에서만 동작)이며,
다중 인스턴스 전환 시 `RedisDashboardEventBus`(Redis Pub/Sub)로 구현체만 교체한다
([ADR-0009](adr/0009-sse-notification-architecture.md)).
_Avoid_: 메시지 큐(Kafka/RabbitMQ 아님 — 인프라 추가 없이 인메모리로 도는 매개체다),
Pub/Sub(그건 이벤트 버스의 *구현 방식 중 하나*이지 이벤트 버스 자체가 아니다)

**WorkspaceEvent**:
모든 도구 알림의 공통 루트가 되는 sealed interface. SSE 메시지의 JSON 형태
`{ type, workspaceId, occurredAt, data }`로 직렬화되며, `type`으로 도구·이벤트 종류를
구분한다(`gitlab.merge_request`, `cicd.build` 등). **`type`/`data` 스키마는 백엔드-프론트
약속**이고, "어떤 REST API를 칠지"는 프론트가 자기 상태에 맞춰 결정한다(백엔드가 지시하지
않는다). 명세는 [`flows/sse-notification.md`](flows/sse-notification.md)가 갖는다.
_Avoid_: SSE 메시지(그건 전송 단위지 이벤트 타입 자체가 아니다), Payload(`data` 필드 안의
내용을 가리킬 때만 쓴다)

**Jenkins 빌드 상태 웹훅 (Jenkins Build Webhook)**:
각 사용자 EC2 안의 도커에서 동작하는 Jenkins가 빌드 시작/단계/완료/실패를 SSAGY 서버로
밀어보내는 웹훅. SSAGY가 Jenkins API를 직접 호출하지 못하는(사용자 EC2 접근 제한) 환경에서,
**Jenkins → SSAGY 방향**으로 알림을 받는다. 라우팅 키는 URL에 박힌
`workspaceId`(`/api/workspaces/{id}/jenkins/webhooks`)이며, 별도 매핑 테이블 없이 동작한다.
단 토큰 검증 필수. 성공/실패 상태는 GitLab Commit Status에도 동시에 기록되어 프론트가
GitLab API로도 조회할 수 있다. 로그 본문은 전달하지 않고 `logUrl`만 싣는다
([`flows/jenkins-integration.md`](flows/jenkins-integration.md)).
_Avoid_: GitLab Pipeline 웹훅(Jenkins를 쓰면 GitLab 자체 CI가 아니라 Pipeline Hook은
발생하지 않는다), CI/CD 웹훅(출처가 GitLab인지 Jenkins인지 명시할 것)

**PAT (Project Access Token)**:
워크스페이스마다 1개씩 발급되는 GitLab **프로젝트 단위** access token. 워크스페이스 생성
시 자동 발급되어 `workspace_tool_connections`에 암호화 저장되고, GitLab 대시보드 조회가
사용자 OAuth 토큰 대신 이 토큰을 쓴다. scope는 `api`·`self_rotate`, 만료는 21일이며
OWNER만 수동 rotate할 수 있다 ([ADR-0007](adr/0007-gitlab-project-access-token-for-dashboard.md)).
_Avoid_: (사용자) AT/RT (이건 SSAGY 서비스 JWT다), Personal Access Token (GitLab의 개인
토큰은 사용자 단위이고 이건 프로젝트 단위다), setup ticket (그건 온보딩용 임시 식별자다)
