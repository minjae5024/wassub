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
사용자가 연동한 외부 도구 쪽 계정. `provider_id`로 식별한다.
_Avoid_: 계정 (수식어 없이 쓰지 말 것)

## 외부 도구 연동

**연동 (Integration)**:
사용자가 외부 도구 계정을 자기 WASSUB 계정에 연결해 해당 도구의 API 호출 권한을 얻는 것.
로그인 수단이 아니다.
_Avoid_: 소셜 로그인, OAuth 로그인 (연동은 로그인이 아니다)

**Provider**:
외부 도구를 식별하는 대문자 문자열. `external_oauth_tokens.provider`에 저장되며 현재 `GITLAB`, `JIRA`가 있다.
_Avoid_: 벤더, 서비스, 플랫폼

**외부 도구 토큰**:
외부 도구가 발급한 OAuth access/refresh token. DB에 암호화해 저장하며 우리 서비스의 AT/RT와
완전히 별개다. 응답 DTO에 포함하지 않는다.
_Avoid_: 그냥 "토큰" (우리 AT/RT와 혼동됨 — 항상 "외부 도구"를 앞에 붙일 것)

**연결 (Connection)**:
Notion 연동의 저장 단위. provider Notion Workspace·Bot 정보와 암호화된 토큰을 함께 보관하며
WASSUB Workspace당 1개다. GitLab 연동은 "연결"이라 부르지 않는다.
_Avoid_: 세션, 링크

**Attempt**:
Notion OAuth 시작부터 callback까지 유지하는 일회성 시도 정보(state, 사용자 ID,
WASSUB Workspace ID, 복귀 경로, 만료 시각). 암호화된 쿠키에 담기며 callback에서 한 번만 소비된다.
_Avoid_: 세션, 요청 컨텍스트

**재인증 필요 (REAUTH_REQUIRED)**:
토큰을 갱신할 수 없어 사용자가 직접 다시 연동해야 하는 연결 상태.
_Avoid_: 만료, 비활성 (만료는 토큰의 상태, 이건 연결의 상태)

## Notion Workspace 연동

**WASSUB Workspace**:
GitLab 프로젝트를 기준으로 생성되는 서비스 내부 협업 단위. Notion 연결, 페이지 분류, Database
매핑과 템플릿의 소유 키는 `workspace_id` 또는 의미를 분명히 한 `service_workspace_id`다.
_Avoid_: NotionTeam, Notion 팀, provider Workspace

**provider Notion Workspace**:
Notion OAuth 응답의 `workspace_id`로 식별되는 외부 협업 공간. 연결 Entity에서는 WASSUB 소유 키와
구분하기 위해 `workspaceId`에 보관하고 문서에서는 항상 `provider` 또는 `Notion`을 붙인다.
_Avoid_: Workspace (수식어 없이 쓰지 말 것), serviceWorkspaceId

**Workspace OWNER**:
WASSUB Workspace의 관리 역할. Notion OAuth 시작·재연결·해제와 페이지·Database·템플릿 변경을
수행할 수 있다. Notion 전용 역할이 아니다.
_Avoid_: Notion OWNER, 관리자, 팀장

**Workspace MEMBER**:
WASSUB Workspace의 일반 역할. 같은 Notion 연결과 저장 상태를 조회·사용하지만 연결이나 설정을
변경할 수 없다. Notion 전용 멤버십을 별도로 만들지 않는다.
_Avoid_: NotionTeamMember, Notion MEMBER, 게스트

**Database 목적 (Purpose)**:
Workspace가 준비하는 네 고정 Notion Database 구분. 선언 순서는 `MEETING`, `DAILY_SCRUM`,
`DECISION`, `TROUBLESHOOTING`이며 상태 조회도 이 순서를 사용한다.
_Avoid_: 카테고리 (페이지 favorite·important 분류와 혼동)

**저장 템플릿 (Stored Template)**:
`notion_template_settings`에 실제 저장된 purpose별 Markdown 설정. 행이 없으면 미설정이며 서비스
기본 템플릿을 합성해 반환하지 않는다.
_Avoid_: 기본 템플릿, DEFAULT 템플릿, Notion 템플릿 페이지

**참여 후보 (Workspace Member Candidate)**:
워크스페이스 **생성 시점**에 발견한 GitLab 프로젝트 멤버의 스냅샷. `workspace_member_candidates`의
한 행이며, 아직 로그인 후 명시적으로 참여하지 않은 사람이다. 이후 GitLab 쪽 멤버 변경과
재동기화되지 않는다.
_Avoid_: 멤버 (워크스페이스 멤버와 혼동됨 — 후보는 아직 참여자가 아니다)

