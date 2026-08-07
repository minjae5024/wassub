# GitLab MR 게시 → Mattermost 채널 알림

> GitLab MR이 새로 열리면(`open`), 그 MR의 워크스페이스에 바인딩된 Mattermost 채널에
> **게시자·제목·담당자**를 자동 게시한다.

## 1. 게시 대상 채널 — 워크스페이스 1개당 채널 1개

- `mattermost_team_channels`(전체공지 + 1~7반 고정 8행)와는 **별개** 매핑이다. 그건 반 단위
  공지 채널이고, 이건 워크스페이스(=GitLab 프로젝트) 단위 채널이다.
- 채널을 등록하는 UI/API를 따로 만들지 않는다. 기존 슬래시커맨드 `/on`
  ([ADR-0019](../adr/0019-mattermost-user-mapping-by-pairing-code.md), `MattermostSlashCommandService`)에
  얹는다.
- **`/on`을 입력할 때마다 그 채널로 워크스페이스의 알림 채널이 갱신된다 — last-write-wins.**
  페어링 코드 유무·최초/재입력 여부와 무관하게 동일하게 동작한다:
  - 아직 페어링되지 않은 사용자가 `/on <코드>`로 최초 페어링에 성공하면 → 그 채널
    (`MattermostSlashCommandRequest.channelName()`)로 설정한다.
  - 이미 페어링된 사용자가 어느 채널에서든 `/on`을 입력하면(코드 유무 무관) → 그 채널로
    다시 덮어쓴다.
  - "최초 1회만 바인딩되고 그 뒤엔 안 바뀐다" 같은 특수 케이스를 두지 않는다. `/on`은 어느
    채널에 입력하든 그 채널을 알림 채널로 만든다는 하나의 규칙으로 구현한다.
  - 워크스페이스 멤버 누구나 실행할 수 있고 별도 권한 체크는 없다.
- **채널명(`channel_name`)을 저장한다, `channel_id`가 아니다.** Mattermost incoming webhook의
  `channel` override 파라미터가 채널명 기반이기 때문이다. 채널을 리네임하면 바인딩이 끊기지만,
  올바른 채널에서 `/on`을 다시 치면 즉시 복구된다.
- **팀(team) 구분은 신경 쓰지 않는다.** 전역 incoming webhook 하나
  (`MattermostTeamChannelService.decryptedGlobalIncomingWebhookId()`)가 이미 특정 팀에 종속돼 있고
  `channel` override는 그 팀 안에서만 유효하다 — 이 프로젝트가 단일 Mattermost 팀만 다루는
  전제와 일치한다.
- **재바인딩 UI/API를 만들지 않는다.** last-write-wins라서 `/on`을 다시 입력하는 것 자체가
  복구 수단이다. ADR-0019의 "재발급 UI 없음" 정책은 **MM 계정 페어링**이 깨지는 경우에만
  적용되고, 워크스페이스 알림 채널 설정에는 해당하지 않는다.

### 데이터 모델

| 구분 | 내용 |
|---|---|
| `Workspace` | `mattermost_channel_name` 컬럼(nullable). 아무도 `/on`을 실행하기 전이면 `null`이고, 이 경우 MR 알림은 조용히 스킵한다(옵트인) |
| `MattermostSlashCommandService` | `/on`의 두 분기(이미 페어링된 사용자, `pairByCode` 성공) 모두에서 호출자의 워크스페이스를 조회해 `mattermost_channel_name`을 `request.channelName()`으로 **항상 덮어쓴다** |

사용자는 실질적으로 워크스페이스 1개에만 속한다는 전제
([ADR-0020](../adr/0020-mattermost-class-notice-routing.md))로 `WorkspaceMemberRepository.findAllByUserId()`의
첫 번째 소속 워크스페이스를 쓴다 — `NoticeAnalysisService`의 반 번호 해석과 같은 패턴이다.

## 2. 메시지 내용 — MM 계정 매핑 불필요

- 게시자·담당자는 **GitLab 쪽 실명을 그대로 텍스트로** 박는다. 페어링(ADR-0019)은 §1의 채널
  바인딩에만 쓰이고 이 메시지에는 필요 없다.
- 담당자는 `@{실명}` 형식의 **일반 텍스트**다. Mattermost 실제 멘션(핑)이 아니다 — 멘션이
  동작하려면 MM username이 필요한데 그건 쓰지 않는다. 눈으로 담당자를 식별하는 용도다.
- 담당자가 없는 MR은 담당자 줄을 생략한다. 여럿이면 쉼표로 나열한다.
- **마크다운 특수문자를 이스케이프하지 않는다.** MR `description`(본문)은 파싱 대상에 넣지
  않고 `title`(한 줄) + 실명만 쓰므로 복잡한 마크다운이 섞일 위험이 작다고 보고 원문을 그대로
  게시한다.

