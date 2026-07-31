# Mattermost Outgoing Webhook 통합 리팩토링 — 구현 전 확정 사항

> **상태: 구현 완료 (2026-07-30)**. 아래 §3의 모든 확정 사항(엔드포인트, 인증 헤더/키 이름,
> env 변수 정리, 비동기 구조, 테스트 재편 등)이 코드에 그대로 반영됐다. 이 문서는 **그 결정이
> 내려진 이유와 검토 과정**을 보존하는 역사적 기록이며, **현재 동작을 확인하려면** 아래를 우선
> 참조한다 — 이 문서와 코드가 어긋나면 그쪽이 최신이다.
>
> - ADR: [0001-standalone-python-service.md](adr/0001-standalone-python-service.md),
>   [0002-backend-receives-mattermost-webhook.md](adr/0002-backend-receives-mattermost-webhook.md)
> - Flow: [`flows/notice-analysis.md`](flows/notice-analysis.md), `backend/docs/flows/notice-analysis.md`
> - 구조: [`architecture/overview.md`](architecture/overview.md)
>
> **문서 성격**: 이 문서는 실제 구현 시작 전에 **확정된** 결정사항만 모은다. 아직 결정되지 않은
> 사항은 [`mattermost-webhook-pending-decisions.md`](mattermost-webhook-pending-decisions.md)를 본다.
> 실제 구현 경과·트러블슈팅 기록은 [`notice-analysis-implementation-log.md`](notice-analysis-implementation-log.md)를 본다.

## 1. 개요 및 목적

현재 Mattermost Outgoing Webhook 엔드포인트가 Spring 백엔드와 FastAPI(AI 서버)로 파편화되어 있다.
이를 **Mattermost ➔ Spring(백엔드) ➔ FastAPI(AI 서버)** 전체 경로로 단일화 및 통합한다.
모든 데이터 무결성 관리, 보안/토큰 검증, 채널/봇 필터링, DB 원본 레코드 저장은 Spring 백엔드가
전담하며, FastAPI는 Pure AI 어시스턴스 기능(GMS LLM 호출 및 분석)에 집중한다.

## 2. 검토 배경 (원본 계획 대비 리뷰에서 짚은 문제점)

원래 별도 계획 초안이 backend 컨벤션 관점에서 리뷰되었고, 그 결과 아래 문제점들이 확인되어
이번 확정 사항의 근거가 되었다.

- **기존 backend 인프라와의 충돌/중복 미검토**: 계획 초안이 `/api/mattermost/notices`라는 새 경로를
  제안했는데, 이미 backend에 `POST /api/mattermost/webhook/outgoing`(`SecurityConfig`에 `permitAll`
  등록, 토큰 검증 후 `log.info`만 남기는 스텁)이 존재한다는 사실이 초안에 반영돼 있지 않았다. 또한
  `ai/`(FastAPI)의 `POST /mattermost/notice`가 Mattermost Outgoing Webhook을 **직접** 수신해 공지
  분석을 트리거하고 있어(`ai/docs/adr/0001-standalone-python-service.md` 결정 3), Mattermost outgoing
  webhook을 받는 지점이 backend 스텁과 ai 서버 두 곳으로 파편화된 상태였다.
- **문서화 라우팅 미이행**: backend `AGENTS.md` 라우팅 표 기준 "새 엔드포인트"/"웹훅 흐름 변경"/
  "되돌리기 힘든 아키텍처 결정" 세 가지에 해당하는데 초안에 반영 계획이 없었다.
- **실패 케이스 정의 부재**: Spring → FastAPI 호출 자체가 실패(타임아웃 등)하는 경우를 구분해야
  하는데 시퀀스 다이어그램에 이 분기가 없었다. DB에 PENDING 저장 + Mattermost엔 이미 200 응답한
  뒤라 실패해도 드러나지 않고 영구 PENDING으로 남을 수 있었다.
- **응답 포맷 표준과의 관계 불명시**: Mattermost outgoing webhook은 빈 바디 응답이 필요해
  `code.md` §6 표준(`ApiResponse`/`ErrorResponse`)을 의도적으로 벗어나야 하는데, 초안에 이 예외가
  명시돼 있지 않았다.
- **계층 책임(Controller/Service) 경계 불명확**: 다이어그램상 컨트롤러가 토큰 검증·필터링을 직접
  하는 것처럼 그려져 있어 기존 패턴(컨트롤러는 서비스에 위임)에 맞출 필요가 있었다.
