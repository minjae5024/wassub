# ADR-0009: 실시간 알림은 단일 SSE 채널 + 도구 무관 이벤트 버스로 구성한다

- 상태: 수락 (Jira를 첫 소비자로 구현, 2026-07-31)
- 결정일: 2026-07-30
- 관련: [sse-notification](../flows/sse-notification.md), [jenkins-integration](../flows/jenkins-integration.md), [gitlab-integration](../flows/gitlab-integration.md), [CONTEXT](../CONTEXT.md) "GitLab Project Webhook", 이슈 S15P11A502-105(설계)·S15P11A502-109(Jira 구현)

## 문맥

GitLab MR/Push 웹훅을 수신하는 `GitLabWebhookReceiver`는 검증(시크릿 상수시간 비교 · 페이로드
파싱 · 이벤트 필터 · `WorkspaceToolConnection` 역조회 · Redis `SETNX` 중복제거)까지는 갖추고
있지만, **검증 통과한 `Outcome.ACCEPTED`를 아무 곳에도 전달하지 않고 로그만 남긴 뒤 204로
끝낸다** ("validate-and-discard"). 같은 시기에 Jenkins 기반 CI/CD 진행 상황 알림 수요도 있다
— 단, Jenkins는 사용자 EC2 안의 도커에서 동작해 우리 서버가 직접 Jenkins API를 호출하기
어렵다. 이 두 이벤트 원천을 브라우저 대시보드로 실시간 전달할 방법이 필요하다.

운영은 `JiraWebhookRefreshScheduler` Javadoc이 명시한 대로 **단일 인스턴스** 전제다. 스택은
Spring Boot 4.1 + WebMVC(서블릿, Reactive 아님) + Java 21이며 Redis 7은 이미 도구 중복제거·
Jira 캐시에 쓰고 있다. 알림/이벤트 버스/SSE 계열 의존성은 현재 없다(Kafka · RabbitMQ ·
WebSocket 스타터 모두 없음).

## 결정

1. **전송 방식**: WebSocket이 아니라 **SSE(`SseEmitter`, `text/event-stream`)** 한 개로
   모든 알림을 보낸다. WebMVC 환경이므로 `Flux<ServerSentEvent>`가 아니라 `SseEmitter`를
   쓴다.
2. **연결 단위**: **워크스페이스 단위로 연결 1개**, 장수명. 브라우저는 대시보드를 열 때
   `GET /api/workspaces/{workspaceId}/sse/events`(JWT 인증)로 연결을 열어두고 닫을 때까지
   유지한다. 네이티브 `EventSource`는 커스텀 헤더를 못 실으므로, 프론트는 **fetch 기반 SSE
   클라이언트**로 `Authorization: Bearer`를 보낸다 — 일반 REST와 같은 경로라 별도 SSE 티켓·
   `SecurityConfig` 예외가 필요 없다(`JwtAuthenticationFilter`가 `Authorization` 헤더만 읽는다).
3. **이벤트 발행/구독 분리**: 도구별 리시버(GitLab · Jenkins)가 SSE 인프라를 직접 모르게
   하기 위해 **이벤트 버스 인터페이스 `DashboardEventBus`** 하나를 둔다. 발행자는
   `eventBus.publish(WorkspaceEvent)`만 알고, 구독자(SSE 리스너)는 `workspaceId`로
   `SseEmitterRegistry`에서 emitter를 찾아 `.send()`한다.
4. **이벤트 버스 구현체**: 현재는 **`SpringDashboardEventBus`**(`ApplicationEventPublisher`
   래핑)를 쓴다. 같은 JVM 안에서만 도는 스프링 내장 메커니즘이라 의존성 추가가 없다.
5. **확장 접점 유지**: `DashboardEventBus` 인터페이스를 둬서, 다중 인스턴스가 되면
   `RedisDashboardEventBus`(Redis Pub/Sub)로 구현체만 교체할 수 있게 한다. 발행자와
   SSE 리스너 코드는 한 줄도 바꾸지 않는다.