### 필드 매핑 (2026-08-05 실측 확정, `lab.ssafy.com` `Merge Request Hook`/`action=open` 기준)

| 표시 항목 | 실제 위치 | 비고 |
|---|---|---|
| 제목 | `object_attributes.title` | draft MR이면 GitLab이 `"Draft: "` 접두어를 붙여 보낸다. 벗기지 않고 그대로 쓴다 — GitLab UI 표시 관례와 같고, 벗기는 파싱은 원래 제목이 "Draft:"로 시작하는 경우를 오탐한다 |
| 게시자 실명 | top-level `user.name` | **`object_attributes`에는 `author_id`(숫자)만 있고 이름이 없다.** `user`는 "이 웹훅을 발생시킨 행위자"라 작성자와 항상 같다는 보장이 없지만, **`action=open`만 다루므로**(§3) "MR을 연 사람 = 작성자"가 항상 성립한다. 다른 action까지 다루면 이 가정은 깨진다 |
| 담당자 실명 | top-level `assignees[].name` | `object_attributes.assignee_id`/`assignee_ids`는 숫자 ID뿐이라 못 쓴다. 실측 payload에는 단수 `assignee` 없이 `assignees` 배열만 온다 — 항상 배열로 다루고, 미배정 시 `null`·빈 배열 모두 방어한다 |
| MR URL | `object_attributes.url` | 그대로 사용 |

> **PAT enrichment 불필요.** `assignees[].name`에 실명이 이미 들어있어 GitLab API 추가 호출이
> 필요 없다. 웹훅 payload만으로 메시지가 완성되므로 §4의 "우리 DB에 아무것도 쓰지 않는다"는
> 전제가 성립한다.

### 메시지 포맷

```
📣 새 MR: {title}
게시자: {user.name}
담당자: @{assignees[0].name}, @{assignees[1].name}
{object_attributes.url}
```

담당자가 없으면 "담당자:" 줄 자체를 생략한다. 조립은
`GitLabMergeRequestMattermostMessageFormatter`가 담당한다.

## 3. 트리거 조건 — `open` 액션만

GitLab MR 웹훅의 `object_attributes.action`으로는
`open`/`update`/`approve`/`merge`/`close`/`reopen`이 온다
([`sse-notification.md`](sse-notification.md) 참조). **`open`만** 게시 대상이다 — 이후 액션까지
게시하면 MR 하나가 채널을 여러 번 울린다.

## 4. 아키텍처 — 웹훅 응답과 MM 호출을 비동기 분리

`GitLabWebhookReceiver.receive()`는 이미 시크릿 검증·페이로드 파싱·`WorkspaceToolConnection`
역조회·Redis 중복제거(`GitLabWebhookDeduplicator`)를 모두 수행한다. 그 흐름을 재사용하고
`ACCEPTED` + `action=open`일 때 이벤트 발행 한 줄만 추가한다.

```mermaid
sequenceDiagram
    participant GL as GitLab
    participant Ctl as GitLabWebhookController
    participant Rcv as GitLabWebhookReceiver
    participant Pub as ApplicationEventPublisher
    participant Ntf as GitLabMergeRequestMattermostNotifier
    participant MM as MattermostIncomingWebhookClient

    GL->>Ctl: POST /api/gitlab/webhooks (Merge Request Hook, action=open)
    Ctl->>Rcv: receive(event, secret, webhookId, payload)
    Rcv->>Rcv: 시크릿 검증 · 파싱 · WorkspaceToolConnection 역조회 · Redis 중복제거
    alt ACCEPTED and action == "open"
        Rcv->>Pub: publishEvent(GitLabMergeRequestOpenedEvent(workspaceId, payload))
    end
    Rcv-->>Ctl: Receipt
    Ctl-->>GL: 204 No Content
    Note over Pub,Ntf: 웹훅 응답과 무관하게 비동기 진행
    Pub-->>Ntf: @Async @EventListener
    Ntf->>Ntf: Workspace 조회 → status != ACTIVE면 스킵, mattermostChannelName null이면 스킵
    Ntf->>MM: send(webhookId, MattermostMessagePayload(text, channelName))
```

- **이벤트는 필드를 풀어헤치지 않고 `GitLabWebhookPayload`를 그대로 담는다.**
  `GitLabMergeRequestOpenedEvent(Long workspaceId, GitLabWebhookPayload payload)` — 리스너가 §2의
  포매터를 재파싱 없이 그대로 호출할 수 있게 하기 위함이다. 내부 리스너 하나만 구독하는
  사실상의 메서드 호출 대체물이라, `WorkspaceEvent`처럼 프런트와 스키마를 맞출 필요가 없다.