**워크스페이스 도구 연결 (Workspace Tool Connection)**:
워크스페이스 하나와 GitLab 프로젝트 하나를 유일하게 묶는 `workspace_tool_connections`의
한 행. GitLab 프로젝트 ID(`external_project_id`)가 연결 키이고, namespace는 표시용
스냅샷일 뿐 연결 키가 아니다.
_Avoid_: 문맥 없이 "연결"만 쓰기 (위 "연결(Connection)"은 **WASSUB 워크스페이스 1개 ↔
Notion 워크스페이스 1개**를 가리키는 별개 개념이다 — 이건 **WASSUB 워크스페이스 1개 ↔
GitLab 프로젝트 1개**를 가리킨다)

**GitLab Project Webhook**:
워크스페이스의 GitLab 프로젝트에서 WASSUB 수신 주소로 이벤트를 보내도록 등록한 webhook.
워크스페이스당 하나이며, ID·callback base URL·수신 검증 secret은 해당 워크스페이스 도구
연결에 속한다. 이벤트 payload나 전달 이력 자체를 뜻하지 않는다.
_Avoid_: 웹훅 (문맥 없이 쓰지 말 것), 이벤트 로그

**setup ticket**:
GitLab 프로젝트 발견부터 워크스페이스 생성까지, 사용자의 GitLab access token을 임시로
들고 다니는 일회용 식별자. Redis에 암호화된 GitLab AT와 함께 보관되며, 워크스페이스
생성 시 조회 즉시 삭제되어 한 번만 쓰인다. **로그인 시 워크스페이스에 참여하지 않은
사용자에게만** 발급되어 `/auth/callback?...&setupTicket=`으로 전달된다(TTL 5분).
_Avoid_: (OAuth) code (로그인용 일회용 코드와는 용도가 다르다 — code는 WASSUB 로그인,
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
각 사용자 EC2 안의 도커에서 동작하는 Jenkins가 **빌드 완료(성공/실패)**를 WASSUB 서버로
밀어보내는 웹훅. 주입 엔드포인트가 `event=finalized` 고정이라 **FINALIZED 완료 1건만** 오고,
진행 중(단계) 상태는 오지 않는다. WASSUB가 Jenkins API를 직접 호출하지 못하는(사용자 EC2 접근
제한) 환경에서, **Jenkins → WASSUB 방향**으로 알림을 받는다. 라우팅 키는 URL에 박힌
`workspaceId`(`/api/workspaces/{id}/jenkins/webhook/{secret}`)이며, 별도 매핑 테이블 없이 동작한다.
단 경로 토큰 검증 필수. 성공/실패 상태는 GitLab Commit Status에도 동시에 기록되어 프론트가
GitLab API로도 조회할 수 있다. 로그 본문은 전달하지 않고 `logUrl`만 싣는다
([`flows/jenkins-integration.md`](flows/jenkins-integration.md)).
_Avoid_: GitLab Pipeline 웹훅(Jenkins를 쓰면 GitLab 자체 CI가 아니라 Pipeline Hook은
발생하지 않는다), CI/CD 웹훅(출처가 GitLab인지 Jenkins인지 명시할 것)

**빌드 로그 AI 분석 (Build Log AI Analysis)**:
실패한 Jenkins 빌드의 콘솔 로그를 AI 서비스에 보내 원인·수정안을 받아 3단 상세 카드에 보여주는
기능. **사용자가 버튼을 눌러야 시작되고, 전송될 본문 전문을 확인해 동의해야 전송된다** —
자동으로 일어나지 않는다([ADR-0018](adr/0018-jenkins-build-log-ai-analysis.md)). AI가 돌려주는
본문은 `aiAnalysis`로 부르고, 보낼 로그 본문은 계약 필드명을 따라 `logSnippet`으로 부른다
(전문이든 잘라낸 것이든 같은 이름이다).
_Avoid_: "AI 요약"(요약뿐 아니라 근본 원인·수정안을 함께 준다), "로그 정제"(우리는 실명·비밀값을
지우지 않는다 — 지운다는 뜻으로 읽힌다), "MR 리뷰"(같은 표·같은 상태 기계를 쓰지만 다른 job type이다)

**PAT (Project Access Token)**:
워크스페이스마다 1개씩 발급되는 GitLab **프로젝트 단위** access token. 워크스페이스 생성
시 자동 발급되어 `workspace_tool_connections`에 암호화 저장되고, GitLab 대시보드 조회가
사용자 OAuth 토큰 대신 이 토큰을 쓴다. scope는 `api`·`self_rotate`, 만료는 21일이며
OWNER만 수동 rotate할 수 있다 ([ADR-0007](adr/0007-gitlab-project-access-token-for-dashboard.md)).
_Avoid_: (사용자) AT/RT (이건 WASSUB 서비스 JWT다), Personal Access Token (GitLab의 개인
토큰은 사용자 단위이고 이건 프로젝트 단위다), setup ticket (그건 온보딩용 임시 식별자다)
