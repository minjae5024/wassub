# Jenkins 연동 (빌드 상태 웹훅)

## 개요

Jenkins 기반 CI/CD의 진행 상황·완료·실패를 SSAGY 대시보드로 알리는 흐름을 다룬다.
**Jenkins는 각 사용자 EC2 안의 도커에서 동작**하므로, SSAGY 서버가 직접 Jenkins API를
호출하는 방향(서버 → 사용자 EC2)은 사설망/접근 제한 때문에 어렵다. 대신 **Jenkins가 밖으로
웹훅을 밀어내는 방향(Jenkins → SSAGY 서버)** 을 쓴다. 알림 인프라 전체는
[`sse-notification.md`](sse-notification.md)와 [ADR-0009](../adr/0009-sse-notification-architecture.md)를
따른다.

## 두 가지 출력 채널을 함께 쓴다

Jenkins 빌드 결과는 **두 곳에 동시에** 기록되도록 설정한다. 둘 다 Jenkins(또는 Jenkins
플러그인)가 밖으로 밀어내는 것이다.

```
Jenkins (사용자 EC2)
   │ 빌드 이벤트
   ├─▶ GitLab Commit Status API  — 커밋에 ✓/✗ 배지, 프론트가 GitLab API로 조회 가능
   └─▶ SSAGY 웹훅                — 실시간 SSE 알림용
```

- **GitLab Commit Status**는 SSAGY가 아닌 GitLab이 들고 있는 "진실"이다. 프론트는 GitLab
  API(워크스페이스 PAT 사용)로 언제든 빌드 상태를 재조회할 수 있다. 알림을 놓쳐도 여기서
  복구된다(→ "사실만 전달" 설계).
- **SSAGY 웹훅**은 실시간 알림 트리거 전용이다. 수신 즉시 이벤트 버스로 `cicd.build`를
  발행한다.

이 둘을 분리한 이유는 GitLab이 Jenkins CI를 직접 다루지 않기 때문이다 — GitLab Pipeline
웹훅은 GitLab 자체 CI를 쓸 때만 발생하고, Jenkins를 쓰면 GitLab은 "누군가 커밋에 상태를
기록했다"만 안다.

## 수신 흐름

```mermaid
sequenceDiagram
    participant JK as Jenkins
    participant Ctl as JenkinsWebhookController
    participant Rcv as JenkinsWebhookReceiver
    participant Bus as DashboardEventBus
    participant Lst as SseEventListener
    participant B as 브라우저

    JK->>Ctl: POST /api/workspaces/5/jenkins/webhooks<br/>(X-Jenkins-Token, payload)
    Ctl->>Rcv: receive(workspaceId=5, token, payload)
    Rcv->>Rcv: 토큰 상수시간 비교
    Rcv->>Rcv: payload 파싱 (status, stage, jobId, logUrl)
    Rcv->>Bus: publish(CicdBuildEvent(5, jobId, status, stage, logUrl))
    Bus->>Lst: ApplicationEvent
    Lst->>B: SSE "cicd.build" 전달
    Rcv-->>Ctl: Receipt
    Ctl-->>JK: 204
```

### 라우팅 키 — URL에 박힌 workspaceId

GitLab 웹훅은 payload의 `projectId`로 `WorkspaceToolConnection`을 역조회해 `workspaceId`를
얻는다. **Jenkins 웹훅은 URL에 workspaceId를 박아 넣어 이 과정을 생략한다.**

```
POST /api/workspaces/{workspaceId}/jenkins/webhooks
```

Jenkins 잡 설정 시점에 SSAGY가 이 URL을 생성해서 알려주면, Jenkins 플러그인이 그 URL로
POST한다. 별도 매핑 테이블 없이 URL 자체가 라우팅 키다. **단, URL이 노출되면 누구나 그
워크스페이스에 알림을 쏠 수 있으므로 토큰 검증이 필수**다.

### 토큰 검증

`POST /api/workspaces/{id}/jenkins/webhooks`는 `permitAll`이고, 헤더(`X-Jenkins-Token` 등)의
비밀 값을 `${app.integration.jenkins.webhook.secret}`과 상수시간(`MessageDigest.isEqual`)으로
비교한다. GitLab 웹훅 검증 패턴과 동일하게 가져간다.

