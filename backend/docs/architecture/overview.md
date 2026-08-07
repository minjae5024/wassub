# 아키텍처 개요

> 코드를 **어디에** 넣을지에 대한 답.
> **어떻게** 짜는지는 [`../conventions/code.md`](../conventions/code.md) 참조.
> 클래스 단위 구현 디테일은 코드가 진실이다. 이 문서는 경계와 배치만 다룬다.

Spring Boot 4.1 + Java 21. JWT 기반 인증, REST API, PostgreSQL 영속성, Redis(RT 저장).

## 패키지 구조

```
com.sixmen.backend/
├── BackendApplication.java          — @SpringBootApplication 진입점
├── global/                          — 도메인 공통 인프라
│   ├── config/                      — OpenAPI 등 공통 설정
│   ├── exception/                   — 전역 예외 처리
│   ├── response/                    — ApiResponse / ErrorResponse 포맷
│   └── security/                    — Spring Security + JWT
├── auth/                            — 서비스 인증 도메인
│   ├── controller/                  — 로그인·재발급·로그아웃 + GitLab OAuth 로그인 진입,
│   │                                  code 교환 (Api/Controller Swagger 분리)
│   ├── dto/
│   └── service/
├── user/                            — 사용자 도메인
│   ├── domain/
│   ├── repository/
│   └── toolaccount/                 — 외부 도구 계정 연결 (user_tool_accounts, ADR-0005)
│       ├── domain/
│       ├── repository/
│       └── service/
├── integration/                     — 외부 도구 연동
│   ├── oauth/                       — provider 공통: 엔티티·암호화·설정
│   ├── gitlab/                      — GitLab 연동
│   ├── jira/                        — Jira 연동
│   ├── mattermost/                  — Mattermost 연동
│   ├── notion/                      — Notion 연동
│   └── jenkins/                     — Jenkins 빌드 웹훅 수신·주입 (cicd.build 발행)
├── notification/                    — 실시간 알림 인프라 (도구 무관: SSE + 이벤트 버스)
│   ├── event/                       — WorkspaceEvent(sealed) + JiraBoardUpdated·CicdBuildEvent
│   ├── eventbus/                    — DashboardEventBus + SpringDashboardEventBus
│   └── sse/                         — SseController·SseEmitterRegistry·SseEventListener·SseHeartbeatScheduler
├── workspace/                       — GitLab 프로젝트 ↔ 워크스페이스
│   ├── domain/                      — Workspace/WorkspaceMember 등 엔티티
│   ├── repository/
│   ├── service/                     — 생성·참여·접근 상태 조회
│   ├── controller/                  — 생성·참여·접근 상태 조회 + GitLab 프로젝트 발견 진입,
│   │                                  setup ticket 기반 후보 조회
│   ├── dto/
│   └── exception/
└── ai/                              — AI 어시스턴스 기능. 기능마다 하위 패키지로 분리
    └── notice/                      — Mattermost 공지 분석 (첫 AI 기능)
        ├── controller/              — NoticeAnalysisController + NoticeAnalysisApi
        │                              (Api/Controller Swagger 분리)
        ├── domain/                  — NoticeAnalysis 엔티티
        ├── dto/
        ├── event/                   — NoticeSavedEvent (PENDING 저장 커밋 후 비동기 디스패치 트리거)
        ├── client/                  — NoticeAnalysisAiClient (ai 서버 POST /api/v1/notices/analyze 호출)
        ├── config/                  — NoticeAiProperties, NoticeAiRestClientConfig
        ├── repository/
        └── service/                 — NoticeAnalysisService, NoticeAnalysisDispatchListener(별도 빈)
```

### 워크스페이스 도메인