- **비동기 처리 방식 미확정**: "Spring `@Async` / Event"로 두 방식을 병기해 결정을 미뤄뒀었다.
- **환경변수 관리 언급 없음**: 새로 필요한 설정값 추가 절차와, `MATTERMOST_OUTGOING_WEBHOOK_TOKEN`이
  backend 전담 검증으로 바뀌면 ai 쪽 값을 어떻게 정리할지가 빠져 있었다.

## 3. 확정된 아키텍처 및 엔드포인트 명세

### 1) 백엔드 단일 수신 접점 통합 및 경로 명명

- **엔드포인트**: `POST /api/mattermost/notices/receive` — **확정.**
- 기존 `integration/mattermost/webhook/outgoing` 구조와 `MattermostOutgoingWebhookService.isValidToken()`
  검증 로직을 **재사용**한다. 새 도메인·새 경로를 처음부터 만들지 않는다.
- 백엔드 API 컨벤션(`/api/{domain}/{resource}` + 행위 명사)을 준수하며, `webhook`/`outgoing` 같은
  기술 명칭 대신 비즈니스 역할(공지 수신)을 명시한다.
- **웹훅 수신 주체를 backend 단일 접점으로 통합한다.** ai 서버는 이후 Mattermost로부터 **직접**
  webhook을 받지 않으며, 대신 backend가 받아 넘겨주는 요청만 처리한다.
- **경로 처리 방식: rename으로 확정.** 기존 `/api/mattermost/webhook/outgoing` 경로는 삭제하고
  `SecurityConfig.PUBLIC_PATHS`에서도 제거한다. `/api/mattermost/notices/receive` 하나만 공개 경로로
  남긴다 — 옛 경로를 남겨두면 이번 리팩토링의 목적(단일 수신 접점 통합)과 모순되므로 병존시키지
  않는다.

### 2) Backend ➔ FastAPI 내부 통신 규격

- **FastAPI 엔드포인트**: `POST /api/v1/notices/analyze`
- **인증 방식**: HTTP Header `X-Internal-Api-Key` 경량 인증 적용 — **기존 방식 재사용으로 확정**
  (새 인증 스킴을 만들지 않는다). 포트 노출 실수 시 LLM API 무단 호출 및 비용 오남용을 방지한다.
- **환경변수 키**:
  - Backend: `INTEGRATION_AI_API_KEY`, `INTEGRATION_AI_BASE_URL` (backend → ai 호출용)
  - AI Server: `INTERNAL_API_KEY` (backend → ai 호출 수신 검증용)
  - **ai → backend 방향(PATCH 콜백)은 별도 키를 유지하며, 이름을 `INTERNAL_AI_API_KEY`로 통일한다
    — 확정.** backend→ai 키와 ai→backend 키를 하나로 합치지 않는다. 구현 로그에 남아있던
    `INTERNAL_AI_API_KEY`/`AI_INTERNAL_API_KEY` 표기 혼재는 `INTERNAL_AI_API_KEY`로 정리한다.
- **`POST /api/v1/notices/analyze` 요청 페이로드 — 확정**:
  - `noticeId` (long) — ai가 이후 PATCH 콜백에서 사용할 식별자
  - `rawText` (string) — 공지 원문
  - `channelName` (string, optional) — 프롬프트 참고용
- **`channelName`의 출처 — 확정.** `NoticeAnalysis` 엔티티에 `channel_name` 컬럼을 추가해
  webhook 수신 시점(`channel_id`와 함께)에 저장한다. §3-3의 `NoticeSavedEvent`는 여전히
  `noticeId`만 담고, 커밋 이후 리스너가 리포지토리에서 엔티티를 다시 조회해 `rawText`와
  `channelName`을 함께 읽어 ai 서버 요청 바디를 구성한다 — 이벤트 페이로드를 늘리지 않으면서도
  optional 필드인 `channelName`을 실제로 실어보낼 수 있게 하는 절충이다.
- **ai 서버 `.env`에서 제거 대상 — 확정**: `MATTERMOST_OUTGOING_WEBHOOK_TOKEN`,
  `MATTERMOST_BOT_USERNAME`, `MATTERMOST_ALLOWED_CHANNEL_NAMES`. Mattermost 관련 로직이 전부
  backend 전담으로 확정되었으므로 ai 서버는 이 값들을 더 이상 알 필요가 없다.

### 3) 처리 흐름 및 비동기 실행