### payload 매핑 (예정)

Jenkins가 어떤 플러그인으로 웹훅을 쏘느냐에 따라 payload 구조가 다르다. MVP 후보:

- **Notification Plugin** / **Generic Webhook Trigger Plugin**: 빌드 시작/완료/실패 시 POST.
  payload에서 `status`, `stage`(또는 빌드 단계), `jobName`/`buildNumber`를 뽑아
  `CicdBuildEvent`로 매핑.
- **Pipeline post block 직접 호출**: `post { success { ... } }`에서 SSAGY로 POST —
  단계별 알림을 세밀하게 보낼 수 있음(종류 B 진행 스트림).

`logUrl`은 payload에 포함되거나 `jobName`+`buildNumber`로 SSAGY 쪽에서 조합한다.

## `cicd.build` 이벤트 (SSE 명세)

[`sse-notification.md`](sse-notification.md)의 명세를 따른다:

```json
{
  "type": "cicd.build",
  "workspaceId": 5,
  "occurredAt": "...",
  "data": {
    "jobId": "wassub-build-99",
    "status": "running",
    "stage": "test",
    "logUrl": "http://user-ec2:8080/job/wassub-build/99/console"
  }
}
```

- `status`: `running` | `success` | `failed` | `aborted`
- `stage`: `build` | `test` | `deploy` | null
- `jobId`: 같은 빌드의 여러 단계 메시지를 묶는 키(종류 B 진행 스트림 식별자)
- `logUrl`: Jenkins 로그 페이지. SSAGY는 로그 본문을 저장/전달하지 않는다.

## 로그 처리 원칙

**SSAGY는 Jenkins 로그 본문을 DB에 저장하거나 SSE로 전달하지 않는다.** 이유:

- 로그는 Jenkins가 갖고 있는 진실이고, 용량·수명·보안 책임이 크다.
- MVP 범위를 벗어난다.
- 실패 시 `logUrl`만 주면 프론트가 그 페이지로 바로 가면 된다.

"실데이터는 외부에서" 원칙을 따른다(`sse-notification.md` 개요 참조).

## 컴포넌트

```
integration/jenkins/webhook/
├── JenkinsWebhookController.java   — POST /api/workspaces/{id}/jenkins/webhooks (permitAll)
└── JenkinsWebhookReceiver.java     — 토큰 검증 + payload 파싱 → eventBus.publish(CicdBuildEvent)
```

- `JenkinsWebhookReceiver`는 `notification/eventbus/DashboardEventBus`만 의존한다.
- SSE 인프라(`notification/sse/*`)는 Jenkins를 모른다.

## 예외

| 상황 | 응답 |
|---|---|
| 토큰 불일치 / 누락 | 401 |
| payload 파싱 실패 | 400 |
| 정상 수신 | 204 (publish 성공 여부와 무관 — SSE는 best-effort) |

> GitLab과 마찬가지로, 수신 즉시 204를 반환하고 publish는 동기/비동기로 처리한다. SSE 전달
> 실패가 웹훅 응답에 영향을 주지 않는다.

## 미해결 / 이후 과제

- **Jenkins 웹훅 설정 자동화**: SSAGY가 워크스페이스 생성/설정 시점에 Jenkins 잡에 웹훅을
  등록해주는 흐름(현재는 수동 설정 가정).
- **payload 스키마 확정**: 어떤 Jenkins 플러그인을 표준으로 쓸지 정하면 payload 매핑을
  고정한다. ([decisions-later.md](../decisions-later.md) 참조)
- **Jenkins 잡 ↔ GitLab 프로젝트 연결**: 현재는 URL에 workspaceId만 박아넣지만, "이 빌드가
  어느 MR/커밋에 대한 것인지"를 알려면 payload에 GitLab projectId/SHA를 포함시키는 매핑이
  필요할 수 있다.

## 관련 문서

- [sse-notification.md](sse-notification.md) — SSE 알림 전체 흐름과 `cicd.build` 명세
- [ADR-0009](../adr/0009-sse-notification-architecture.md) — 알림 아키텍처 결정 근거
- [gitlab-integration.md](gitlab-integration.md) — GitLab Commit Status / 웹훅 수신 대비