`workspace/`는 GitLab 프로젝트 하나와 WASSUB 워크스페이스 하나를 연결하고, 실제 참여자와
GitLab에서 발견한 미참여 후보를 분리해 관리한다. 워크스페이스 생성은 `integration/gitlab/`이
제공하는 프로젝트 발견·재검증(`GitLabProjectDiscoveryService`)과 setup ticket
(`GitLabSetupAuthorizationService`)에 의존한다 — GitLab 관련 호출은 여전히 `integration/gitlab/`
안에서만 하고, `workspace/service/`는 그 결과만 받아 워크스페이스 데이터로 저장한다.
용어는 [`../CONTEXT.md`](../CONTEXT.md#워크스페이스), 흐름은
[`../flows/workspace-setup.md`](../flows/workspace-setup.md), 스키마는
[`../erd.md`](../erd.md) 참조.


### 외부 도구 연동 구조

새 provider를 추가할 때 따르는 배치다.

| 위치 | 책임 |
|---|---|
| `integration/oauth/` | provider 공통. `ExternalOAuthToken` 엔티티, `OAuthTokenCipher`(AES-GCM), 키 설정 |
| `integration/{provider}/client/` | 외부 API 호출만. 응답을 record로 매핑하고 실패는 provider 전용 예외로 감싼다 |
| `integration/{provider}/handler/` | Spring Security OAuth2 콜백 후처리 (토큰 저장·검증) |
| `integration/{provider}/service/` | 저장된 토큰의 유효성 판단과 갱신 |

- 외부 HTTP 호출은 **client 클래스 안에서만** 한다. handler·service는 client를 통해 호출한다.
- 토큰 암호화는 `integration/oauth/`의 공통 컴포넌트를 쓴다. provider별로 만들지 않는다.
- Self-hosted라 provider URI가 표준(`gitlab.com` 등)과 다르다. 설정값을 하드코딩하지 않고
  `integration.{provider}.*`로 주입받는다.
- **OAuth 인가 시작 엔드포인트는 `integration/{provider}/`에 두지 않는다.** 목적(로그인,
  워크스페이스 생성용 발견 등)을 가진 소비 도메인(`auth/`, `workspace/`)이 각자 소유한다.
  `integration/{provider}/`에는 handler·service·client만 있다 — Spring Security의
  성공/실패 핸들러가 세션의 목적(purpose)으로 분기해 각 도메인의 후속 처리로 넘긴다
  ([`../flows/gitlab-integration.md`](../flows/gitlab-integration.md)).
- Jira의 cloudId·사이트 URL·웹훅 상태는 `JiraConnectionDetail`에 두고 토큰은 `ExternalOAuthToken`에 저장한다.
- Jira에서만 사용하는 캐시와 웹훅 상태 타입은 `integration/jira/` 아래에 둔다.

### Notion 연동의 내부 구조

Notion은 외부 서비스 연동이라는 성격에 맞춰 `integration/notion/` 아래에 둔다.
다만 위의 일반적인 provider 배치와 다른 내부 구조를 가진다.
GitLab과 달리 **Spring Security OAuth2 Client를 쓰지 않고 OAuth 흐름을 직접 구현**하기
때문이다. 그래서 `domain/`, `security/`, `config/`, `repository/`가 따로 있다.

| 위치 | 책임 |
|---|---|
| `integration/notion/domain/` | Attempt·연결 상태 등 규칙을 가진 값·엔티티 |
| `integration/notion/security/` | 토큰 암호화(목적별 AAD), Attempt 쿠키 인코딩·소비 |
| `integration/notion/service/` | OAuth 시작·callback, 토큰 갱신, API 호출 조율 |
| `integration/notion/client/` | Notion HTTP 호출과 실패 분류 enum |
| `integration/notion/config/` | 프로퍼티 바인딩과 수동 빈 조립 |

- `integration/notion/service`의 클래스 다수가 `@Service`가 아니라 **`config/`에서 수동 조립**된다.
  `Clock`·`SecureRandom` 같은 경계를 주입해 테스트 가능하게 만드는 방식이다.
- 두 연동이 구조·토큰 저장 방식·예외 매핑에서 다르다. 통합 여부는 미결정
  ([`../decisions-later.md`](../decisions-later.md)).

### AI 어시스턴스 도메인

`ai/`는 여러 개별 AI 기능(공지 분석, 향후 Jenkins 빌드 에러 요약·GitLab MR 리뷰 제안 등 —
[`../project-overview.md`](../project-overview.md) 참조)을 묶는 상위 패키지다. 각 기능은
`integration/{provider}/`와 같은 방식으로 `ai/{기능}/` 하위 패키지를 갖고, 그 안에서
controller/domain/dto/repository/service로 도메인 응집한다. 새 AI 기능을 추가할 때
`ai/controller`, `ai/service`처럼 레이어를 최상위에 평평하게 두지 않는다 — 기능이 늘면
서로 무관한 코드가 같은 폴더에 섞인다.

- **`ai/notice/`** (Mattermost 공지 분석, 첫 AI 기능): Mattermost Outgoing Webhook을
  `integration/mattermost/webhook/outgoing/`가 수신하면, `NoticeAnalysisService.receiveNotice()`가
  `PENDING`으로 저장하고 커밋 이후 `NoticeAnalysisDispatchListener`가 ai 서버
  (`POST /api/v1/notices/analyze`)에 분석을 위탁한다. **LLM 호출은 이 패키지에 없다** — 실제
  분석은 저장소 루트의 독립 실행 Python(FastAPI) 서버 `ai/`가 담당하고, 그 서버가 분석 결과를
  `PATCH /api/ai/notices/{id}`로 반환한다. `NoticeAnalysisController`는 이 PATCH 콜백 수신과
  프론트 조회(`GET`)만 제공한다 — 생성은 REST 엔드포인트가 아니라 webhook 수신 시점에
  `NoticeAnalysisService`가 직접 수행한다.
  > **이름이 겹친다**: 백엔드 패키지 `com.sixmen.backend.ai`와 저장소 루트 폴더 `ai/`(Python
  > 서버)는 서로 다른 물건이다. 전자는 Spring Boot 안의 "분석 결과 저장소" 역할만 하고,
  > 후자가 실제 AI 어시스턴스 기능(GMS 게이트웨이 호출 등)을 구현한다.
- **`ai/buildlog/`** (Jenkins 빌드 로그 실패 분석): 사용자가 3단 상세에서 버튼을 눌러 시작한다.
  **기능이 두 패키지로 갈려 있다** — Jenkins REST 호출과 로그 처리는 `integration/jenkins/`에,
  AI 파트와의 계약(job type 문자열, `target` 필드 이름, 상태 기계, 콜백 수신, 결과 DTO)은 여기에
  둔다. 작업자 경계와 같다. 작업 표는 `ai/review/`의 `ai_review_jobs`를 job type으로 공유하고
  ([`../ERD.md`](../ERD.md#ai_review_jobs)), 조회 리포지토리만 이 패키지에 따로 둬서 MR 리뷰 소유
  파일을 건드리지 않는다. 결정 근거는
  [`../adr/0018-jenkins-build-log-ai-analysis.md`](../adr/0018-jenkins-build-log-ai-analysis.md),
  흐름은 [`../flows/jenkins-integration.md`](../flows/jenkins-integration.md) 참조.
- **인증**: `PATCH /api/ai/notices/{id}`는 AI 서버가 호출하므로 JWT가 아니라
  `X-Internal-Api-Key` 헤더(`InternalApiKeyFilter`)로 검증한다. 같은 경로의 `GET`은 프론트가
  JWT로 호출한다 — 경로 전체가 아니라 **메서드 단위로** `SecurityConfig`의 접근 규칙을 좁혀서,
  경로 문자열만으로 열면 GET까지 함께 뚫리는 것을 막는다. backend → ai 호출(`POST`)은 반대
  방향의 별도 키(`INTEGRATION_AI_API_KEY`)를 쓰며 ai 서버 쪽에서 검증한다.
- 스키마는 [`../ERD.md`](../ERD.md#notice_analyses) 참조. 시퀀스는
  [`../flows/notice-analysis.md`](../flows/notice-analysis.md) 참조. AI 서버(Python) 쪽
  설계·구현 기록은 이 저장소가 아니라 [`../../../ai/docs/README.md`](../../../ai/docs/README.md)에
  있다 — backend 관점에서 바뀌지 않는 한 여기서 복제하지 않는다.

### 배치 규칙

- **글로벌/도메인 분리**: 공통 인프라는 `global/`, 비즈니스 도메인은 도메인별 패키지.
- 도메인 내부는 기술 레이어가 아닌 **도메인 응집**으로 묶는다
  (`auth/` 안에 controller + service + dto가 함께).
- 새 도메인은 `global/`이 아니라 최상위 패키지로 추가한다.

대시보드, 인프라, 스크럼 기능은 요구사항 확정 후 별도 모듈로 추가한다. **알림은 `notification/`
으로 이미 구현됐다**(도구 무관 SSE + 이벤트 버스, Jira·Jenkins가 발행 — [`../flows/sse-notification.md`](../flows/sse-notification.md)).
AI 기능은 공지 분석(`ai/notice/`)부터 시작됐다 — 배치 규칙은 위 "AI 어시스턴스 도메인" 참조.
(최종 목표 기능은 [`../project-overview.md`](../project-overview.md) 참조.)



## 인증 구조

인증은 두 경로로 나뉜다. **API 인가는 JWT, OAuth2 흐름은 세션**이다
([ADR-0001](../adr/0001-authentication-and-oauth-state.md)).

### 보호 엔드포인트 요청 경로

```
[클라이언트] Authorization: Bearer <AT>
   ▼
[SecurityFilterChain]
   ├─ JwtAuthenticationFilter  (서명·만료 검증 → type=access 확인 → SecurityContext 설정)
   └─ (인증 실패 시) SecurityContext 비우고 다음 필터로 패스
   ▼
[Controller] — @AuthenticationPrincipal Long userId 로 접근
   └─ 인증 안 됨 → JsonAuthenticationEntryPoint (401 ErrorResponse)
```

- `JwtAuthenticationFilter`는 **DB를 재조회하지 않고** 클레임으로 Authentication을 만든다.
  사용자 삭제/권한 즉시 회수가 필요해지면 DB 조회로 전환해야 한다
  ([decisions-later.md](../decisions-later.md)).
- 세션 정책은 `IF_REQUIRED`로 고정한다. OAuth2 흐름 동안만 세션을 사용한다.

### 컴포넌트 경계

| 위치 | 책임 |
|---|---|
| `global/security/` | 필터 체인 조립, JWT 발급·검증, 인증 실패 응답 변환, `PasswordEncoder` 빈 |
| `global/response/` | `ApiResponse<T>` / `ErrorResponse` 공통 포맷 |
| `global/exception/` | `@RestControllerAdvice` 전역 매핑 (400 / 401 / 503 / 500) |
| `auth/` | 회원가입·로그인·재발급·로그아웃. RT를 Redis에 저장·rotation |
| `user/` | `User` 엔티티와 조회 |
| `integration/` | 외부 도구(GitLab 등) OAuth 연동과 토큰 보관 |

> 클래스 목록과 시그니처는 코드와 Swagger가 진실이다. 여기에 복제하지 않는다.




### 로컬 실행 구성

- **PostgreSQL 15-alpine**, **Redis 7-alpine** (`compose.yml`). 실행 절차는
  [`../usage.md`](../usage.md) 참조.
- `infra/docker-compose.infra.yml`은 backend 작업에서 수정하지 않는다.

### SSAFY 환경 제약

- 별도 AWS 계정 없이 EC2 1대 (`t3.xlarge`, IP + `.pem` 키)로 배포 및 모니터링 환경 구성.
- 제공 도구: Self-hosted GitLab/Mattermost, Jira, Jenkins, Notion.
- 배포·에이전트 설치 절차를 단순하게 유지한다.


## GitLab dashboard 읽기 API

`integration/gitlab/` 아래에 OAuth/프로젝트 발견과 분리된 dashboard read 계층을 둔다.

| 위치 | 책임 |
|---|---|
| `integration/gitlab/controller/GitLab*DashboardController` | `/api/workspaces/{workspaceId}/gitlab/**` 경로 노출, query record 검증, `ApiResponse` 반환 |
| `integration/gitlab/controller/GitLab*DashboardApi` | Swagger 그룹 문서화와 endpoint 계약 분리 |
| `integration/gitlab/service/WorkspaceGitLabContextService` | 워크스페이스 존재 여부, 멤버십, GitLab 연결, 외부 도구 AT 해석 |
| `integration/gitlab/service/GitLab*DashboardService` | endpoint use case 조합, 기본 page/size 결정, mapper 위임 |
| `integration/gitlab/service/mapper/GitLab*DashboardMapper` | raw client record -> service DTO 변환 |
| `integration/gitlab/client/GitLab*DashboardClient` | GitLab HTTP 호출, pagination header 읽기, provider 오류 안전 매핑 |
| `integration/gitlab/service/dto/dashboard/**` | 외부 응답과 분리된 공개 dashboard DTO 계약 |

- 모든 dashboard 요청은 `workspaceId`만 받으며 GitLab project id는 `workspace_tool_connections.external_project_id`에서만 읽는다.
- GitLab HTTP 호출은 dashboard client 안에서만 수행하고, service와 controller는 raw provider body나 access token을 다루지 않는다.
- Merge Request 상세/changes 경로는 GitLab 전역 `id`가 아니라 프로젝트 내부 `iid`를 사용한다.
- 상세 흐름은 [`../flows/gitlab-dashboard.md`](../flows/gitlab-dashboard.md)에 따로 정리한다.