- **`DashboardEventBus`/`WorkspaceEvent`를 쓰지 않는다.** 그건 브라우저 SSE 전달 계약 전용
  sealed interface([`CONTEXT.md`](../CONTEXT.md))이고 이 알림은 SSE와 무관한 별개 관심사다.
  게다가 `GitLabMergeRequestEvent`는 모든 action을 흘려보내므로 거기에 얹으면 `open`이 아닌
  이벤트까지 채널에 게시된다. 대신 plain `ApplicationEventPublisher`를 쓴다.
- **`@TransactionalEventListener(AFTER_COMMIT)`을 쓰지 않는다.** `NoticePostedSseDispatchListener`는
  `NoticeAnalysis` row 커밋을 기다려야 해서 그 방식을 썼지만, 이 흐름은 우리 DB에 아무것도 쓰지
  않는다 — 기다릴 트랜잭션이 없으므로 plain `@EventListener` + `@Async`로 충분하다.
- **워크스페이스 상태를 확인한다.** `GitLabWebhookReceiver`의 `WorkspaceToolConnection` 역조회는
  워크스페이스 `status`를 보지 않는다 — `ENDED`여도 GitLab 프로젝트에 웹훅이 남아 있으면 이벤트가
  계속 발행된다. 리스너에서 `Workspace` 단건 조회 후 `status == ACTIVE`를 확인한다.
- **리스너 내부에서 예외를 반드시 잡는다.** `@Async` 메서드는 반환형이 void라 예외가 호출자로
  전파되지 않는다. 메서드 안에서 try-catch + **1회 재시도** 후 로그만 남기고 삼킨다. 웹훅
  발신자(GitLab)는 이미 204를 받았으므로 재시도 대상이 아니다.
- **커스텀 스레드풀을 도입하지 않는다.** `AsyncSchedulingConfig`가 `@EnableAsync`만 켜두고 커스텀
  `Executor`를 등록하지 않은 것이 이미 이 코드베이스의 관행이다(기본 `SimpleAsyncTaskExecutor`).
- **중복제거를 새로 만들지 않는다.** `GitLabWebhookDeduplicator`가 같은 웹훅 배달의 중복 이벤트
  발행 자체를 이미 막는다.
- **시크릿 검증과는 무관하다.** `GitLabWebhookReceiver.secretMatches()`는 워크스페이스별로 DB에
  암호화 저장된 secret을 상수시간 비교한다. 이 리스너는 그 결과(`workspaceId`)만 받으므로 시크릿
  구조를 알 필요가 없다.

### 왜 폴링/아웃박스가 아닌가

폴링(스케줄러 + PENDING 테이블)도 검토했으나 채택하지 않는다.
[ADR-0009](../adr/0009-sse-notification-architecture.md)가 SSE 알림에 든 근거와 같다 — 단일
인스턴스, 알림 유실이 치명적이지 않음(GitLab MR 페이지가 항상 원본), 작은 트래픽. 폴링은 지연과
새 테이블·스케줄러 비용만 늘린다.

## 5. 운영 시 확인할 것

MR을 열었는데 알림이 오지 않으면 순서대로 확인한다.

1. **`action=open`인가.** update/merge/close는 설계상 발송하지 않는다(§3).
2. **알림받을 채널에서 `/on`을 실행했는가.** `workspaces.mattermost_channel_name`이 `null`이면
   조용히 스킵된다(§1).
3. **워크스페이스가 `ACTIVE`인가.** `ENDED`면 스킵된다(§4).
4. **전체공지 채널에 incoming webhook이 시드됐는가.** 없으면 리스너가
   `"전체공지 채널의 incoming webhook이 설정되어 있지 않습니다"` 에러 로그를 남기고 스킵한다
   (`MATTERMOST_TEAM_ALL_INCOMING_WEBHOOK_ID`).

## 관련 문서

- [`notice-analysis.md`](notice-analysis.md) — Mattermost 공지(반 채널) 실시간 표시. 이 문서의
  "워크스페이스 채널"과는 **별개 매핑**임에 주의.
- [`gitlab-mr-webhook-sse.md`](gitlab-mr-webhook-sse.md) · [`sse-notification.md`](sse-notification.md)
  — `GitLabWebhookReceiver`의 기존 수신·중복제거 로직과 `WorkspaceEvent`/`DashboardEventBus`가
  SSE 전용임을 설명.
- [ADR-0009](../adr/0009-sse-notification-architecture.md) — 단일 인스턴스 전제의 경량 이벤트 방식
  (§4 "왜 폴링이 아닌가"가 그대로 원용).
- [ADR-0019](../adr/0019-mattermost-user-mapping-by-pairing-code.md) — 페어링 슬래시커맨드 흐름
  (§1이 재사용).
- [ADR-0020](../adr/0020-mattermost-class-notice-routing.md) — "사용자당 워크스페이스 1개" 전제.
