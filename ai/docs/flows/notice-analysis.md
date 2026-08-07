# 공지 분석

## 개요

Mattermost의 지정 채널에 올라오는 메시지를 backend가 공지로 간주해 PENDING으로 저장하고,
ai 서버(이 저장소)에 분석을 위탁한다. ai 서버는 Mattermost를 전혀 알지 못한다 — backend가
넘겨주는 순수 JSON(`noticeId`/`rawText`/`channelName`)만 받아 GMS로 요약·키워드·마감일·
중요도를 추출하고, 결과를 backend에 `PATCH`로 반환한다. Mattermost webhook 수신·토큰 검증·
채널 필터링은 전부 backend 책임이다([ADR-0002](../adr/0002-backend-receives-mattermost-webhook.md),
`backend/docs/flows/notice-analysis.md` 참고).

## 시퀀스

```mermaid
sequenceDiagram
    participant Backend as backend (Java)
    participant Main as main.py (FastAPI)
    participant Notice as features.notice_analysis
    participant Gms as GmsClient
    participant GMS as GMS 게이트웨이
    participant BackendClient

    Backend->>Main: POST /api/v1/notices/analyze (Header: X-Internal-Api-Key)<br/>body: {noticeId, rawText, channelName}
    Main->>Main: core.security.verify_internal_api_key (Depends)
    alt 키 불일치
        Main-->>Backend: 401
    end
    Main->>Main: NoticeAnalysisRequest 스키마 검증
    alt 필수 필드 누락
        Main-->>Backend: 422
    end
    Main->>Main: background_tasks.add_task(_analyze_and_report, notice_id, raw_text)
    Main-->>Backend: 200 {} (BackgroundTasks 등록 완료, 분석은 기다리지 않음)

    Note over Main,GMS: 아래는 BackgroundTasks로 응답 이후 비동기 실행

    Main->>Notice: analyze(raw_text)
    Notice->>Gms: ask(system_prompt, user_prompt)
    Gms->>GMS: POST {gms_base_url}/api.openai.com/v1/chat/completions
    GMS-->>Gms: choices[0].message.content (코드펜스 섞일 수 있음)
    Gms-->>Notice: raw content
    Notice->>Notice: sanitize() → GmsNoticeAnalysis.model_validate_json()
    alt GMS 호출 실패 또는 파싱 실패
        Notice-->>Main: raise NoticeAnalysisFailedError
        Main->>BackendClient: patch_result(notice_id, .failed())
        BackendClient->>Backend: PATCH /api/ai/notices/{id} { status: FAILED }
    else 파싱 성공
        Notice-->>Main: GmsNoticeAnalysis
        Main->>BackendClient: patch_result(notice_id, .success(result))
        BackendClient->>Backend: PATCH /api/ai/notices/{id} { status: SUCCESS, summary, keywords, actionRequired, deadline }
    end
```

## 단계

1. **분석 위탁 수신** — backend가 Mattermost webhook 수신·PENDING 저장·커밋을 마친 뒤
   `POST /api/v1/notices/analyze`를 호출한다. body는 `noticeId`(long), `rawText`(string),
   `channelName`(string, optional)이다.
2. **내부 인증** — `core.security.verify_internal_api_key`(FastAPI `Depends`)가
   `X-Internal-Api-Key` 헤더를 `INTERNAL_API_KEY`와 `hmac.compare_digest`로 비교한다.
   불일치하면 `401`을 반환한다.
3. **스키마 검증** — `NoticeAnalysisRequest`(`schemas/requests.py`)로 검증한다. 필수 필드
   (`noticeId`, `rawText`)가 없거나 타입이 안 맞으면 pydantic이 자동으로 `422`를 반환한다.
4. **즉시 응답** — `BackgroundTasks`로 `_analyze_and_report()`를 등록하고 즉시 `200 {}`을
   반환한다. GMS 분석(최대 15초)을 기다리지 않는다 — backend → ai 호출의 connect/read
   타임아웃이 3초로 짧게 설정된 전제와 맞물린다(`backend/docs/flows/notice-analysis.md`).
5. **GMS 호출·파싱** — `features.notice_analysis.analyze()`가 프롬프트를 만들어
   `gms_client.ask()`를 호출한다. 요청에 `response_format: {"type": "json_object"}`를 실어
   GMS가 코드펜스 없는 순수 JSON을 반환하도록 강제하지만, `sanitize()`로 코드펜스 제거는
   방어적으로 유지한다. 그 결과를 `GmsNoticeAnalysis`로 파싱한다.
6. **결과 반영** — 성공하면 `PATCH /api/ai/notices/{id}`에 `status=SUCCESS`와 결과를,
   실패(GMS 호출 실패 또는 파싱 실패)하면 `status=FAILED`만 보낸다. 이 PATCH 호출 자체가
   실패해도 재시도 큐 없이 로그만 남긴다 — 이 경우 backend의 해당 레코드는 `PENDING`으로
   영구히 남는다.

## 예외

| 상황 | 처리 |
|---|---|
| `X-Internal-Api-Key` 불일치 | `401` |
| 요청 스키마 검증 실패(필수 필드 누락 등) | `422` (pydantic 자동) |
| GMS 호출 실패(타임아웃/네트워크) | `NoticeAnalysisFailedError` → backend에 `status=FAILED` PATCH |
| GMS 응답이 유효한 JSON 스키마가 아님 | `NoticeAnalysisFailedError` → backend에 `status=FAILED` PATCH |
| `PATCH /api/ai/notices/{id}` 실패 | 로그만 남기고 종료. backend 레코드는 `PENDING`에 고착 |

> backend → ai 호출 자체가 실패(타임아웃/커넥션 에러)하는 경우는 이 서버가 요청을 받아보지도
> 못한 상태라 이 표에 없다 — backend가 `DISPATCH_FAILED`로 자체 기록한다
> (`backend/docs/flows/notice-analysis.md#예외`).

## 관련 문서

- ADR: [0001-standalone-python-service.md](../adr/0001-standalone-python-service.md),
  [0002-backend-receives-mattermost-webhook.md](../adr/0002-backend-receives-mattermost-webhook.md)
- 구조: [../architecture/overview.md](../architecture/overview.md)
- backend 쪽 웹훅 수신·PENDING 저장·비동기 디스패치: `backend/docs/flows/notice-analysis.md`
- 확정 설계 전체: [`../mattermost-webhook-confirmed-decisions.md`](../mattermost-webhook-confirmed-decisions.md)
