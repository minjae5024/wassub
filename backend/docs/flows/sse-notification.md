# SSE 알림 (워크스페이스 실시간 이벤트)

## 개요

외부 도구(GitLab · Jenkins)에서 발생한 이벤트를 브라우저 대시보드로 실시간 전달하는 흐름을
다룬다. **단일 SSE 채널**에 **도구 무관 이벤트 버스**를 결합한 구조이고, 그 설정 근거는
[ADR-0009](../adr/0009-sse-notification-architecture.md)에 있다.

핵심 원칙 세 가지:

1. **사실만 전달한다** — SSE 메시지는 "무슨 일이 일어났다"는 식별자 + 액션 정도만 싣는다.
   실제 데이터는 프론트가 REST로 재조회한다. 백엔드가 "어떤 API를 호출하라"고 지시하지
   않는다(→ "이벤트 타입 → 갱신 액션" 매핑은 프론트 내부 구현이다).
2. **발행자는 SSE를 모른다** — 도구별 리시버는 이벤트 버스에 `publish`만 하고, SSE 인프라는
   그 이벤트를 구독해 워크스페이스 연결로 전달한다.
3. **SSE는 단방향 알림** — 서버→클라 한 방향. 챗봇 같은 스트리밍 응답은 별도 엔드포인트로
   분리한다(미래).

## 아키텍처

```mermaid
flowchart TB
    subgraph Browser[브라우저 - 대시보드]
        ES[EventSource 연결]
    end

    subgraph Backend[백엔드 - 단일 인스턴스]
        SSECtl["SseController<br/>GET /api/workspaces/{id}/sse/events"]
        Reg[SseEmitterRegistry<br/>Map&lt;workspaceId, List&lt;SseEmitter&gt;&gt;]
        Bus["DashboardEventBus (인터페이스)<br/>구현: SpringDashboardEventBus<br/>(ApplicationEventPublisher)"]
        Listener["SseEventListener<br/>@EventListener"]
        HB[SseHeartbeatScheduler<br/>주기적 빈 메시지]

        SSECtl --> Reg
        Bus --> Listener
        Listener --> Reg
        HB -.감지.-> Reg
    end

    subgraph Publishers[발행자들]
        GLR[GitLabWebhookReceiver<br/>MR ACCEPTED 시 publish]
        JR[JenkinsWebhookReceiver<br/>빌드 상태 publish]
    end

    GLR --> Bus
    JR --> Bus
    Reg -.send.-> ES
```

## 구독 — 브라우저가 연결을 여는 흐름

```
1. 브라우저: 대시보드 진입 → new EventSource("/api/workspaces/5/sse/events")
2. SseController: JWT 인증 → workspaceId 멤버십 확인(WorkspaceGitLabContextService 재사용)
3. SseController: 새 SseEmitter(timeout 0 또는 긴 값) 생성
4. SseEmitterRegistry.register(workspaceId, emitter)
   - onCompletion / onTimeout / onError 콜백 → registry.remove(emitter)
5. 컨트롤러가 emitter 반환 → 연결이 열린 채 유지(장수명)
6. SseHeartbeatScheduler: 주기적으로(예: 25초) 모든 emitter에 빈 heartbeat 이벤트 send
   → 끊긴 연결은 send 시 IOException → 콜백 → 자동 정리
```

## 발행 — GitLab MR 웹훅 한 번에 벌어지는 일

```mermaid
sequenceDiagram
    participant GL as GitLab
    participant Ctl as GitLabWebhookController
    participant Rcv as GitLabWebhookReceiver
    participant Bus as DashboardEventBus
    participant Lst as SseEventListener
    participant Reg as SseEmitterRegistry
    participant B as 브라우저

    GL->>Ctl: POST /api/gitlab/webhooks (X-Gitlab-Token, payload)
    Ctl->>Rcv: receive(token, event, uuid, payload)
    Rcv->>Rcv: 시크릿 상수시간 비교
    Rcv->>Rcv: 페이로드 파싱 · 이벤트 필터(MR만)
    Rcv->>Rcv: WorkspaceToolConnection 역조회 (projectId → workspaceId)
    Rcv->>Rcv: Redis SETNX 중복제거
    alt ACCEPTED
        Rcv->>Bus: publish(GitLabMergeRequestEvent(workspaceId, mrIid, action, ...))
        Bus->>Lst: ApplicationEvent 발행
        Lst->>Reg: emitters(workspaceId) 조회
        Reg-->>Lst: List<SseEmitter>
        loop 각 emitter
            Lst->>B: send("gitlab.merge_request" 이벤트)
        end
    end
    Rcv-->>Ctl: Receipt(ACCEPTED | DUPLICATE | ...)
    Ctl-->>GL: 204 No Content
```