- Spring 백엔드는 Mattermost에 즉시 `200 OK`(빈 바디 `ResponseEntity<Void>`)를 응답하여 타임아웃을
  방지한다.
- **비동기 트리거 방식 — 확정 (B안)**: `receiveNotice()` 등 PENDING 저장을 수행하는 `@Transactional`
  메서드 안에서 다른 서비스의 `@Async` 메서드를 직접 호출하지 않는다. 대신 저장 직후
  `ApplicationEventPublisher.publishEvent(new NoticeSavedEvent(noticeId))`만 호출하고 메서드를
  종료한다. 이 이벤트를 받는 리스너는 **별도 클래스(다른 빈)**에 두고,
  `@Async` + `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)`를 함께 적용한다.
  이로써 FastAPI 호출은 PENDING 저장 트랜잭션이 **커밋 완료된 이후에만** 나가는 것이 보장되며,
  같은 클래스 내 self-invocation으로 `@Async`가 무시되는 문제도 피한다. "Spring `@Async` / Event"로
  병기되어 있던 기존 표현은 이 조합으로 명확화한다.
- **Spring → FastAPI 호출 자체의 실패는 정상 PENDING과 구분해서 처리한다 — 원칙 확정.**
  **구체적인 상태값도 확정**: `NoticeAnalysisStatus`에 호출 자체 실패(타임아웃/커넥션 에러 등,
  FastAPI가 요청을 받아보지도 못한 경우)를 표현하는 새 상태값 `DISPATCH_FAILED`를 추가한다.
  GMS 분석이 진행됐지만 실패한 경우(`FAILED`)와는 별도 enum 값으로 명확히 구분하며, HTTP
  상태코드(502/503 등) 매핑 자체는 별도로 관리하지 않는다 — Spring `@Async` 흐름이라 Mattermost에는
  이미 200이 응답된 뒤이므로 호출 실패 시의 HTTP 코드는 외부로 전달되지 않고 내부적으로
  `DISPATCH_FAILED` 상태 기록으로만 남긴다.
- **`DISPATCH_FAILED` 기록 시 트랜잭션 전파 방식 — 확정**: `@TransactionalEventListener(AFTER_COMMIT)`
  리스너 메서드(또는 그 안에서 실패 시 호출하는 서비스 메서드)에 `@Transactional(propagation =
  Propagation.REQUIRES_NEW)`를 명시적으로 건다. 이 메서드는 반드시 프록시를 거쳐(같은 클래스 내
  self-invocation 금지) 호출되어야 하며, 이는 `@Async` self-invocation 문제와 동일한 이유다.

### 4) 로직 분담 아키텍처

**Mattermost 관련 로직은 전부 backend가 전담한다.** Webhook 수신, 토큰 검증, 채널 등록 검증, DB
저장까지 모두 backend 책임. ai 서버는 Mattermost를 전혀 알지 못하며, backend가 넘겨주는 **순수
JSON**(공지 원문 등)만 입력으로 받아 GMS를 호출해 분석하고, 결과를 정해진 포맷으로 backend에
반환한다. 그 결과를 어디에 저장할지, 어디로 다시 보낼지(DB, Mattermost 재게시 등)는 전적으로
backend가 결정한다.

**봇/채널 필터링 방식 — 확정 (레지스트리 기반 등록 시점 검증으로 대체):**

- **비허용 채널(allowed channel names) 필터링 기능 자체를 제거한다.** 관련 환경변수
  (`MATTERMOST_ALLOWED_CHANNEL_NAMES`)와 로직을 완전히 삭제한다.
- **봇 자기 자신 메시지 필터링(`MATTERMOST_BOT_USERNAME`)도 제거한다.** 이 필터는 원래
  "outgoing 응답이 같은 채널의 incoming으로 되먹임되어 무한루프가 발생하는 것"을 막기 위한
  것이었으나, 근본 원인은 **한 채널에 incoming과 outgoing이 동시에 걸려있는 설정 자체**에 있다.
  런타임에 메시지 단위로 걸러내는 대신, **채널에 incoming/outgoing 웹훅이 동시에 등록되지
  못하도록 등록 시점에 막는 방식**으로 대체한다 — incoming으로 등록된 채널은 outgoing으로
  등록할 수 없고, 그 역도 마찬가지다.
