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

## 시퀀스

```mermaid
sequenceDiagram
    participant MM as Mattermost
    participant Controller as MattermostOutgoingWebhookController
    participant WebhookService as MattermostOutgoingWebhookService
    participant NoticeService as NoticeAnalysisService
    participant DB
    participant Listener as NoticeAnalysisDispatchListener
    participant AiClient as NoticeAnalysisAiClient
    participant FastAPI as ai 서버

    MM->>Controller: POST /api/mattermost/notices/receive (form data)
    Controller->>WebhookService: isValidToken(token)
    alt 토큰 불일치
        Controller-->>MM: 401
    end
    Controller->>WebhookService: handleTrigger(request)
    WebhookService->>NoticeService: receiveNotice(channelId, channelName, rawText)
    NoticeService->>DB: NoticeAnalysis 저장 (status=PENDING, 트랜잭션 내)
    NoticeService->>NoticeService: ApplicationEventPublisher.publishEvent(NoticeSavedEvent)
    NoticeService-->>Controller: (트랜잭션 커밋)
    Controller-->>MM: 200 OK (즉시 응답, 재게시 없음)

    Note over NoticeService,AiClient: 아래는 별도 빈의 @TransactionalEventListener(AFTER_COMMIT) + @Async에서 실행<br/>(PENDING 저장 트랜잭션이 커밋 완료된 이후에만 시작됨)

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
   `MessageDigest.isEqual`로 토큰을 검증하고, 불일치하면 `401`을 반환한다.
2. **봇/채널 필터링 없음** — 메시지 단위 런타임 필터링은 하지 않는다. 채널-웹훅 매핑
   레지스트리가 등록 시점에 같은 채널에 incoming/outgoing 웹훅이 동시에 등록되지 못하도록
   막아, 자동화 알림 봇의 메시지가 이 경로로 섞여 들어올 수 없다는 것이 구조적으로 보장된다.
3. **PENDING 저장 + 이벤트 발행** — `NoticeAnalysisService.receiveNotice()`가
   `@Transactional` 메서드 안에서 `NoticeAnalysis`를 `PENDING`으로 저장하고,
   `ApplicationEventPublisher.publishEvent(new NoticeSavedEvent(noticeId))`를 호출한 뒤
   반환한다. `channelName`은 optional이며 ai 서버 프롬프트 참고용으로만 함께 저장된다.
4. **즉시 응답** — Mattermost에는 `200 OK`(빈 바디)를 바로 반환해 타임아웃을 방지한다.
   채널에 결과를 재게시하지 않는다.
5. **커밋 이후 비동기 디스패치** — `NoticeAnalysisDispatchListener`(별도 빈)가
   `@Async` + `@TransactionalEventListener(phase = AFTER_COMMIT)`로 이벤트를 받는다. PENDING
   저장 트랜잭션이 커밋 완료된 이후에만 실행되며, 리포지토리에서 엔티티를 다시 조회해
   `rawText`/`channelName`을 얻는다.
6. **ai 서버 호출** — `NoticeAnalysisAiClient.dispatch()`가 `RestClient`로
   `POST /api/v1/notices/analyze`를 호출한다(connect/read 3초, 재시도 없음). FastAPI는 GMS
   분석까지 마치지 않고 `BackgroundTasks` 등록 완료만 응답하므로 이 타임아웃이 짧아도 된다.
7. **호출 자체 실패 처리** — 타임아웃·커넥션 에러 등으로 호출 자체가 실패하면(비2xx 포함)
   `dispatch()`가 `false`를 반환하고, 리스너가 `NoticeAnalysisService.markDispatchFailed()`
   (`@Transactional(propagation = REQUIRES_NEW)`)를 호출해 상태를 `DISPATCH_FAILED`로
   전이시킨다. GMS 분석이 진행됐지만 실패한 경우(`FAILED`)와는 별도 상태값으로 구분한다.
8. **분석 결과 콜백** — ai 서버가 GMS 분석을 마치면 `PATCH /api/ai/notices/{id}`로 결과를
   반영한다. `X-Internal-Api-Key` 헤더는 `InternalApiKeyFilter`가 검증하며, 같은 경로의
   `GET`(프론트 폴링, JWT)과는 메서드 단위로 분리해 검증한다.

## 예외

| 상황 | 처리 |
|---|---|
| Mattermost webhook 토큰 불일치 | `401` |
| ai 서버 호출 자체 실패(타임아웃/커넥션 에러/비2xx) | `DISPATCH_FAILED`로 전이(재시도 없음) |
| `PATCH /api/ai/notices/{id}`의 `X-Internal-Api-Key` 불일치 | `401` |
| `PATCH /api/ai/notices/{id}` 대상 id 없음 | `404` |

## 관련 문서

- ADR: [ai/docs/adr/0001-standalone-python-service.md](../../../ai/docs/adr/0001-standalone-python-service.md),
  [ai/docs/adr/0002-backend-receives-mattermost-webhook.md](../../../ai/docs/adr/0002-backend-receives-mattermost-webhook.md)
- [`../architecture/overview.md`](../architecture/overview.md) — `ai/notice/` 패키지 배치와 AI 어시스턴스 도메인 경계
- [`../ERD.md`](../ERD.md#notice_analyses) — `notice_analyses` 스키마
- ai 서버 쪽 처리: [`../../../ai/docs/flows/notice-analysis.md`](../../../ai/docs/flows/notice-analysis.md)
- 확정 설계 전체: [`../../../ai/docs/mattermost-webhook-confirmed-decisions.md`](../../../ai/docs/mattermost-webhook-confirmed-decisions.md)