6. **이벤트 타입 스키마**: 모든 알림은 공통 루트 `WorkspaceEvent`(sealed interface)의
   레코드로 표현한다. SSE 메시지 JSON은 `{ type, workspaceId, occurredAt, data }` 형태이고,
   `type`으로 도구·이벤트 종류를 구분한다. **이 `type`/`data` 스키마는 백엔드-프론트 약속**
   이며 [`flows/sse-notification.md`](../flows/sse-notification.md)가 명세를 갖는다.
7. **알림 메시지의 책임 한계**: SSE 메시지는 "무슨 일이 일어났다"는 **사실(식별자 + 액션
   정도)만** 싣는다. 실제 데이터는 프론트가 REST로 재조회한다. 백엔드가 "어떤 API를
   호출하라"고 지시하지 않는다 — 호출 경로/파라미터는 프론트의 현재 화면·필터 상태에
   의존하므로 프론트가 결정한다.
8. **SSE 수명 관리**: `SseEmitter`의 `onCompletion`/`onTimeout`/`onError` 콜백으로
   레지스트리에서 emitter를 제거하고, 주기적 **하트비트**(빈 메시지)로 끊긴 연결을 탐지해
   좀비 emitter가 쌓이지 않게 한다.
9. **로그는 SSE로 전달하지 않는다**: Jenkins 에러 로그 본문을 우리 DB에 저장/전달하지
   않는다. SSE 메시지엔 `logUrl`(Jenkins 로그 페이지)만 싣고, 상세는 프론트가 그 링크로
   본다. 빌드 성공/실패 **상태**는 GitLab Commit Status로도 남으므로 프론트는 GitLab
   API로도 조회할 수 있다.

## 검토한 대안들

### 대안 A: 웹훅 컨트롤러에서 SSE로 직접 전송

- 장점: 레이어가 없어 코드가 가장 짧다.
- 단점: SSE는 "요청-응답"이 아니다. GitLab이 보낸 POST 요청의 응답은 GitLab에게
  돌아가고, 메시지를 받아야 할 대상(브라우저)은 미리 열어둔 **별도의 SSE 연결**에 있다.
  웹훅 요청 안에서 "응답으로 SSE를 보낸다"는 물리적으로 불가능하다.
- 기각 사유: 동작 자체가 성립하지 않는다.

### 대안 B: WebSocket(양방향)

- 장점: 클라이언트→서버 제어(구독/구독해제)를 같은 연결에서 할 수 있다.
- 단점: 우리 요구는 **서버→클라 단방향 알림**이 전부라 양방향은 과하다. 스타터·메시지
  프로토콜(STOMP 등) 추가가 필요하고, 단방향인 SSE보다 연결 관리 복잡도가 높다.
- 기각 사유: 단방향 알림에 양방향 채널은 오버스펙(YAGNI).

### 대안 C: 처음부터 Redis Pub/Sub 이벤트 버스

- 장점: 단일 인스턴스가 깨져도(2대 이상) 정상 동작한다. 이미 Redis가 있다.
- 단점: 단일 인스턴스 전제에서는 "다른 인스턴스로 배달" 이점이 **발휘될 일이 없다** —
  배달할 다른 인스턴스가 없다. `RedisMessageListenerContainer` 설정 코드만 늘고, 인메모리
  `ApplicationEvent` 대비 얻는 것이 없다.
- 부분 채택 사유: 전체 기각이 아니라 **미래 확장용으로 인터페이스만 남겨두고 구현은
  `ApplicationEvent`로 간다**. 인스턴스가 늘면 그때 `RedisDashboardEventBus`를 추가한다.

### 대안 D: SSE 메시지에 "어떤 API를 호출할지" 지시 (`refresh.path`/`params` 포함)

- 장점: 프론트가 생각할 게 없다.
- 단점: 백엔드가 프론트의 API 호출 방식을 알아야 해서 양쪽 강결합이 된다. 화면 상태(지금
  MR 상세? 목록?)와 현재 필터(`?state=opened&author=me`)에 따라 호출이 달라져야 하는데,
  그건 오직 프론트만 안다. API 경로가 바뀌면 SSE 메시지 포맷까지 바꿔야 한다.
