# GitLab MR 웹훅 · SSE 플로우 (1단계)

> 상태: **1단계 구현 완료. 2단계(AI 리뷰)도 구현 완료** — 2026-08-03
>
> **범위: 웹훅 자동 등록 + 수신 + `gitlab.merge_request`·`gitlab.note` SSE 발행까지.**
> 2단계(AI 리뷰 연동)는 [맨 아래 절](#2단계-ai-리뷰-연동-구현-완료)에 결과를 정리했다.
>
> 관련: [SSE 알림](sse-notification.md), [ADR-0009](../adr/0009-sse-notification-architecture.md), [GitLab 연동](gitlab-integration.md)

## 목표

GitLab의 Merge Request 변경과 MR 코멘트를 워크스페이스 대시보드에 즉시 알린다. 브라우저는
이미 가진 SSE 연결에서 "무엇이 바뀌었다"는 사실만 받고, 기존 GitLab 조회 API를 **필요한
경우에만** 재호출한다. 백엔드는 MR 데이터나 코멘트 본문을 SSE로 실어 보내지 않는다.

웹훅은 사람이 GitLab 화면에서 설정하지 않는다. 워크스페이스를 만들 때 **GitLab API로 자동
등록**한다.

## 단계 분리

| | 1단계 (이 문서) | 2단계 (AI 리뷰) |
|---|---|---|
| GitLab 웹훅 자동 등록 (`POST /projects/:id/hooks`) | ✅ | |
| 워크스페이스별 secret 검증 | ✅ | |
| 수신·중복 제거, `gitlab.merge_request`·`gitlab.note` 발행 | ✅ | |
| 프런트가 알아야 할 제약 문서화 | ✅ | |
| payload에서 `oldrev`·`draft`·`last_commit.id` 읽기 | | ✅ 완료 |
| AI job dispatch, Spring credential/callback API, job 테이블 | | ✅ 완료 |
| GitLab MR Note 작성 | | ✅ 완료 |
| AI 리뷰 조회 API, `ai.review.completed` SSE | | ✅ 완료 |
| `SUPERSEDED`/`CANCELLED` 작업 무효화 | | ❌ 3단계 |

2단계를 섞지 않는 이유는 세 가지다.

1. **1단계만으로 완결된 가치가 나온다.** AI 없이도 MR 변경과 리뷰 코멘트가 실시간 반영된다.
2. **AI 연동 계약이 아직 확정 전이다.** FastAPI 쪽은 이미 구현돼 있고(`MR-AI` 클론,
   `feature/S15P11A502-155-MR-AI`) 계약 정본은 `ai/docs/review/README.md` §7이지만, Spring이
   job 상태 테이블을 갖는지·콜백에 언제 2xx를 주는지가 미정이다.
3. **payload를 실측하고 짤 수 있다.** 1단계 배포 후 수신 로그로 SSAFY GitLab이 실제로 보내는
   `oldrev`·`draft` 모양을 확인한 뒤 2단계를 설계한다.

## 결정

| 항목 | 결정 |
|---|---|
| 웹훅 등록 | **워크스페이스 생성 시 PAT로 GitLab API 호출해 자동 등록**한다. 사람이 GitLab 화면을 만지지 않는다. |
| 수신 이벤트 | **Merge Request events + Comment events** 두 가지. Push events는 끈다. |
| 웹훅 시크릿 | 워크스페이스마다 발급한 난수를 훅의 `token`으로 등록하고 암호화 저장한다. **사용자에게 노출하지 않는다.** 전역 환경변수 secret은 제거한다. |
| 배달 중복 키 | `Idempotency-Key` 헤더. `X-Gitlab-Webhook-UUID`는 웹훅 설정 식별자이므로 로그용이다. |
| MR 변경 SSE | `gitlab.merge_request` — GitLab이 준 action을 그대로 실어 보낸다. |
| 코멘트 SSE | `gitlab.note` — MR 코멘트에 한정한다. 본문은 싣지 않는다. |
| 실패 응답 | 시크릿 불일치와 미연결 프로젝트를 **같은 401**로 응답한다(프로젝트 존재 오라클 차단). |
| 프런트 갱신 | **재조회 정책은 프런트가 정한다.** 백엔드는 이벤트 계약과 조회 API의 제약만 문서화한다. |

## 범위

### 포함

- `GitLabApiClient`에 훅 생성·조회·수정 추가, 워크스페이스 생성 시 자동 등록
- 전역 secret → 워크스페이스별 secret 전환과 그 마이그레이션 순서
- MR 웹훅·Note 웹훅 검증, 프로젝트→워크스페이스 라우팅, 배달 중복 제거
- `gitlab.merge_request`, `gitlab.note` 이벤트 발행
- 프런트가 정책을 세우는 데 필요한 조회 API 제약 문서화
- 위 항목의 단위·통합 테스트

### 제외

- AI 리뷰 관련 전부 (2단계)
- Issue·Commit·Snippet 코멘트 알림 (MR 코멘트만 다룬다)
- 코멘트 본문·작성자를 SSE에 싣는 것
- GitLab 조회 캐시, 다중 인스턴스 SSE 전환, Push Hook 기반 알림
- 웹훅 상태(비활성화 여부) 모니터링 화면

## 기존 구성요소의 역할

`notification/`의 SSE 인프라는 이미 완성되어 있다. 이번 작업은 이 인프라를 수정하지 않고
`WorkspaceEvent` 구현체를 발행자로 추가한다.

```mermaid
sequenceDiagram
    participant GL as GitLab
    participant Ctl as GitLabWebhookController
    participant Rcv as GitLabWebhookReceiver
    participant BUS as DashboardEventBus
    participant Lst as SseEventListener
    participant UI as Browser

    GL->>Ctl: Merge Request Hook / Note Hook
    Ctl->>Rcv: receive(event, token, idempotencyKey, webhookId, payload)
    Rcv->>Rcv: 파싱 → projectId → connection 조회
    Rcv->>Rcv: connection secret과 상수시간 비교
    Rcv->>Rcv: 이벤트별 mrIid 해석 → Redis SETNX 중복 제거
    alt ACCEPTED
        Rcv->>BUS: gitlab.merge_request 또는 gitlab.note
        BUS->>Lst: ApplicationEvent
        Lst-->>UI: SSE
    end
    Ctl-->>GL: 204
```

`SseController`, `SseEmitterRegistry`, `SseEventListener`, `DashboardEventBus`는 변경하지 않는다.

## 웹훅 자동 등록

### 지금 없는 것

[`GitLabApiClient`](../../src/main/java/com/sixmen/backend/integration/gitlab/client/GitLabApiClient.java)에는
`deleteProjectHook`만 있고 **생성 API가 없다.** 그래서 `gitlabWebhookId`는 항상 null이고,
[`WorkspaceDeletionService:77`](../../src/main/java/com/sixmen/backend/workspace/service/WorkspaceDeletionService.java:77)의
정리 코드도 실제로는 한 번도 실행되지 않는다.

[`GitLabWebhookSetupService`](../../src/main/java/com/sixmen/backend/integration/gitlab/webhook/GitLabWebhookSetupService.java)는
난수 secret을 DB에 넣고 문자열을 사람에게 돌려줄 뿐 GitLab에는 아무것도 만들지 않는다.

### 등록 위치

[`WorkspaceSetupService.create()`](../../src/main/java/com/sixmen/backend/workspace/service/WorkspaceSetupService.java:65)의
PAT 발급 직후. 훅 응답의 `id`와 secret을 `configureGitLabWebhook(hookId, callbackUrl, encryptedSecret)`에
넣어 `WorkspaceToolConnection`을 한 번에 저장한다.

**PAT로 호출한다.** [`WorkspaceDeletionService:78`](../../src/main/java/com/sixmen/backend/workspace/service/WorkspaceDeletionService.java:78)의
삭제가 이미 PAT를 쓰므로 생성·삭제·rotate가 같은 자격증명으로 대칭이 된다. GitLab 문서상 훅
생성에는 Maintainer/Owner role이 필요하고, 우리 PAT는 `access_level 40` + `api` scope라
충족한다(`read_api`였다면 불가).

### 요청 body

```http
POST /api/v4/projects/{projectId}/hooks
PRIVATE-TOKEN 또는 Authorization: Bearer <PAT>
```

```json
{
  "url": "https://<GITLAB_WEBHOOK_PUBLIC_BASE_URL>/api/gitlab/webhooks",
  "token": "<SecureRandom 난수>",
  "merge_requests_events": true,
  "note_events": true,
  "push_events": false,
  "enable_ssl_verification": true
}
```

필수 파라미터는 `url` 하나이고 이벤트 플래그는 전부 optional이다.

- **`push_events`는 반드시 명시적으로 `false`를 보낸다.** GitLab의 기본값이 켜짐이라 생략하면
  매 push마다 무의미하게 수신부가 깨어난다.
- `note_events`는 사람이 남긴 MR 리뷰 코멘트를 받기 위해 켠다.
- `confidential_note_events`는 켜지 않는다. 이 프로젝트는 confidential 코멘트를 쓰지 않는다.
- `name`·`description`은 비교적 최근 파라미터다. lab.ssafy.com 버전이 확인되면 `description`만
  붙여 GitLab 훅 목록에서 알아보기 쉽게 한다.

### 응답에서 쓰는 것

응답에는 30개 가까운 필드가 오지만 저장할 값은 `id` 하나다.

```java
public record GitLabProjectHook(
        long id,
        String url,
        @JsonProperty("merge_requests_events") boolean mergeRequestsEvents,
        @JsonProperty("note_events") boolean noteEvents,
        @JsonProperty("push_events") boolean pushEvents,
        @JsonProperty("token_present") boolean tokenPresent) {}
```

프로젝트에 커스텀 `ObjectMapper` 설정이 없어 Spring Boot 기본값
(`FAIL_ON_UNKNOWN_PROPERTIES=false`)이 적용되므로 나머지 필드는 무시된다.

**`token`은 응답에 돌아오지 않는다.** `token_present: true`만 온다. 즉 DB의
`encryptedGitlabWebhookSecret`이 secret의 유일한 사본이다. `token_present`는 비교적 최근
필드라 구버전에서는 `false`로 들어올 수 있으므로 로그에만 쓰고 검증 조건으로 삼지 않는다.

### 에러 분기

기존 `GitLabApiClient` 스타일(`RuntimeException` → `GitLabIntegrationException`, 특수 케이스만
별도 분기)을 따르되 **422만 따로 처리**한다.

| 상태 | 의미 | 처리 |
|---|---|---|
| `422` | GitLab이 URL을 거부 (local network 차단 등) | URL을 담은 메시지로 원인을 특정 |
| `403` | PAT 권한 부족 | 재연동 안내 |
| `401` | PAT 만료 (유효기간 21일) | 재연동 안내 |

422를 뭉치면 "왜 안 되는지 모르겠다"로 오래 헤맨다. 터널링 주소가 GitLab의 local network
차단에 걸리는 경우가 정확히 이 422다.

**전용 예외 클래스는 만들지 않는다.** 진단 가치는 타입이 아니라 메시지에 있고, 422만 다르게
처리하는 호출부가 없다. `GitLabIntegrationException`에 URL을 담아 던진다. 호출부가 실제로
분기해야 할 때 타입을 나눈다.

### 등록 실패는 워크스페이스 생성을 실패시키지 않는다

훅이 없어도 대시보드는 REST 조회로 전부 동작한다. 잃는 것은 실시간 갱신뿐이다. 복구 수단이
있는데 워크스페이스 생성을 막을 이유가 없다. 실패는 로그로 남기고, 현재 호출부가 없는
`hasGitLabWebhook()`을 "웹훅 미설정" 판정에 실제로 쓴다.

**롤백 고아 주의.** 훅을 만든 뒤 트랜잭션이 롤백되면 GitLab에는 훅이 남고 DB에는 기록이 없어,
그 프로젝트의 이벤트가 계속 우리 서버로 와서 인증 실패로 떨어진다. PAT도 같은 문제를 갖고
있고 [`WorkspaceSetupService:79`](../../src/main/java/com/sixmen/backend/workspace/service/WorkspaceSetupService.java:79)에
이미 그 취지의 주석이 있으므로, 거기에 훅도 함께 언급한다.

### 수리·rotate 경로

`POST /api/workspaces/{id}/gitlab/webhook-secret`은 주 경로가 아니라 **수리 도구**가 된다.
훅 등록이 실패했거나 secret을 갈아야 할 때만 쓴다.

응답에 secret을 반환하지 않는다. 사람이 GitLab에 붙여넣을 일이 없으므로 노출할 이유가 없다.
"1회만 표시" 규칙과 그에 따른 잠금 문제도 함께 사라진다.

GitLab은 같은 URL의 훅을 중복 생성한다. 훅이 2개가 되면 MR 하나에 SSE가 2번 오고,
`Idempotency-Key`가 배달마다 다르므로 중복 제거로도 막지 못한다. 그래서 저장된
`gitlabWebhookId`가 있으면 **먼저 지우고 다시 만든다.**

```java
if (connection.getGitlabWebhookId() != null) {
    apiClient.deleteProjectHook(pat, projectId, connection.getGitlabWebhookId());
}
return register(connection, pat, projectId);   // createProjectHook + configureGitLabWebhook
```

`PUT`으로 갱신하는 대신 삭제 후 재생성하는 이유는 [`deleteProjectHook`](../../src/main/java/com/sixmen/backend/integration/gitlab/client/GitLabApiClient.java)이
**이미 있고 404를 삼키기** 때문이다. 조회·수정 메서드를 새로 만들 이유가 없다. 사람이 부르는
수리 엔드포인트라 삭제~생성 사이의 공백은 문제되지 않고, 생성이 실패해도 DB의 hookId가 없는
훅을 가리킬 뿐이라 다음 호출에서 404가 삼켜지며 자동 복구된다.

**`gitlabWebhookId`가 null이면 바로 만든다.** 지금 배포된 워크스페이스는 전부 null이고 그
프로젝트에 수동 등록된 훅이 남아 있을 수 있는데, 이 중복은 아래 배포 절차의 **"수동 훅 삭제"**
단계가 담당한다. 워크스페이스가 몇 개뿐이고 실패하면 SSE가 두 번 오는 것이 즉시 보이므로,
목록 조회로 코드에서 걸러내지 않는다. 우리가 통제하지 않는 프로젝트에 붙일 일이 생기면 그때
`GET /projects/:id/hooks`를 추가한다.

## GitLab MR·Note 웹훅 수신

### 왜 워크스페이스별 secret인가

지금 [`GitLabWebhookReceiver`](../../src/main/java/com/sixmen/backend/integration/gitlab/webhook/GitLabWebhookReceiver.java)는
전역 환경변수 `GITLAB_WEBHOOK_SECRET` 하나로 검증한다. 이 값을 아는 사람은 아무 `project.id`나
넣어 payload를 위조할 수 있고, **지금은 로그만 남으니 무해하다.** SSE 발행을 붙이는 순간
임의의 워크스페이스 대시보드에 가짜 이벤트를 밀어 넣는 경로가 된다. SSE와 secret 전환은 같은
작업이다.

각 GitLab 프로젝트는 하나의 `WorkspaceToolConnection`에만 연결되므로, payload의 `projectId`로
연결을 먼저 찾으면 어느 워크스페이스 secret을 검증할지 모호하지 않다.

`gitlabWebhookId`는 이제 실제 GitLab 훅 ID를 담는다. 워크스페이스 삭제 시 정리 코드가 처음으로
실제 동작하게 된다.

### 수신 헤더

| 헤더 | 용도 |
|---|---|
| `X-Gitlab-Event` | `Merge Request Hook` / `Note Hook` 구분 |
| `X-Gitlab-Token` | `projectId`로 찾은 connection의 복호화된 secret과 상수 시간 비교 |
| `Idempotency-Key` | 중복 배달·수동 재전송을 같은 배달로 보는 Redis 중복 제거 키 |
| `X-Gitlab-Webhook-UUID` | 로그·추적용 웹훅 설정 식별자. 중복 제거에 쓰지 않음 |

`Idempotency-Key`는 컨트롤러에서 새로 받아 receiver로 넘긴다(현재는 UUID만 받는다).

### 처리 순서

1. `X-Gitlab-Event`가 `Merge Request Hook` 또는 `Note Hook`인지 확인한다. 그 밖은 `IGNORED_EVENT`.
2. payload를 파싱하고 `project.id` 또는 `project_id`를 얻는다. 이 단계의 `projectId`는 secret
   선택용 라우팅 키일 뿐 **아직 신뢰하지 않는다**.
3. `projectId`로 `WorkspaceToolConnection`을 찾아 `workspaceId`와 암호화된 secret을 얻는다.
4. `X-Gitlab-Token`을 그 connection의 secret과 상수 시간 비교한다.
5. 이벤트 종류별로 `mrIid`를 해석한다(아래 표). 해석에 실패하면 `INVALID_PAYLOAD`,
   MR 코멘트가 아니면 `IGNORED_EVENT`.
6. `projectId + ":" + Idempotency-Key`로 `GitLabWebhookDeduplicator.markFirst(...)`를 호출한다.
   헤더가 없는 비정상 배달만 기존 payload hash fallback을 쓴다.
7. `ACCEPTED`인 경우에만 이벤트를 발행한다.

**5를 6보다 먼저 둔다.** 순서가 반대면 잘못된 payload가 중복 제거 키를 소모해서, 같은 배달을
다시 받았을 때 응답이 `400`에서 `204`로 바뀐다.

### 이벤트별 payload 해석

| | Merge Request Hook | Note Hook |
|---|---|---|
| `X-Gitlab-Event` | `Merge Request Hook` | `Note Hook` |
| MR 번호 | `object_attributes.iid` | `merge_request.iid` |
| action | `object_attributes.action` | `object_attributes.action` (`create` \| `update`) |
| 대상 판별 | — | `object_attributes.noteable_type == "MergeRequest"` |
| 발행 이벤트 | `gitlab.merge_request` | `gitlab.note` |

`noteable_type`이 `Issue`·`Commit`·`Snippet`이면 `IGNORED_EVENT`로 끝낸다. `INVALID_PAYLOAD`가
아니다 — 정상 배달이지만 우리 관심사가 아닐 뿐이다.

따라서 [`GitLabWebhookPayload`](../../src/main/java/com/sixmen/backend/integration/gitlab/webhook/dto/GitLabWebhookPayload.java)에
두 가지를 추가한다.

- `ObjectAttributes`에 `noteable_type`
- 최상위에 `merge_request` 객체(`iid`만)

> 시스템 노트(`approved this merge request`, `assigned to @x` 등)가 Note Hook을 발생시키는지는
> GitLab 문서에 명시가 없다. **1단계 배포 후 실측한다.** 설령 발생하더라도 상세 API가
> `system=false`로 걸러내므로 프런트는 재조회 한 번을 낭비할 뿐 잘못된 데이터를 받지는 않는다.

### 인증 실패 응답을 통일한다

검증이 connection 조회 뒤로 가면서, 응답을 지금처럼 나누면 **인증 없는 누구나 `project.id`를
바꿔 가며 어느 프로젝트가 이 서비스에 연결돼 있는지 알아낼 수 있다**(404 = 미연결, 401 = 연결됨).

`UNKNOWN_PROJECT`와 `INVALID_SECRET`은 **둘 다 `401`**로 응답한다. 구분은 로그에만 남긴다.
receipt의 outcome 값은 그대로 두고 컨트롤러 매핑만 바꾼다.

### GitLab 재시도에 대한 사실 확인

GitLab은 실패한 웹훅 배달을 **자동으로 재시도하지 않는다.** 중복 제거가 필요한 상황은
① 관리자의 수동 Resend, ② 네트워크 사정으로 인한 중복 배달이다. 두 경우 모두
`Idempotency-Key`가 유지된다.

또한 GitLab은 연속 실패가 쌓이면 웹훅을 자동 비활성화한다. `INVALID_PAYLOAD`에 `400`을
돌려주는 것은 그 카운터에 누적되므로, 파싱 실패가 반복되면 훅 자체가 꺼질 수 있다. 1단계에서는
현행 동작을 유지하되 운영 로그에서 관찰한다.

### 발행 실패는 웹훅을 실패시키지 않는다

웹훅은 SSE 발행 실패 때문에 5xx가 되지 않는다. `eventBus.publish(...)`는 예외를 로그로 남기고
웹훅 응답은 정상 처리한다. SSE는 갱신 힌트일 뿐이며, 사용자는 다음 REST 조회에서 최신 GitLab
상태를 얻는다.

## 이벤트 계약

### `gitlab.merge_request`

기존 [sse-notification.md](sse-notification.md)의 MVP 계약과 동일하다.

```json
{
  "type": "gitlab.merge_request",
  "workspaceId": 5,
  "occurredAt": "2026-08-03T12:34:56Z",
  "data": { "projectId": 17, "mrIid": 42, "action": "update" }
}
```

```java
public record GitLabMergeRequestEvent(
        Long workspaceId, Long projectId, Long mrIid, String action, Instant occurredAt
) implements WorkspaceEvent { ... }
```

action에는 허용 목록을 두지 않고 GitLab `object_attributes.action` 원문을 전달한다. GitLab
버전별 새 action이 오더라도 알림 경로가 깨지지 않게 하기 위함이다. 1단계에서는 **모든 MR
action을 발행한다** — action별 분기는 2단계에서 AI 요청 대상을 고를 때 처음 필요해진다.

> **2단계 대비 메모.** AI 판별에 필요한 `oldrev`·`draft`는 그때 이 record에 필드로 추가하되
> `data()`에는 싣지 않으면 SSE 계약이 깨지지 않는다
> ([`JiraBoardUpdated`](../../src/main/java/com/sixmen/backend/notification/event/JiraBoardUpdated.java)가
> 이미 필드와 `data()`를 분리해 둔 패턴이다).

### `gitlab.note`

[sse-notification.md:214](sse-notification.md)에 예약돼 있던 타입을 이번에 구현한다.

```json
{
  "type": "gitlab.note",
  "workspaceId": 5,
  "occurredAt": "2026-08-03T12:40:02Z",
  "data": { "projectId": 17, "mrIid": 42, "action": "create" }
}
```

```java
public record GitLabNoteEvent(
        Long workspaceId, Long projectId, Long mrIid, String action, Instant occurredAt
) implements WorkspaceEvent { ... }
```

**코멘트 본문·작성자·note id를 싣지 않는다.** 프런트는 이 신호를 받고 상세 API를 다시 불러
`discussions`를 통째로 받는다. 본문을 SSE로 보내면 상세 API 응답과 두 벌이 되어 어긋날 수 있다.

두 이벤트 모두 `WorkspaceEvent`의 sealed permits 목록에 등록한다.

## 프런트가 알아야 할 백엔드 제약

**재조회 정책은 프런트가 정한다.** 백엔드는 어느 API를 언제 호출하라고 지시하지 않는다
([sse-notification.md](sse-notification.md), [`JiraBoardUpdated`](../../src/main/java/com/sixmen/backend/notification/event/JiraBoardUpdated.java)에
이미 정해진 관례다). 어떤 카드가 펼쳐져 있는지, 탭이 활성인지, 무엇을 캐시하고 있는지는
백엔드가 알 수 없다.

이 절이 적는 것은 **프런트가 백엔드 코드를 읽지 않으면 알 수 없는 사실**뿐이다. 이걸 모르면
정책을 잘못 세우게 된다. 정책 자체의 권장안과 예시는 프런트 전달 문서
`output/26-08-03-gitlab-sse-publish-spec.md` (전달용 산출물, 커밋하지 않음)에 있다.

### 제약 1 — 목록 → 상세 순서가 강제된다

**목록 API** — MR 카드들을 그린다. 응답 `items[]`에 `iid`·`sha`·`userNotesCount`가 들어 있다.

```text
GET /api/workspaces/{workspaceId}/gitlab/views/merge-requests
```

**상세 API** — 카드 하나를 펼쳤을 때의 리뷰 코멘트와 CI 상태다.

```text
GET /api/workspaces/{workspaceId}/gitlab/views/merge-requests/{iid}?sha={sha}
```

`sha`는 **필수 쿼리 파라미터**이고([컨트롤러](../../src/main/java/com/sixmen/backend/workspace/controller/GitLabMergeRequestReviewViewController.java:35)의
`@NotBlank`), 그 값은 목록 응답의 `items[].sha`를 그대로 넘긴다. 즉 **목록 → 상세 순서가
강제된다.** CI 상태가 커밋 단위라
[서비스](../../src/main/java/com/sixmen/backend/integration/gitlab/service/GitLabMergeRequestReviewViewService.java:63)가
`statuses(..., sha, ...)`로 조회하기 때문이며, 프런트가 이미 아는 값을 넘겨주면 백엔드가 MR을 한 번
더 조회하지 않아도 된다.

### 제약 2 — 같은 이벤트 타입이라고 코드가 바뀐 것은 아니다

`approval`·제목 변경·라벨 변경도 전부 `gitlab.merge_request`로 온다. 이때 상세 응답
(코멘트 + CI)은 바뀌지 않는다. `action` 문자열로 분기하는 것보다 **목록의 `sha` 비교**가
정확하다 — GitLab 버전마다 action 값이 늘어날 수 있고, 백엔드는 원문을 그대로 전달하기 때문이다.

`gitlab.note`는 코드 SHA를 바꾸지 않는다.

### 제약 3 — 목록은 열린 MR만, draft 제외다

[`GitLabTeamFlowResponse.items`](../../src/main/java/com/sixmen/backend/integration/gitlab/service/dto/dashboard/views/GitLabTeamFlowResponse.java)는
열린 MR 중 draft를 뺀 목록이다. 따라서 "목록에서 사라졌다"는 merge·close뿐 아니라
**draft 전환**에서도 발생한다. 사라진 것을 곧 종료로 해석하면 안 된다.

### 제약 4 — `views/my-work` 항목에는 `sha`가 없다

[`GitLabMyWorkItemResponse`](../../src/main/java/com/sixmen/backend/integration/gitlab/service/dto/dashboard/views/GitLabMyWorkItemResponse.java)에는
`sha` 필드가 없어 상세 API를 호출할 수 없다. my-work 카드에서 상세를 열어야 한다면 응답에
`sha`를 추가하는 별도 논의가 필요하다.

### 제약 5 — 상세 응답은 시스템 노트를 이미 걸러낸다

상세 API는 GitLab discussions를 평탄화하고 `system=false`인 일반 Note만 반환한다. 사람이 남긴
리뷰 코멘트는 별도 API 없이 `discussions`에 나타나고, 그 길이는 목록의 `userNotesCount`와
일치한다. 시스템 노트가 Note Hook을 발생시키더라도 상세 응답 내용은 달라지지 않는다.

## 변경 파일 범위

> 아래는 **1단계** 범위다. 2단계에서 추가된 `ai/review` 패키지와 수정 파일은
> [2단계 절](#2단계-ai-리뷰-연동-구현-완료)과 설계 문서를 참조한다. 2단계는 이 표의 파일 중
> `GitLabWebhookReceiver`(AI 분기 + AI Note 무시), `GitLabWebhookPayload`(필드 4개),
> `WorkspaceEvent`(permits에 `AiReviewCompleted`) 셋을 추가로 건드렸다.

| 위치 | 변경 |
|---|---|
| `integration/gitlab/client/GitLabApiClient` | `createProjectHook` 추가(422는 URL을 담은 메시지로), `GitLabProjectHook` record. 삭제는 기존 `deleteProjectHook` 재사용 |
| `workspace/service/WorkspaceSetupService` | PAT 발급 직후 훅 등록, 실패는 로그로 흡수, 롤백 고아 주석 보강 |
| `integration/gitlab/webhook/GitLabWebhookSetupService` | 등록 로직 보유(`register`), `issue`는 삭제 후 재등록, secret 미반환. URL·secret 생성이 여기 있으므로 `WorkspaceSetupService`에 복제하지 않는다 |
| `integration/gitlab/webhook/GitLabWebhookController` | `Idempotency-Key` 수신·전달, `UNKNOWN_PROJECT`를 `401`로 매핑 |
| `integration/gitlab/webhook/GitLabWebhookReceiver` | 전역 secret 검증 제거, connection별 secret 비교, 처리 순서 재배치, Note Hook 분기, `DashboardEventBus` 주입 |
| `integration/gitlab/webhook/dto/GitLabWebhookPayload` | `object_attributes.noteable_type`, 최상위 `merge_request.iid` 추가 |
| `notification/event/WorkspaceEvent` | 두 신규 이벤트를 permits에 등록 |
| `notification/event/GitLabMergeRequestEvent` | 신규 |
| `notification/event/GitLabNoteEvent` | 신규 |
| `resources/application.yml` | `app.integration.gitlab.webhook.secret` 제거 |
| `.env` / `.example.env` | 아래 "환경변수" 절 참조 |
| `docs/conventions/environment.md` | `GITLAB_WEBHOOK_SECRET` 삭제 반영 |
| `docs/flows/sse-notification.md` | `gitlab.merge_request`·`gitlab.note`를 "구현됨"으로 갱신, 예약 표에서 `gitlab.note` 제거 |

`notification/sse`와 `notification/eventbus` 패키지는 변경하지 않는다.

## 환경변수

현재 `.env` 값에 **경로가 중복되는 버그**가 있다.
[`GitLabWebhookSetupService:46`](../../src/main/java/com/sixmen/backend/integration/gitlab/webhook/GitLabWebhookSetupService.java:46)이
`publicBaseUrl + "/api/gitlab/webhooks"`로 조립하는데 값에 이미 경로가 들어 있어
`.../api/gitlab/webhooks/api/gitlab/webhooks`가 된다. **origin만** 넣는다
(`JENKINS_WEBHOOK_PUBLIC_BASE_URL`도 같은 관례다).

```bash
# GitLab이 호출할 수 있는 공개 HTTPS origin. 경로는 코드가 붙인다.
GITLAB_WEBHOOK_PUBLIC_BASE_URL=https://desktop-mr7iih9.tail3b61b0.ts.net
```

`GITLAB_WEBHOOK_SECRET`은 `.env`·`.example.env`·`application.yml`에서 **삭제**한다.

**추가로 필요한 환경변수는 없다.** 이벤트 종류와 `enable_ssl_verification`은 코드에 고정한다.

## 테스트

기존 테스트 파일을 확장한다. 새 파일은 세 개다.

### `GitLabWebhookReceiverTest` (Mockito 단위)

| 케이스 | 기대 |
|---|---|
| 올바른 secret + `Merge Request Hook` + 새 `Idempotency-Key` | `ACCEPTED`, `GitLabMergeRequestEvent` 1회 |
| 올바른 secret + `Note Hook` + `noteable_type=MergeRequest` | `ACCEPTED`, `GitLabNoteEvent` 1회, `mrIid`는 `merge_request.iid` |
| `Note Hook` + `noteable_type=Issue` | `IGNORED_EVENT`, `publish` 0회 |
| `Note Hook`인데 `merge_request.iid` 없음 | `INVALID_PAYLOAD`, `publish` 0회 |
| 다른 워크스페이스의 secret | 인증 실패, `publish` 0회 |
| connection에 secret 미발급 | 인증 실패, `publish` 0회 |
| 미연결 `projectId` | 인증 실패 outcome, `publish` 0회 |
| 같은 `Idempotency-Key` 재전송 | `DUPLICATE`, `publish` 0회 |
| 같은 `Idempotency-Key` + 다른 `projectId` | 각각 `ACCEPTED` (키에 projectId가 섞이는지) |
| `Idempotency-Key` 없음 | payload hash fallback으로 중복 제거 동작 |
| MR Hook에 `iid` 누락 | `INVALID_PAYLOAD`, **`markFirst` 호출 0회** (순서 검증) |
| 파싱 불가 payload | `INVALID_PAYLOAD`, `publish` 0회 |
| `Push Hook` | `IGNORED_EVENT`, `publish` 0회 |
| `publish`가 예외를 던짐 | receipt는 `ACCEPTED` 유지 |
| 발행 내용 | `ArgumentCaptor`로 `workspaceId`·`projectId`·`mrIid`·`action` 확인 |

action 원문 전달은 `approved`·`unapproval` 같이 표에 없는 값으로도 한 건 확인한다.

### `GitLabWebhookControllerTest`

- `Idempotency-Key` 헤더가 receiver 인자로 전달되는지
- `INVALID_SECRET`과 `UNKNOWN_PROJECT`가 **둘 다 `401`**인지 (오라클 차단 회귀 방지)
- 기존 매핑(`ACCEPTED`/`DUPLICATE`/`IGNORED_EVENT` → 204, `INVALID_PAYLOAD` → 400) 유지

### `GitLabApiClientTest` 확장 (직렬화·역직렬화)

- 요청 body에 `merge_requests_events=true`, `note_events=true`, **`push_events=false`**,
  `enable_ssl_verification=true`, `token`이 실리는지
- 응답의 `id`와 이벤트 플래그를 매핑하고, 모르는 필드가 있어도 역직렬화되는지

`MockRestServiceServer`는 쓰지 않는다. `GitLabApiClient` 생성자가
`builder.clone().requestFactory(...)`로 request factory를 교체해 `bindTo(builder)`가 무력화된다.
기존 `GitLabApiClientTest`가 직렬화만 검증하는 이유다.

### `WorkspaceSetupServiceTest` 확장

- 워크스페이스 생성 시 **PAT로** `register`가 1회 위임되는지
- 훅 등록이 실패해도 **워크스페이스 생성은 성공**하는지

### `GitLabWebhookSetupServiceTest`

- `register`가 hookId·callback·암호문 secret을 connection에 채우는지
- `gitlabWebhookId`가 있으면 **삭제 후 재생성**하는지 (**중복 훅 회귀 방지**)
- `gitlabWebhookId`가 null이면 삭제를 시도하지 않는지
- 응답에 secret이 포함되지 않는다
- rotate 후 이전 secret으로는 검증되지 않는다

### 신규 이벤트 테스트

- `GitLabMergeRequestEventTest` — `type()`이 `"gitlab.merge_request"`, `data()`가 세 필드만
- `GitLabNoteEventTest` — `type()`이 `"gitlab.note"`, `data()`에 본문·작성자가 없는지

### `SseNotificationWiringTest` 확장

기존에 `SpringDashboardEventBus` → `@EventListener` → `SseEmitterRegistry` 경로를 검증하므로,
두 신규 이벤트를 발행했을 때 등록된 emitter로 전달되고 SSE event 이름이 각각
`gitlab.merge_request`·`gitlab.note`인지 추가한다.

### 수동 검증 (배포 후)

- 워크스페이스를 새로 만들면 GitLab 프로젝트 **Settings → Webhooks**에 훅이 1개 생기고,
  Merge request events와 Comments만 체크돼 있는지
- MR을 열고 코멘트를 달았을 때 각각 `gitlab.merge_request`·`gitlab.note`가 도착하는지
- Recent events의 응답 코드가 204인지
- 같은 배달을 **Resend**했을 때 SSE가 두 번 오지 않는지
- 수리 엔드포인트를 두 번 호출해도 훅이 1개인지
- 수신 로그에서 시스템 노트가 Note Hook을 발생시키는지, 그리고 MR payload의
  `oldrev`·`draft`·`last_commit.id` 모양을 확인해 2단계 입력으로 삼는다

## 배포 순서

⚠️ **착수 전 10분 확인.** GitLab API로 훅을 만들 때는 UI와 같은 URL 검증을 거친다. ts.net
주소가 admin의 local network 차단 정책에 걸리면 `422`로 거부된다. GitLab UI에서 이 URL로 훅을
수동 등록해 본 적이 없다면 **가장 먼저** 확인한다. 안 되면 설계가 아니라 터널링 방식을 바꿔야
하는 문제다.

secret 전환은 배포만 하면 기존 웹훅이 전부 401이 된다. 순서를 지킨다.

1. 배포 전, 연결된 워크스페이스 목록을 확인한다.
2. 배포한다. 이 시점부터 전역 secret은 통하지 않는다.
3. **GitLab 프로젝트에 수동 등록된 훅을 먼저 삭제한다.** 이 단계는 선택이 아니다 — 코드가 목록
   조회로 중복을 걸러내지 않으므로, 남겨 두면 4번이 훅을 하나 더 만들어 SSE가 두 번 온다.
4. 기존 워크스페이스마다 OWNER가 `POST /api/workspaces/{id}/gitlab/webhook-secret`을 **1회**
   호출한다. 훅이 GitLab에 자동 등록되고 사람이 붙여넣을 값은 없다.
5. GitLab의 **Test → Merge request events**로 204를 확인한다.
6. 대시보드를 열어 SSE 수신을 확인한다.

신규 워크스페이스는 3~4가 필요 없다. 생성 시 자동 등록된다.

## 2단계: AI 리뷰 연동 (구현 완료)

설계 정본은 [`docs/superpowers/specs/2026-08-03-spring-fastapi-ai-review-integration-design.md`](../../../docs/superpowers/specs/2026-08-03-spring-fastapi-ai-review-integration-design.md)다.
여기에는 **1단계 문서의 예측과 달라진 것**만 적는다.

### 흐름

```
MR push → 웹훅 수신(1단계 그대로) → AI 리뷰 분기 → job 저장 → FastAPI 전달
                                                                    │
   ┌──────────── PAT 요청(②) ───────────────────────────────────────┤
   └──────────── 리뷰 결과 callback(③) ─────────────────────────────┘
                    ↓
   결과 저장 → GitLab MR Note 작성 → COMPLETED → ai.review.completed SSE
                    ↓
   프런트가 조회 API(④)로 본문을 가져온다
```

### 1단계 문서의 예측과 달라진 것

| 1단계 예측 | 실제 구현 | 이유 |
|---|---|---|
| `GitLabMergeRequestEvent`를 구독하는 `@Async @EventListener`로 붙여 수신부를 안 건드린다 | **수신부에서 `AiReviewDispatcher`를 직접 호출** | 이벤트의 `data()`에는 `oldrev`·`draft`·`last_commit.id`가 없다. 리스너로 빼려면 이벤트에 필드를 늘려야 하는데, 그건 SSE 계약용 record에 AI 전용 데이터를 얹는 것이다. 분기 조건이 payload에만 있으므로 수신부가 자연스러운 위치다 |
| `oldrev`·`draft`를 `GitLabMergeRequestEvent` 필드로 추가 | **추가하지 않음** | 위와 같은 이유. SSE 계약은 그대로 유지된다 |
| `ai.review`가 정말 필요한지 재검토 | **`ai.review.completed`를 만들었다** | AI Note도 Note Hook으로 돌아오지만 `gitlab.note`는 "사람이 코멘트를 달았다"는 뜻으로 쓰인다. 둘을 섞으면 대시보드가 AI 리뷰를 사람 코멘트로 표시한다. **AI가 쓴 Note는 marker로 걸러 `gitlab.note`를 발행하지 않는다** |
| — | **AI Note 무시 로직이 2단계에 추가됨** | 위 항목의 결과. `object_attributes.note`에 `<!-- ssagy-ai-review:` marker가 있으면 `IGNORED_EVENT` |

> ⚠️ **웹훅의 코멘트 본문 필드는 `note`다.** Notes **API 응답**의 `body`와 이름이 다르다.

### 비동기 처리

1단계 문서의 주의(`@TransactionalEventListener(AFTER_COMMIT)`를 복사하지 말 것)는 **옳았다.**
웹훅 receiver에 트랜잭션이 없어 리스너가 조용히 실행되지 않는다.

`AiReviewDispatcher.dispatchMrReview`에 **`@Async`만** 붙였다. 동기로 두면 FastAPI가 죽었을 때
웹훅 응답이 최대 6초(connect 3s + read 3s) 묶이고, GitLab이 연속 실패로 훅을 자동 비활성화해
**AI 리뷰뿐 아니라 1단계 SSE까지 함께 끊긴다.**

- `@Async`는 반환형이 **`void`/`Future`만** 허용된다(`String` 반환 시 기동 실패).
- `@Async` 예외는 **호출부 try-catch로 잡히지 않는다.** `AiReviewAsyncExceptionHandler`가 받는다.
- 이 핸들러를 `AsyncConfigurer`로 만들면 **공지 분석 테스트의 `SyncAsyncTestConfig`와 충돌**한다
  (Spring은 `AsyncConfigurer`를 하나만 허용). `AsyncUncaughtExceptionHandler` 빈으로만 등록한다.

### 추가된 엔드포인트

| # | 경로 | 인증 |
|---|---|---|
| ② | `POST /internal/ai-review/jobs/{jobId}/gitlab-credential` | 내부 키 |
| ③ | `POST /internal/ai-review/callbacks` | 내부 키 |
| ④ | `GET /api/workspaces/{workspaceId}/ai-reviews/{jobId}` | JWT + 멤버십 |

②③은 `InternalApiKeyFilter` 정규식과 `SecurityConfig` permitAll **양쪽에** 등록했다(1단계 문서
지적대로 한쪽만으로는 동작하지 않는다). ④는 `/api/**`라 `ApiResponse` 봉투로 감싸지므로 리뷰
본문이 **`$.data.review`**에 온다 — ②③은 봉투 없이 나간다(FastAPI가 `resp.json()["pat"]`로 읽는다).

> **② 상태 불일치는 403으로 응답한다.** FastAPI는 401/403이면 재시도 없이 즉시 실패하고,
> 5xx면 재시도한다. 일시 오류와 구분돼야 한다.

### `ai_review_jobs` 테이블

1단계 문서 지적대로 **콜백 payload에 `workspaceId`가 없어** 이 테이블이 SSE 라우팅에도 쓰인다.
스키마는 [`erd.md`](../erd.md#ai_review_jobs) 참조. `headSha` 유효성 검증은 3단계로 미뤘다 —
`SUPERSEDED` 트리거가 없어 "현재 유효한 SHA"를 알 수 없다.

### Note 작성 실패 처리

1단계 문서가 우려한 "Note 실패 시 비2xx가 LLM 재실행을 유발하는 문제"는 **그대로 두기로 했다.**
결과 저장은 이미 커밋됐고 Note 작성만 실패한 상태에서 5xx를 주면 FastAPI가 5회 backoff로
재시도한다 — Spring에 재시도 인프라를 만들지 않아도 된다. 대신 **중복 작성을 marker로 막는다**
(`gitlabNoteId` 확인 → GitLab note 목록에서 marker 조회 → 없으면 작성).

`SKIPPED`(리뷰할 파일 없음)와 `FAILED`는 Note도 SSE도 발행하지 않는다.

## 다음 단계 — 작업 무효화

설계 완료: [**2026-08-03-ai-review-stage2-supersede-cancel.md**](../../../docs/superpowers/specs/2026-08-03-ai-review-stage2-supersede-cancel.md)

- **`SUPERSEDED`/`CANCELLED`** — 새 commit이 오면 이전 SHA 작업 무효화, MR close/merge 시 취소,
  낡은 SHA의 늦은 callback 무시. **지금은 리뷰 도중(60~90초) 새 commit이 오면 낡은 리뷰가
  MR에 달리고 댓글이 쌓인다**
- **Draft ↔ Ready 전환** — `changes.draft` payload를 실측한 뒤 설계한다 (위 문서 §7)
- **전달 재시도** — `PENDING_DELIVERY` 상태는 이미 outbox 모양이라 `@Scheduled` + 컬럼 2개만 붙이면 된다