> GitLab 수신 검증·중복제거 로직은 기존 `GitLabWebhookReceiver`를 그대로 쓴다. **추가되는
> 것은 `ACCEPTED` 분기의 `eventBus.publish(...)` 한 줄뿐**이다. Push 이벤트는 알림 발행
> 대상이 아니므로 publish하지 않는다(MR과 중복, 노이즈 — ADR-0009 대안 E).

## 발행 — Jenkins 빌드 웹훅

```mermaid
sequenceDiagram
    participant JK as Jenkins (사용자 EC2)
    participant Ctl as JenkinsConnectionController
    participant Svc as JenkinsWebhookService
    participant DB as jenkins_build_statuses
    participant GL as GitLab
    participant Bus as DashboardEventBus
    participant B as 브라우저

    JK->>Ctl: POST /api/workspaces/5/jenkins/webhook/{secret} (payload)
    Note over JK,GL: 동시에 Jenkins가 GitLab Commit Status API로<br/>커밋에 빌드 결과 기록 (✓/✗)
    Ctl->>Svc: receive(workspaceId, secret, payload)
    Svc->>Svc: 경로 토큰 상수시간 비교 (불일치 → 401)
    Svc->>Svc: payload 파싱 · phase≠FINALIZED면 여기서 종료
    Svc->>DB: job full name 기준 upsert<br/>(빌드 번호가 저장값 이하면 무시)
    Svc->>Bus: publish(CicdBuildEvent(workspaceId, jobName, buildNumber, status, logUrl))
    Bus->>B: SSE "cicd.build" 이벤트 전달
    B->>B: status=FAILURE → 실패 알림 + logUrl 링크
    B->>B: status=SUCCESS → GitLab API로 Commit Status 재조회
```

**Jenkins의 라우팅 키**: URL에 `workspaceId`가 박혀 있어(`POST /api/workspaces/{id}/jenkins/webhooks`)
별도 매핑 테이블 없이 어느 워크스페이스인지 안다. GitLab은 `WorkspaceToolConnection` 역조회가
필요한 반면, Jenkins는 URL 자체가 키다. 단, URL 노출 시 위변조 가능하므로 **토큰 검증이
필수**다.

**로그는 전달하지 않는다** — Jenkins 로그 본문을 우리 DB에 저장하지 않는다. `logUrl`
(Jenkins 로그 페이지)만 메시지에 싣고, 상세는 프론트가 그 링크로 본다.

## 이벤트 명세 (백엔드-프론트 약속)

모든 SSE 메시지의 공통 형태:

```json
{
  "type": "<eventType>",
  "workspaceId": 5,
  "occurredAt": "2026-07-30T12:34:56Z",
  "data": { ... }
}
```

`type`/`data` 스키마는 **계약**이다. 이 명세가 바뀌면 백엔드·프론트 양쪽 협의 대상이다.
어떤 REST를 칠지는 프론트가 자기 상태에 맞춰 결정한다(아래 매핑은 프론트 내부 구현의 예시일
뿐, 백엔드가 지시하지 않는다).

### `gitlab.merge_request` (MVP)

```json
{
  "type": "gitlab.merge_request",
  "workspaceId": 5,
  "occurredAt": "...",
  "data": {
    "projectId": 17,
    "mrIid": 42,
    "action": "open"
  }
}
```

- `action`: `open` | `update` | `approve` | `merge` | `close` | `reopen` (GitLab
  `object_attributes.action` 그대로)
- 프론트 예시 매핑: MR 상세 화면이면 상세 재조회, 목록 화면이면 목록(현재 필터 유지) 재조회,
  항상 토스트.

### `cicd.build` (구현됨 — Jenkins)

```json
{
  "type": "cicd.build",
  "workspaceId": 5,
  "occurredAt": "...",
  "data": {
    "jobName": "my-folder/be-ci",
    "buildNumber": 42,
    "status": "SUCCESS",
    "logUrl": "http://user-ec2:8080/job/my-folder/job/be-ci/42/console"
  }
}
```

- `jobName`: Jenkins job **full name**. 폴더 안이면 `my-folder/be-ci` 형태다. 웹훅 페이로드의
  `name`은 폴더 경로가 빠진 leaf 이름이라 쓰지 않는다([ADR-0014](../adr/0014-jenkins-build-status-storage.md) 결정 1).
- `status`: `SUCCESS` | `FAILURE` | `UNSTABLE` | `NOT_BUILT` | `ABORTED`. **Jenkins가 보낸
  대문자 그대로**다(`hudson.model.Result`의 다섯 값). 플러그인이 이 다섯만 보낸다는 보장은
  없으므로 프론트는 모르는 값이 와도 깨지지 않게 다룬다(ADR-0014 결정 5).
