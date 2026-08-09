# Mattermost 공지 수신과 AI 분석 위탁

## 개요

Mattermost 특정 채널에 올라오는 메시지를 공지로 간주해 PENDING으로 저장하고, 커밋 이후
ai 서버(Python/FastAPI, 저장소 루트 `ai/`)에 분석을 위탁한다. 진입점은
`POST /api/mattermost/notices/receive`(Mattermost Outgoing Webhook)다. Mattermost 관련
로직(webhook 수신, 토큰 검증, 채널-웹훅 레지스트리 기반 등록 시점 검증)은 전부 backend가
전담하며, ai 서버는 순수 JSON만 받아 GMS 호출 결과를 반환한다
([ADR-0002](../../../ai/docs/adr/0002-backend-receives-mattermost-webhook.md)).

용어는 [`../CONTEXT.md`](../CONTEXT.md), 저장 스키마는 [`../ERD.md`](../ERD.md#notice_analyses)를
참조한다. ai 서버 쪽 처리는 [`../../../ai/docs/flows/notice-analysis.md`](../../../ai/docs/flows/notice-analysis.md) 참조.

반별 라우팅(어느 채널이 어느 반인지, 대시보드에 어떻게 실시간 표시되는지)은
[ADR-0020](../adr/0020-mattermost-class-notice-routing.md) 참조.

## 시퀀스

```mermaid
sequenceDiagram
    participant MM as Mattermost
    participant Controller as MattermostOutgoingWebhookController
    participant WebhookService as MattermostOutgoingWebhookService
    participant TeamChannelService as MattermostTeamChannelService
    participant NoticeService as NoticeAnalysisService
    participant DB
    participant SseListener as NoticePostedSseDispatchListener
    participant SSE as 대시보드(SSE)
    participant Listener as NoticeAnalysisDispatchListener
    participant AiClient as NoticeAnalysisAiClient
    participant FastAPI as ai 서버

    MM->>Controller: POST /api/mattermost/notices/receive (form data)
    Controller->>WebhookService: isValidToken(token)
    WebhookService->>TeamChannelService: isValidOutgoingToken(token)
    alt 토큰 불일치
        Controller-->>MM: 401
    end
    Controller->>WebhookService: handleTrigger(request)
    WebhookService->>TeamChannelService: resolveByOutgoingToken(token) → classNumber
    WebhookService->>WebhookService: sourceUrl = teamDomain + postId로 permalink 조립
    WebhookService->>NoticeService: receiveNotice(channelId, channelName, rawText, classNumber, sourceUrl)
    NoticeService->>NoticeService: parseTitle(rawText) — 실패 시(멘션뿐 등) 저장하지 않고 종료
    NoticeService->>DB: NoticeAnalysis 저장 (status=PENDING, 트랜잭션 내)
    NoticeService->>NoticeService: ApplicationEventPublisher.publishEvent(NoticeSavedEvent(id, title, sourceUrl, classNumber))
    NoticeService-->>Controller: (트랜잭션 커밋)
    Controller-->>MM: 200 OK (즉시 응답, 재게시 없음)

    Note over NoticeService,AiClient: 아래는 별도 빈들의 @TransactionalEventListener(AFTER_COMMIT) + @Async에서 실행<br/>(PENDING 저장 트랜잭션이 커밋 완료된 이후에만 시작됨). 한쪽 실패가 다른 쪽을 막지 않는다.

    SseListener->>DB: classNumber로 대상 ACTIVE 워크스페이스 조회
    SseListener->>SSE: 워크스페이스마다 NoticePostedEvent(notice.posted) 발행 (기존 WorkspaceEvent 인프라 재사용)

    Listener->>AiClient: dispatch(noticeId, rawText, channelName)
    AiClient->>FastAPI: POST /api/v1/notices/analyze (Header: X-Internal-Api-Key)
    alt 호출 자체 실패 (타임아웃/커넥션 에러 등)
        AiClient-->>Listener: false
        Listener->>NoticeService: markDispatchFailed(noticeId) (REQUIRES_NEW)
        NoticeService->>DB: status=DISPATCH_FAILED
    else 호출 성공
        FastAPI-->>AiClient: 200 (BackgroundTasks 등록 완료)
    end

    Note over FastAPI: FastAPI가 GMS 분석 완료 후 별도로 콜백(아래)

    FastAPI->>NoticeService: PATCH /api/ai/notices/{id} (Header: X-Internal-Api-Key)<br/>(status=SUCCESS|FAILED, summary, keywords, actionRequired, deadline)
    NoticeService->>DB: NoticeAnalysis 업데이트
```

## 단계

1. **webhook 수신·토큰 검증** — `MattermostOutgoingWebhookController`가 Mattermost Outgoing
   Webhook을 받는다. `MattermostOutgoingWebhookService.isValidToken()`이
   `MattermostTeamChannelService.isValidOutgoingToken()`에 위임한다 — 8개 채널(전체공지 +
   1~7반)마다 다른 토큰을 시드해뒀으므로(`mattermost_team_channels`), 어느 토큰이 왔는지로 어느
   채널인지도 함께 확정된다. 불일치하면 `401`을 반환한다.
2. **봇/채널 필터링 없음** — 메시지 단위 런타임 필터링은 하지 않는다. 채널-웹훅 매핑이 등록
   시점에 같은 채널에 incoming/outgoing 웹훅이 동시에 등록되지 못하도록 막아, 자동화 알림
   봇의 메시지가 이 경로로 섞여 들어올 수 없다는 것이 구조적으로 보장된다.
3. **반 번호·permalink 조립** — `MattermostTeamChannelService.resolveByOutgoingToken()`으로
   토큰이 속한 `MattermostTeamChannel`을 찾아 `classNumber`를 얻는다(null=전체공지).
   `teamDomain`+`postId`로 이 공지 게시물 자신의 permalink(`sourceUrl`)를 조립한다 — 둘 다
   webhook payload에만 있는 값이라 이 시점에만 만들 수 있다.
4. **title 파싱 + PENDING 저장 + 이벤트 발행** — `NoticeAnalysisService.receiveNotice()`가
   먼저 `rawText`에서 title을 파싱한다(마크다운 헤딩 우선, 없으면 첫 줄, 멘션이면 다음 줄,
   이모지 제거). 파싱 결과가 없으면(멘션만 있는 메시지 등) 저장 자체를 스킵하고 종료한다 —
   `receiveNotice()`가 `null`을 반환한다. 성공하면 `@Transactional` 메서드 안에서
   `NoticeAnalysis`를 `PENDING`으로 저장하고 `class_number`/`source_url`을 함께 기록한 뒤,
   `ApplicationEventPublisher.publishEvent(new NoticeSavedEvent(id, title, sourceUrl,
   classNumber))`를 호출한다. `title`은 DB 컬럼이 아니다 — SSE push 전용 휘발성 값이고,
   히스토리 조회용 title은 GMS 분석 결과(`summary`)로 대체 표시한다.
5. **즉시 응답** — Mattermost에는 `200 OK`(빈 바디)를 바로 반환해 타임아웃을 방지한다.
   채널에 결과를 재게시하지 않는다.
6. **커밋 이후 비동기 디스패치(2갈래, 독립)** — `NoticeSavedEvent` AFTER_COMMIT 리스너가 둘이다.
   `NoticeAnalysisDispatchListener`는 ai 서버로 분석을 위탁하고, `NoticePostedSseDispatchListener`
   는 대시보드에 실시간 push한다(아래 "실시간 표시" 참조). 둘 다 `@Async`라 서로 순서를 보장하지
   않으며, 한쪽이 실패해도 다른 쪽은 그대로 진행된다.
7. **ai 서버 호출** — `NoticeAnalysisAiClient.dispatch()`가 `RestClient`로
   `POST /api/v1/notices/analyze`를 호출한다(connect/read 3초, 재시도 없음). FastAPI는 GMS
   분석까지 마치지 않고 `BackgroundTasks` 등록 완료만 응답하므로 이 타임아웃이 짧아도 된다.
8. **호출 자체 실패 처리** — 타임아웃·커넥션 에러 등으로 호출 자체가 실패하면(비2xx 포함)
   `dispatch()`가 `false`를 반환하고, 리스너가 `NoticeAnalysisService.markDispatchFailed()`
   (`@Transactional(propagation = REQUIRES_NEW)`)를 호출해 상태를 `DISPATCH_FAILED`로
   전이시킨다. GMS 분석이 진행됐지만 실패한 경우(`FAILED`)와는 별도 상태값으로 구분한다.
9. **분석 결과 콜백** — ai 서버가 GMS 분석을 마치면 `PATCH /api/ai/notices/{id}`로 결과를
   반영한다. `X-Internal-Api-Key` 헤더는 `InternalApiKeyFilter`가 검증하며, 같은 경로의
   `GET`(프론트 조회, JWT)과는 메서드 단위로 분리해 검증한다.

## 반별 실시간 표시 (조회 + SSE)

상세 설계 근거는 [ADR-0020](../adr/0020-mattermost-class-notice-routing.md) 참조.

- **초기 조회**: `GET /api/ai/notices`(`NoticeAnalysisController.getForCurrentUser()`)는
  쿼리 파라미터 없이 JWT의 `userId`만으로 응답을 결정한다.
  `NoticeAnalysisService.getForCurrentUser()`가 `WorkspaceMemberRepository.findAllByUserId()`
  로 사용자의 소속 워크스페이스를 찾아 그 `Workspace.class_number`를 조회하고(사용자당
  워크스페이스 1개 전제), 전체공지(`class_number IS NULL`) + 그 반 공지를 시간순으로 함께
  반환한다. 워크스페이스 미참여/반 미설정이면 전체공지만 온다.
- **실시간 push**: `NoticePostedSseDispatchListener`가 `classNumber`로 대상 ACTIVE 워크스페이스
  전부를 찾아(`WorkspaceRepository.findAllByClassNumberAndStatus`/`findAllByStatus`) 워크스페이스
  마다 `NoticePostedEvent`(`type=notice.posted`, sealed `WorkspaceEvent`의 구현체)를 발행한다.
  새 SSE 채널을 만들지 않는다 — 기존 `/api/workspaces/{workspaceId}/sse/events`
  (`SseController`/`SseEmitterRegistry`, ADR-0009)를 그대로 재사용하고, 프론트도 이미 연결된
  `WorkspaceSseProvider`로 `notice.posted` 이벤트만 하나 더 구독한다. GMS 분석(최대 15초)을
  기다리지 않고 웹훅 수신 즉시 파싱한 title을 이 이벤트에 실어 보낸다 — DB에는 저장되지 않는
  값이라 프론트가 세션 내 캐시(noticeId → title)로 들고 있다가 표시한다.

## 예외

| 상황 | 처리 |
|---|---|
| Mattermost webhook 토큰 불일치 | `401` |
| ai 서버 호출 자체 실패(타임아웃/커넥션 에러/비2xx) | `DISPATCH_FAILED`로 전이(재시도 없음) |
| `PATCH /api/ai/notices/{id}`의 `X-Internal-Api-Key` 불일치 | `401` |
| `PATCH /api/ai/notices/{id}` 대상 id 없음 | `404` |

## 관련 문서

- ADR: [ai/docs/adr/0001-standalone-python-service.md](../../../ai/docs/adr/0001-standalone-python-service.md),
  [ai/docs/adr/0002-backend-receives-mattermost-webhook.md](../../../ai/docs/adr/0002-backend-receives-mattermost-webhook.md),
  [ADR-0019](../adr/0019-mattermost-user-mapping-by-pairing-code.md) (Mattermost 계정 페어링),
  [ADR-0020](../adr/0020-mattermost-class-notice-routing.md) (반별 라우팅·SSE 재사용)
- [`../architecture/overview.md`](../architecture/overview.md) — `ai/notice/` 패키지 배치와 AI 어시스턴스 도메인 경계
- [`../ERD.md`](../ERD.md#notice_analyses) — `notice_analyses`/`mattermost_team_channels`/
  `mattermost_pairing_codes` 스키마
- ai 서버 쪽 처리: [`../../../ai/docs/flows/notice-analysis.md`](../../../ai/docs/flows/notice-analysis.md)
- 확정 설계 전체: [`../../../ai/docs/mattermost-webhook-confirmed-decisions.md`](../../../ai/docs/mattermost-webhook-confirmed-decisions.md)