- 이 상호배타 검증은 **채널-웹훅 매핑 레지스트리**(팀별 웹훅 사전 프로비저닝 + GUI에서 채널
  ID·in/out 여부만 입력받아 저장하는 DB 테이블)를 **그대로 재사용**한다. notice-analysis
  리팩토링을 위해 별도의 채널 매핑 테이블을 새로 만들지 않는다.
- 따라서 outgoing webhook을 통해 backend로 들어오는 메시지는, 그 채널이 애초에 incoming이
  등록될 수 없는 채널이므로 자동화 알림 봇의 메시지가 섞여 들어올 수 없다는 것이 **등록 시점에
  구조적으로 보장**된다. 런타임에서 별도의 메시지 단위 필터링(누가 보냈는지 등)은 더 이상
  필요하지 않다.
- 검토했으나 채택하지 않은 대안: 특정 사용자/토큰 기준 레이트리밋(예: 3초 100회 초과 시 차단).
  이는 "짧은 시간 폭주하는 어뷰징/장애" 문제에는 유효하나, "봇 메시지가 정상 속도로 계속
  유입되어 매번 오분석되는" 문제 자체는 해결하지 못해 채택하지 않는다.

### 5) 계층 분리

**backend는 항상 Controller/Service 계층을 분리한다.** 기존 컨벤션(`code.md` §4~5)을 예외 없이
따른다.

**ai(Python) 서버는 별도로 결정 — 확정**: ai 서버는 backend와 독립된 별도 서버이므로 backend의
계층분리 원칙을 따를 의무가 없으며 참고만 한다. ai 서버는 자체 컨벤션(`main.py`가 라우팅,
`features/{기능}.py`의 `analyze()`가 서비스 역할까지 겸함)을 그대로 유지하고, 명시적인
Controller/Service 계층 분리는 도입하지 않는다.

### 6) Backend → FastAPI 호출 클라이언트 및 실패 처리 — 확정

- **HTTP 클라이언트**: `RestClient` — 확정. `MattermostIncomingWebhookClient`가 이미 `RestClient`를
  쓰고 있어 통일한다.
- **타임아웃**: connect 3초 / read 3초 — 확정. [`backend/docs/conventions/code.md`](../../backend/docs/conventions/code.md)의
  httpx 타임아웃 규칙(GMS 15초, backend 5초)은 ai 서버가 내보내는 호출 기준이라 이 방향(Spring → FastAPI)에는
  적용되지 않으므로 별도로 정한다. FastAPI가 이 호출에서 하는 일은 GMS 분석까지 마치는 게 아니라
  `BackgroundTasks` 등록 완료만 응답하는 것이므로(§4의 시퀀스 참고), GMS의 최대 15초 지연을 Spring이
  기다릴 필요가 없다.
- **재시도: 하지 않는다 — 확정.** 실패 시 바로 `DISPATCH_FAILED`로 전이한다. ai→backend 방향
  호출([`backend/docs/conventions/code.md`](../../backend/docs/conventions/code.md)의 `httpx.HTTPTransport(retries=1)`)과 달리 이 방향은 재시도가
  안전하지 않다 — 재시도하면 FastAPI가 `BackgroundTasks`를 중복 등록해 GMS를 두 번 호출하고 PATCH
  콜백도 중복 발생할 수 있다.

### 7) Phase 1 임시 산출물 정리 — 확정

- **`POST /api/ai/notices`(생성) 엔드포인트와 `NoticeAnalysisCreateRequest`/
  `NoticeAnalysisCreateResponse` DTO는 삭제한다 — 확정.** 확정된 시퀀스(§4)에서 PENDING 저장은
  Spring이 webhook 수신 시 자체적으로 수행하므로, ai 서버가 id 발급을 위해 이 엔드포인트를 호출하는
  흐름 자체가 없어졌다. 다른 용도로 남기지 않는다.
- **`InternalApiKeyFilter` 적용 경로는 `PATCH /api/ai/notices/{id}` 하나만 남긴다 — 확정.** 위 삭제에
  따른 당연한 귀결.

### 8) 문서화 정책

- Flow 문서는 **분리 관리**한다(`ai/docs/flows/`, `backend/docs/flows/`).
- `documentation.md`의 "한 종류의 정보는 한 곳에만" 원칙에 대한 의도적 예외로, 필요하면 두 문서에
  내용 중복을 허용한다(관점이 다르므로 완전한 중복은 아니지만, 겹치는 서술이 생겨도 괜찮다는 뜻).