- `logUrl`: Jenkins 콘솔 로그 페이지. 실패 시 프론트가 링크로 노출. 로그 **본문**은 싣지 않는다
  (ADR-0009 결정 9).
- 프론트 예시 매핑: `FAILURE` → 실패 알림 + logUrl, `SUCCESS` → GitLab API로 Commit Status 최종 확인.

**빌드 1회에 이벤트 1건이다.** 우리가 주입하는 엔드포인트는 `event=finalized` 고정이고,
수신 측도 `phase != FINALIZED`는 버린다(ADR-0010 결정 4). 진행 중(`running`) 상태는 오지 않으므로
단계별 스피너는 이 이벤트로 만들 수 없다. Notification 플러그인은 `stage`(build/test/deploy)를
주지 않는다 — 초기 명세에 있던 `stage`·`jobId` 필드는 실데이터 확인 후 삭제했다.

같은 빌드가 재전송되거나 빌드 번호가 역순으로 도착하면 이벤트를 발행하지 않는다(ADR-0014 결정 4).

### `jira.board.updated` (구현됨 — Jira)

```json
{
  "type": "jira.board.updated",
  "workspaceId": 5,
  "occurredAt": "...",
  "data": {
    "boardId": 14357,
    "action": "jira:issue_updated"
  }
}
```

- 메인 대시보드의 board 단위 위젯(my-work·기한)이 낡았다는 신호. 프론트는 해당 보드 데이터를 재조회한다.
- **발행 경로 두 가지**:
  - **웹훅 기반** — `JiraWebhookReceiver`가 캐시를 evict한 보드마다 발행. `action`은 Jira `webhookEvent`
    (예: `jira:issue_updated`). 이때 팀 위젯과 **멤버 전원의 my-work**를 `evictIncludingStale`(stale까지
    삭제)로 비우므로, 이 이벤트를 받은 프론트의 재조회는 stale을 거치지 않고 **1회 왕복으로 fresh**를
    받는다(칸반이 45초 TTL을 기다리지 않고 갱신).
  - **revalidate 기반** — SWR 백그라운드 재적재(`SingleFlightCache.loadStaleWhileRevalidate`)가 값 변경을
    감지하면 발행하며 `action`은 `"revalidated"`. Jira 동적 웹훅이 off·만료 등으로 누락돼도 TTL 만료마다
    화면이 최신으로 수렴하게 하는 자가 치유 경로다.
- 이슈 상세는 개인화/드릴인이라 이 이벤트로 다루지 않는다(아래 `jira.issue.updated`로 예약).

### 예약(미래) 타입 — 스키마만 수용

| type | 출처 | 시점 |
|---|---|---|
| `gitlab.note` | GitLab Note Hook | 코멘트 알림 필요 시 |
| `jira.issue.updated` | Jira 웹훅 | 이슈 상세(드릴인) 실시간 연동 시 |
| `ai.review` | AI 서비스(내부 발행) | AI 코드 리뷰 도입 시 |

새 타입은 `WorkspaceEvent` 레코드를 추가하고 이 문서에 스키마를 덧붙이면 된다. SSE 인프라는
변경 없이 그대로 전달한다.

## 알림의 두 종류 (같은 채널, type 필드로 구분)

- **종류 A — 단발 알림** (상태 없음, 한 번 쏘고 끝): `gitlab.merge_request`. 받은 쪽이
  REST로 재조회.
- **종류 B — 진행 스트림** (상태 전이, 한 작업이 여러 메시지): `cicd.build`의
  `running` → ... → `success/failed`. 같은 `jobId`에 대해 시간 흐름에 따라 여러 메시지가 온다.

두 종류 모두 같은 SSE 채널을 탄다. 종류 B는 같은 `jobId`의 메시지들이 시간 순으로 도달하며,
작업이 끝나면 서버가 더 이상 그 `jobId`의 메시지를 보내지 않는다(MVP는 서버主导 종료;
프론트 구독/구독해제 제어는 필요 시 추가).

## 컴포넌트와 패키지 위치

```
backend/src/main/java/com/sixmen/backend/
├── notification/                          (도구 무관 인프라)
│   ├── event/
│   │   └── WorkspaceEvent.java            (sealed interface + 레코드들)
│   ├── eventbus/
│   │   ├── DashboardEventBus.java         (인터페이스)
│   │   └── SpringDashboardEventBus.java   (ApplicationEvent 구현체)
│   └── sse/
│       ├── SseController.java             (GET /api/workspaces/{id}/sse/events)
│       ├── SseEmitterRegistry.java        (Map<workspaceId, List<SseEmitter>>)
│       ├── SseEventListener.java          (@EventListener → emitter send)
│       └── SseHeartbeatScheduler.java     (주기적 하트비트)
├── integration/
│   ├── jira/                              (첫 구현 발행자)
│   │   ├── service/JiraWebhookReceiver.java   (evict한 보드마다 publish)
│   │   ├── service/JiraMyWorkService.java     (SWR 재적재 변경 시 publish)
│   │   ├── service/JiraWidgetService.java     (SWR 재적재 변경 시 publish)
│   │   └── cache/JiraCacheRevalidator.java    (@Async 재적재 + change-detection)
│   ├── gitlab/webhook/
│   │   └── GitLabWebhookReceiver.java     (예정: ACCEPTED 시 publish 추가)
│   └── jenkins/webhook/                   (예정)
│       ├── JenkinsWebhookController.java
│       └── JenkinsWebhookReceiver.java
```