- 기각 사유: 백엔드가 "사실"을 전달하고 프론트가 "해석"하는 쪽이 책임 분배가 자연스럽다.

### 대안 E: Push 웹훅도 MVP 알림에 포함

- 장점: `GitLabWebhookReceiver`가 이미 Push를 처리 중이므로 추가 비용이 거의 없다.
- 단점: 보호 브랜치 정책상 feature 브랜치 push가 대부분이고, 이는 "곧 MR을 올린다"는
  의미라 **MR 알림과 거의 중복**이다. 빈도만 높아 알림 노이즈가 된다.
- 기각 사유: MR 알림이 그 역할을 대신한다. Push는 수신만 해두고 알림 발행 대상에서 뺀다.

## 이유

- **SSE는 단방향 알림에 가장 가볍다.** WebSocket/STOMP 의존성 없이 `SseEmitter` 하나로
  끝난다. 프론트는 네이티브 `EventSource`가 헤더 제약이 있어 **fetch 기반 SSE 클라이언트**로
  Bearer를 실어 연결한다(결정 #2). WebMVC 환경에서 리액티브 스택으로 바꿀 필요가 없다.
- **이벤트 버스 인터페이스가 발행자와 SSE 인프라를 분리한다.** GitLab 리시버가 SSE를 몰라도
  되고, 나중에 Jenkins 리시버·AI 서비스가 와도 `eventBus.publish(...)` 한 줄로 끼어든다.
  발행자 수와 무관하게 SSE 인프라는 한 번만 짠다.
- **`ApplicationEvent`는 단일 인스턴스 전제와 정확히 맞다.** 같은 JVM 안에서만 도는 가벼운
  메커니즘이라 의존성·설정 코드가 0에 가깝다. 인스턴스가 늘면 그때 Redis Pub/Sub으로
  구현체를 교체하면 되고, 인터페이스 덕분에 발행자/리스너는 손대지 않는다.
- **type 스키마가 도구 무관 확장을 가능하게 한다.** `gitlab.merge_request`와 `cicd.build`가
  같은 SSE 채널을 타고, 프론트는 `type`만 보고 분기한다. 새 도구 이벤트도 `type` 추가로
  끼어들 수 있다. "단발 알림(종류 A)"과 "진행 스트림(종류 B, CI/CD 단계)"도 `status`/`stage`
  필드로 같은 채널에 수용된다.
- **사실만 전달하는 설계가 결합도를 낮춘다.** 백엔드는 `mrIid`/`action` 정도의 식별자만
  보내고, 어떤 REST API를 어떤 파라미터로 칠지는 프론트가 자기 상태에 맞춰 결정한다.
  화면 상태·필터는 프론트만 아는 정보다.
- **콜백 + 하트비트가 메모리 누수를 막는다.** 브라우저를 그냥 닫거나 네트워크가 끊겨도
  레지스트리에 좀비 emitter가 남지 않는다. 이게 "최소한의 백엔드 안전장치"의 핵심이다.
- **Jenkins 로그는 링크로.** 우리 DB에 로그를 저장하면 용량·수명·책임이 커지고 MVP 범위를
  벗어난다. Jenkins 로그 페이지 URL만 주면 "실데이터는 외부에서" 원칙이 유지된다.

## 결과

- **새 패키지 `notification/`** 가 도구 무관 인프라를 갖는다 — `event/WorkspaceEvent`,
  `eventbus/DashboardEventBus` + `SpringDashboardEventBus`,
  `sse/SseController`·`SseEmitterRegistry`·`SseEventListener`·`SseHeartbeatScheduler`.
  **현재 발행자는 `integration/jira`와 `integration/jenkins`**(둘 다 구현됨)이고
  `integration/gitlab`은 예정이다. 도구 패키지는 `notification/`만 알고 서로는 모른다.
- **(예정 — 미구현) `GitLabWebhookReceiver`의 `ACCEPTED` 분기가
  `eventBus.publish(new GitLabMergeRequestEvent(...))`를 호출**하도록 수정한다. 검증·중복제거
  로직은 그대로 두고 Push는 알림 발행 대상에서 뺀다(수신은 유지). Jira와 동일하게 `publish`
  한 줄로 합류한다.
- **`integration/jenkins/` 패키지(구현됨).** Jenkins 웹훅은
  `POST /api/workspaces/{workspaceId}/jenkins/webhook/{secret}`(`permitAll` + 경로 토큰 검증)를
  `JenkinsConnectionController` + `JenkinsWebhookService`로 받는다. URL의 `workspaceId`가 라우팅
  키다(GitLab처럼 매핑 테이블 불필요). 빌드 완료(FINALIZED) 시 `CicdBuildEvent`(`cicd.build`)를 발행한다.
- **다중 인스턴스 전환은 구현체 교체로 끝난다.** `SpringDashboardEventBus` 빈을
  `RedisDashboardEventBus`로 바꾸면 된다. 발행자·SSE 리스너 코드는 변경 없다.
- **SSE 이벤트 명세가 계약이 된다.** [`flows/sse-notification.md`](../flows/sse-notification.md)가
  `type`/`data` 필드를 고정하고, 프론트는 그 명세만 보고 "이벤트 타입 → 갱신 액션" 매핑을
  짠다. 스키마 변경은 양쪽 협의 대상이다.
- **첫 구현 소비자는 GitLab이 아니라 Jira다.** Jira가 이미 workspace-scoped로 리팩터링돼
  (`JiraWorkspaceConnection.workspaceId` 1:1, `S15P11A502-153`) `JiraWebhookReceiver`가 이미
  `workspaceId`를 쥐고 있으므로, user→workspace 멤버 매핑 없이 evict한 보드마다
  `eventBus.publish(JiraBoardUpdated)` 한 줄로 끼어든다(`jira.board.updated`). **Jenkins도 같은
  방식으로 이미 합류**했고(`cicd.build`), GitLab만 예정이다.
- **발행 경로가 두 갈래다 — 웹훅 + SWR 재적재.** 위 웹훅 기반에 더해, 위젯 캐시의 SWR 백그라운드
  재적재(`SingleFlightCache.loadStaleWhileRevalidate`)가 값 변경을 감지하면 같은 이벤트를 발행한다.
  이는 Jira 동적 웹훅이 off·30일 만료 등으로 누락돼도 화면이 최신으로 수렴하게 하는 **자가 치유**
  경로다. 무한 루프는 (a) 재적재가 TTL 만료 시에만 돌고 (b) 값이 실제로 바뀌었을 때만 발행하는
  change-detection으로 막는다. 캐시는 `notification/`에 의존하고 SSE 인프라는 여전히 모른다.
- **제한 사항**:
  - 단일 인스턴스 전제. 2대 이상이 되면 이벤트 버스를 Redis Pub/Sub으로 교체해야
    ([decisions-later.md](../decisions-later.md) 참조). 같은 이유로 인메모리
    `SseEmitterRegistry`도 다중 인스턴스에선 깨진다.
  - SSE 연결은 브라우저당/워크스페이스당 1개. 같은 워크스페이스를 여러 탭에서 열면
    각각 emitter가 등록되어 메시지가 중복 도달할 수 있다. **현재 구현은 SSE 메시지에 `id`를
    싣지 않으므로**(`SseEventListener`가 `name`+`data`만 전송), 프론트는 `occurredAt`/내용으로
    중복을 잡거나 한 탭만 연결을 유지해야 한다. (SSE `id` 기반 dedup이 필요하면 후속으로
    `SseEventListener`에 `.id(...)`를 추가한다 — [decisions-later.md](../decisions-later.md) 참조.)
  - Jenkins 웹훅의 `workspaceId`는 URL에 박힌 값이므로, URL이 유출되면 누구나 그
    워크스페이스에 SSE 알림을 쏠 수 있다. 별도 토큰 검증이 필수다.