- **Flow 문서 포맷 및 파일명 — 확정**: `ai/docs/flows/notice-analysis.md`(ai 서버 관점: backend로부터
  JSON 수신 → GMS 호출 → PATCH 콜백)와 `backend/docs/flows/notice-analysis.md`(backend 관점: webhook
  수신 → 필터링 → ai 호출 → DB 저장)를 대칭되는 이름으로 각각 신설한다. 포맷은 이 문서(§4)가 쓰고
  있는 방식 그대로 — Mermaid `sequenceDiagram` + 번호 매긴 텍스트 설명 — 을 컨벤션으로 채택한다.
  (참고: 리팩토링으로 기존 구현이 전면 재작업되는 단계라 참고할 만한 기존 flow 문서가 없어, 지배적
  형식을 조사하는 대신 이 방식을 새로 컨벤션화했다.)
- **ADR 작성 — 확정**: `ai/docs/adr/0001-standalone-python-service.md`의 "결정 3"(Mattermost는 AI
  서버가 직접 수신)을 뒤집는 새 ADR을 작성한다. 0001을 supersede하는 링크를 포함한다.

### 9) FastAPI 인증 검증 로직의 위치 — 확정

`X-Internal-Api-Key` 검증은 FastAPI `Depends` 기반 함수로 만들어 `core/security.py`에 둔다.
`main.py`에 인라인으로 검증 로직을 두지 않는다 — `core/config.py`와 병렬 구조를 유지해 `core/`가
설정·인증 같은 횡단 관심사를 전담하게 한다. 이미 [`backend/docs/conventions/code.md`](../../backend/docs/conventions/code.md) "인증" 섹션에
반영되어 있다.

### 10) 신규 요청 스키마 클래스명 및 필드 — 확정

`POST /api/v1/notices/analyze` 요청 스키마는 `NoticeAnalysisRequest`(`schemas/requests.py`)로
정의한다. 필드는 `notice_id`(alias `noticeId`), `raw_text`(alias `rawText`),
`channel_name`(alias `channelName`, optional)이며, 기존 들어오는 스키마 컨벤션
(`ConfigDict(populate_by_name=True)` + `Field(alias=...)`)을 그대로 따른다.

### 11) `BackgroundTasks` 이중 비동기 구조 — 유지로 확정

FastAPI는 `POST /api/v1/notices/analyze` 요청에서 GMS 호출까지 마치지 않고 `BackgroundTasks`
등록 완료 후 즉시 응답하는 기존 구조를 그대로 유지한다. 근거: §3-6에서 Spring→FastAPI 타임아웃을
connect/read 3초로 짧게 설정한 것 자체가 "FastAPI가 GMS 응답(최대 15초)을 기다리지 않고 바로
응답한다"는 전제 위에 서 있으므로, `BackgroundTasks` 구조를 없애고 동기 처리로 바꾸면 이 타임아웃
설계와 충돌한다.

### 12) pytest 웹훅 필터링 테스트 재편 — 확정

기존 4종(잘못된 토큰 / 비허용 채널 / 봇 메시지 / 정상 흐름)을 아래 4종으로 교체한다:
정상 요청(200 + `BackgroundTasks` 등록 확인), 잘못된 `X-Internal-Api-Key`(401), 필수 필드
누락(pydantic 자동 422), GMS 호출 실패 시 `BackgroundTasks` 내부 처리(로그 기록 +
`PATCH /api/ai/notices/{id}`로 FAILED 전송 확인).

### 13) `python-multipart` 의존성 제거 — 확정

Mattermost Outgoing Webhook의 Form 파싱(구 `POST /mattermost/notice`)이 없어지고 신규
`POST /api/v1/notices/analyze`는 JSON body(`NoticeAnalysisRequest`)만 받으므로
`python-multipart`는 더 이상 필요 없다. `pyproject.toml`/`uv.lock`에서 제거한다.

### 14) `AI_INTERNAL_API_KEY` → `INTERNAL_AI_API_KEY` 이름 통일 반영 범위 — 확정

`clients/backend_client.py`, `core/config.py`, `ai/.env`, `ai/.env.example`을 `INTERNAL_AI_API_KEY`로
일괄 반영한다. 추가로 구현 시점에 저장소 전체를 `AI_INTERNAL_API_KEY`로 grep해서, 위 4개 파일
외에 다른 곳(`schemas/requests.py`, `main.py`, 테스트 코드 등)에 옛 이름이 남아있지 않은지
확인하는 항목을 체크리스트에 포함한다.