- `notification/`은 도구 패키지를 의존하지 않는다(도구 무관).
- 도구 패키지는 `notification/`만 알고 다른 도구는 모른다(결합도 최소).
- `DashboardEventBus` 인터페이스는 `SpringDashboardEventBus` 구현체 교체만으로
  Redis Pub/Sub(`RedisDashboardEventBus`) 전환을 허용한다.

## SSE 연결 수명 관리 (안전장치)

| 상황 | 처리 |
|---|---|
| 정상 종료(탭 닫기·네비게이션) | `SseEmitter.onCompletion` → registry에서 제거 |
| 타임아웃 | `onTimeout` → 제거 |
| 네트워크 끊김 / send 실패 | `onError` 또는 하트비트 send 시 IOException → 제거 |
| 좀비 연결 탐지 | `SseHeartbeatScheduler`가 25초마다 빈 메시지 send → 끊긴 연결은 예외로 드러남 |
| 다중 탭(같은 워크스페이스) | 각 탭마다 emitter가 등록되어 메시지가 중복 도달 가능 → 프론트가 메시지 `id`로 중복 제거(권장) |

## 예외

| 상황 | 응답 / 동작 |
|---|---|
| SSE 연결 시 미인증 | 401 (JWT 필터) |
| SSE 연결 시 워크스페이스 비멤버 | 403 (멤버십 확인) |
| 웹훅 시크릿 불일치 (GitLab) | 401 (`INVALID_SECRET`) — 기존과 동일 |
| Jenkins 웹훅 토큰 불일치 | 401 |
| 발행 중 특정 emitter로 send 실패 | 해당 emitter만 제거, 다른 emitter에는 계속 전달 |
| 중복 웹훅 (GitLab) | `DUPLICATE` → 204, publish하지 않음 |

> 알림 메시지를 놓치는 것은 치명적이지 않다. 프론트는 REST 재조회로 항상 최신 데이터를
> 복구할 수 있고, GitLab Commit Status도 보조 확인 수단이다. 이게 "사실만 전달" 설계의
> 이점이다.

## 보안

- **SSE 엔드포인트는 인증 영역**: `/api/workspaces/{id}/sse/events`는 JWT로 인증하고
  워크스페이스 멤버십을 확인한다. 웹훅 수신(`/api/gitlab/webhooks`,
  `/api/workspaces/{id}/jenkins/webhooks`)은 `permitAll` + 각 도구 토큰 검증이다.
- **Jenkins 웹훅 URL 노출 주의**: `workspaceId`가 URL에 박혀 있으므로, 토큰 검증이 없으면
  URL을 아는 누구나 그 워크스페이스에 SSE 알림을 쏠 수 있다. 별도 시크릿 토큰 검증 필수.
- **SSE 메시지에 민감값 최소화**: PAT, 토큰, 사용자 PII를 메시지에 싣지 않는다. 식별자
  정도만. 로그 본문도 싣지 않고 `logUrl`만.

## 설정 (예정)

| 키 | 값 | 비고 |
|---|---|---|
| `app.notification.sse.heartbeat-interval` | `25s` | 하트비트 주기 |
| `app.notification.sse.emitter-timeout` | `0` (무제한) 또는 긴 값 | emitter 타임아웃 |
| `app.integration.jenkins.webhook.secret` | (환경변수) | Jenkins 웹훅 검증 토큰 |

## 관련 문서

- [ADR-0009](../adr/0009-sse-notification-architecture.md) — SSE + 이벤트 버스 + 단일 인스턴스 결정 근거
- [jenkins-integration.md](jenkins-integration.md) — Jenkins 웹훅 설정/검증 상세
- [gitlab-integration.md](gitlab-integration.md) — GitLab 웹훅 수신 기존 흐름
- [CONTEXT.md](../CONTEXT.md) — "GitLab Project Webhook", "SSE 알림", "이벤트 버스" 용어
- [decisions-later.md](../decisions-later.md) — 다중 인스턴스 전환, 다중 탭 중복 처리 등 미해결 과제