### 15) backend 비동기(`@TransactionalEventListener` + `@Async`) 테스트 전략 — 확정 (하이브리드)

대부분의 테스트(정상 흐름, `DISPATCH_FAILED` 전이 등 비즈니스 로직 검증)는 테스트 프로파일에서
`TaskExecutor` 빈을 동기 실행 구현체로 교체해 결정론적으로 검증한다. 다만 "이벤트 리스너가
실제로 트랜잭션 커밋 이후에만 실행되는가"(`AFTER_COMMIT` 자체가 지켜지는지)는 동기 교체로는
검증할 수 없으므로, 이 항목 하나만 실제 비동기 상태를 유지한 채 `Awaitility`로 폴링 검증하는
별도 테스트로 남긴다.

## 4. 확정된 시스템 시퀀스 및 처리 흐름

```mermaid
sequenceDiagram
    participant MM as Mattermost
    participant Spring as Spring Boot (백엔드)
    participant DB as Database
    participant FastAPI as FastAPI (AI 서버)
    participant GMS as GMS 게이트웨이

    MM->>Spring: POST /api/mattermost/notices/receive (form data)
    Spring->>Spring: 1. Outgoing Webhook 토큰 검증
    alt 토큰 불일치
        Spring-->>MM: 401 Unauthorized
    end
    Note over Spring: 봇 자기 메시지/비허용 채널 런타임 필터링 없음 — 채널-웹훅 레지스트리가<br/>등록 시점에 in/out 동시 설정을 막아 구조적으로 방지됨 (§3-4 참고)
    Spring->>DB: 2. 공지 레코드 저장 (status=PENDING, 트랜잭션 내)
    Spring->>Spring: 3. ApplicationEventPublisher로 NoticeSavedEvent 발행
    Spring-->>MM: 200 OK (즉시 응답, Mattermost 타임아웃 방지)
    Note over Spring,DB: 2~3는 같은 @Transactional 메서드 내에서 실행되고 커밋됨

    Note over Spring,FastAPI: 아래는 별도 빈의 @TransactionalEventListener(AFTER_COMMIT) + @Async 리스너에서 실행<br/>(PENDING 저장 트랜잭션이 커밋 완료된 이후에만 시작됨)

    Spring->>FastAPI: POST /api/v1/notices/analyze (Header: X-Internal-Api-Key)<br/>body: {noticeId, rawText, channelName}
    alt 호출 자체 실패 (타임아웃/커넥션 실패 등)
        Spring->>DB: Notice 레코드 상태를 DISPATCH_FAILED로 표시
        Note over Spring,DB: 확정: GMS 분석 실패(FAILED)와 별도 enum으로 구분
    else 호출 성공
        FastAPI-->>Spring: 200 OK (BackgroundTasks 등록 완료 응답)
    end

    Note over FastAPI,GMS: FastAPI BackgroundTasks 내 비동기 처리

    FastAPI->>GMS: POST /v1/chat/completions (공지 요약/분석 요청)
    GMS-->>FastAPI: 분석 결과 JSON 반환
    alt 분석 성공
        FastAPI->>Spring: PATCH /api/ai/notices/{id} (Header: X-Internal-Api-Key: INTERNAL_AI_API_KEY)<br/>(status=SUCCESS, summary, keywords, actionRequired, deadline)
        Spring->>DB: Notice 레코드 업데이트 (SUCCESS)
    else GMS/파싱 실패
        FastAPI->>Spring: PATCH /api/ai/notices/{id} (status=FAILED, 나머지 필드 null)
        Spring->>DB: Notice 레코드 업데이트 (FAILED)
    end
```

## 5. 참고 문서 경로

- 미정 사항: `mattermost-webhook-pending-decisions.md`
- 구현 기록: `notice-analysis-implementation-log.md`
- backend 컨벤션: `backend/docs/conventions/{api,code,documentation,environment,git}.md`
- backend 아키텍처: `backend/docs/architecture/overview.md` (외부 도구 연동 구조, AI 어시스턴스 도메인)
- backend 기존 Mattermost 코드: `backend/src/main/java/com/sixmen/backend/integration/mattermost/**`
- ai 쪽 관련 문서: `ai/docs/adr/0001-standalone-python-service.md`(신설 ADR로 supersede 예정),
  `ai/docs/flows/notice-analysis.md`(신설), `backend/docs/flows/notice-analysis.md`(신설),
  `ai/docs/architecture/overview.md`
