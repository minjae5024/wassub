# 공지 AI 분석 기능 — 구현 세션 기록 (2026-07-29)

> ⚠️ **이 로그의 Phase 2는 이후 세션에서 재작업되어 현재 코드와 다르다** — 아래 Phase 2에
> 기록된 `ai/main.py`의 `POST /mattermost/notice` 직접 수신, webhook token 검증, 봇/채널
> 필터링은 `mattermost-webhook-confirmed-decisions.md` §3-4 확정에 따라 **2026-07-30 구현
> 완료**되어 전부 제거됐다 — ai 서버는 이제 backend가 `POST /api/v1/notices/analyze`로
> 넘겨주는 순수 JSON만 받는다([ADR-0002](adr/0002-backend-receives-mattermost-webhook.md),
> [`flows/notice-analysis.md`](flows/notice-analysis.md)). 아래 Phase 2 서술은 **폐기된
> 옛 구조를 설명하는 과거 기록**으로만 남긴다 — 현재 구현을 알고 싶으면 위 flow/ADR을 본다.

> 이 문서는 `notice-ai-implementation_v1.md`(로컬 작업 파일 — 저장소에는 커밋되지 않아 현재
> 찾을 수 없다)를 기준으로 Phase 1(backend)과 Phase 2(`ai/` 서버)를 실제로 구현한 세션의 경과와
> 결정사항을 정리한다. 이 문서는 "무엇을 왜 그렇게 했는지"에 대한 기록이며, 스펙 자체의 최신
> 진실은 위 배너의 flow/ADR 문서다.

## 진행 순서

1. `backend/CLAUDE.md`(→`AGENTS.md`) 필독 순서 및 `notice-ai-implementation_v1.md` 확인
2. Phase 1: backend에 `NoticeAnalysis` 엔티티/DTO/Controller/SecurityConfig 구현
3. Swagger 확인 시도 중 아키텍처 불일치 발견 → 방향 재확인
4. Phase 2: `ai/` 서버(Python/FastAPI) 구현

## Phase 1 — backend

`com.sixmen.backend.ai` 패키지에 스펙대로 구현했다.

- `ai/domain/NoticeAnalysis`, `NoticeAnalysisStatus` — `keywords`는 `@JdbcTypeCode(SqlTypes.ARRAY)`로 매핑한 Postgres `text[]` 컬럼(Hibernate가 dialect별로 DDL을 알아서 생성하도록 `columnDefinition`은 명시하지 않음 — H2 테스트 DB가 `text[]` 리터럴 DDL을 거부해서 제거함)
- `ai/dto/` — `NoticeAnalysisCreateRequest`, `NoticeAnalysisResultRequest`, `NoticeAnalysisCreateResponse`, `NoticeAnalysisResponse`
- `ai/repository/NoticeAnalysisRepository`
- `ai/service/NoticeAnalysisService` — 상태 전이(PENDING→SUCCESS/FAILED), 404 처리
- `ai/controller/NoticeController` + `NoticeApi`(Swagger 분리) — `/api/ai/notices`
- `global/security/InternalApiKeyFilter` — `POST /api/ai/notices`, `PATCH /api/ai/notices/{id}`만 `X-Internal-Api-Key` 헤더로 검증. `SecurityConfig`에 메서드 단위 `permitAll` + 필터 등록(`JwtAuthenticationFilter`보다 앞)
- 테스트: `NoticeAnalysisServiceTest`(상태 전이 3종), `InternalApiKeyFilterTest`(401 2종) — 전부 통과
- `docs/erd.md`에 `notice_analyses` 테이블 반영

### 트러블슈팅

- **SecurityConfig 필터 등록 순서**: `addFilterBefore(internalApiKeyFilter, JwtAuthenticationFilter.class)`를 `addFilterBefore(jwtAuthenticationFilter, ...)`보다 먼저 호출하면 "JwtAuthenticationFilter가 등록된 순서가 없다"는 예외가 난다. 참조 대상 필터를 먼저 체인에 등록해야 한다 — 순서를 뒤집어 해결.
- **`@WebMvcTest` 슬라이스와 커스텀 Filter 빈**: `InternalApiKeyFilter`가 `SecurityErrorResponseSender`(일반 `@Component`)를 생성자로 주입받자, `MattermostIncomingWebhookControllerTest` 등 무관한 컨트롤러 슬라이스 테스트가 깨졌다. `@WebMvcTest`는 `Filter` 타입 빈은 슬라이스에 독립적으로 포함시키지만 일반 `@Component`는 포함하지 않기 때문. `InternalApiKeyFilter`가 자체 `ObjectMapper`를 들고 자기 완결적으로 동작하도록 바꿔 해결(`JwtAuthenticationFilter`가 `JwtTokenProvider`만 필요로 하는 것과 같은 패턴).
- 이 두 문제를 고치기 전/후로 전체 테스트를 돌려 회귀가 없음을 확인했다(고친 후 남은 실패 4건은 `JiraControllerTest`의 기존 이슈로, 이 작업과 무관함을 클린 baseline과 비교해 확인).

## Swagger 확인 중 발견한 것 — 아키텍처 재검토

로컬에서 Swagger를 띄우려던 중 루트의 `merge-file-authors.md`(로컬 작업 파일 — 저장소에는
커밋되지 않아 현재 찾을 수 없다)를 통해 **이미 완성된 구현**이
`feature/S15P11A502-95-ai-assistant-integration` 원격 브랜치에 있다는 걸 발견했다. 그 브랜치는:

- 별도 Python 서버가 아니라 **backend(Java) 안에 전부 내장**된 구조
- `integration/gms/`에 GMS 게이트웨이(OpenAI 호환, `gpt-4.1-nano`) 클라이언트 구현
- `integration/mattermost/notice/`에 엔티티·리포지토리·서비스·컨트롤러 구현
- Mattermost outgoing webhook이 분석 후 채널에 결과를 바로 게시(동기 응답)

사용자에게 확인한 결과:

1. **LLM**: `.env`의 실제 키가 Gemini가 아니라 `GMS_API_KEY`(gpt-4.1-nano, SSAFY GMS 게이트웨이)였다 → GMS로 확정, 문서 갱신.
2. **필터링**: `.env`에 이미 준비된 `MATTERMOST_ALLOWED_CHANNEL_NAMES`/`MATTERMOST_BOT_USERNAME`대로, 채널 allowlist + 봇 자기 메시지 필터링을 **AI 서버가** 담당하도록 확정(문서 초안은 "필터링 없음"이었으나 변경).
3. **결과 게시**: 옛 구현처럼 Mattermost 채널에 재게시하지 않고, backend 저장 + 프론트 폴링만 하는 것으로 확정.
4. **기존 Java 내장 구현은 폐기**: "backend/frontend/infra와 별개로 독립 실행 가능한 `ai/` 폴더" 요구사항에 맞지 않는다는 이유로 전량 폐기. 다만 그 구현에서 실제로 검증된 GMS 게이트웨이 호출 방식(엔드포인트, 인증, 응답 포맷)과 한국어 분석 프롬프트는 내용 자체는 유효하므로 참고해 재사용했다.

이 내용은 `notice-ai-implementation_v1.md`의 "Phase 2 — AI 서버" 섹션에 v2 개정으로 반영했다.

## Phase 2 — `ai/` 서버

저장소 루트에 `backend`/`frontend`/`infra`와 별도로 `ai/` 폴더를 `uv`로 스캐폴딩했다(`uv init --app --no-package`로 `src/` 레이아웃 없는 flat 구조 생성).

```
ai/
├── main.py                    # FastAPI app, POST /mattermost/notice, GET /health
├── pyproject.toml / uv.lock
├── .env / .env.example
├── core/
│   ├── config.py              # .env 기반 설정 (dataclass, python-dotenv)
│   └── gms_client.py          # GMS 게이트웨이 호출 + 마크다운 코드펜스 제거
├── features/
│   └── notice_analysis.py     # 프롬프트 + GMS 응답 파싱
├── schemas/
│   ├── mattermost.py          # Outgoing Webhook 요청 폼
│   └── responses.py           # backend DTO(camelCase alias), GMS 응답 스키마
├── clients/
│   └── backend_client.py      # X-Internal-Api-Key로 backend POST/PATCH 호출
└── tests/                     # pytest 15개
```

### 의존성

`fastapi`, `uvicorn`, `httpx`, `python-dotenv`, `python-multipart`(Form 파싱에 필요) + dev 의존성 `pytest`. `google-generativeai`/`openai` 같은 벤더 SDK는 추가하지 않았다 — GMS가 OpenAI 호환 REST라 `httpx` 직접 호출로 충분.

### GMS 게이트웨이 호출

옛 브랜치의 `GmsChatCompletionClient`에서 실제로 검증된 계약을 그대로 따른다.

- 엔드포인트: `{GMS_BASE_URL}/api.openai.com/v1/chat/completions` (기본값 `https://gms.ssafy.io/gmsapi/`) — GMS는 리버스 프록시라 base-url 뒤에 업스트림 도메인(`api.openai.com`)을 경로 세그먼트로 붙여야 한다. `/v1/chat/completions`만 붙이면 403(`Target domain v1 is not allowed`).
- 인증: `Authorization: Bearer {GMS_API_KEY}`
- 요청/응답은 OpenAI Chat Completions 스키마와 동일
- 응답이 마크다운 코드펜스로 감싸져 오는 경우가 있어 파싱 전 제거(`core/gms_client.sanitize`)

### 처리 흐름

`POST /mattermost/notice` (Mattermost Outgoing Webhook 수신):

1. `hmac.compare_digest`로 webhook token 검증(불일치 시 401)
2. 봇 자기 메시지(`MATTERMOST_BOT_USERNAME`) 또는 비허용 채널(`MATTERMOST_ALLOWED_CHANNEL_NAMES`)이면 분석 없이 빈 200
3. backend에 `POST /api/ai/notices` 동기 호출 → id 발급. 실패하면 로그만 남기고 빈 200(분석 스킵)
4. Mattermost에는 즉시 빈 200 응답(채널에 텍스트 재게시 안 함)
5. `BackgroundTasks`로 GMS 분석 실행
6. 성공/실패에 따라 backend에 `PATCH /api/ai/notices/{id}`로 반영

### 검증

- **단위 테스트(pytest 15개, 전부 통과)**: 코드펜스 제거, GMS 응답 파싱 성공/실패, DTO camelCase 직렬화(`actionRequired`, `channelId`/`rawText` 등 backend 계약과 정확히 일치하는지), 웹훅 필터링 4가지 시나리오(잘못된 토큰/비허용 채널/봇 메시지/정상 흐름에서 backend 호출 및 백그라운드 스케줄링 여부)
- **실제 서버 기동 후 curl로 확인**: `/health`, 잘못된 토큰 → 401, 비허용 채널/봇 메시지 → 필터링되어 backend 호출 없이 200, backend가 죽어있어도 크래시 없이 로그만 남기고 200 응답

### 환경변수

- `INTERNAL_AI_API_KEY`를 `openssl rand -hex 32`로 새로 생성해 `backend/.env`와 `ai/.env`에 **동일한 값**으로 반영(둘이 다르면 `InternalApiKeyFilter`가 항상 401을 낸다).
- `ai/.env`의 `GMS_API_KEY`, `GMS_BASE_URL`, `GMS_MODEL`, `BACKEND_BASE_URL`, `AI_INTERNAL_API_KEY`, `MATTERMOST_OUTGOING_WEBHOOK_TOKEN`, `MATTERMOST_BOT_USERNAME`, `MATTERMOST_ALLOWED_CHANNEL_NAMES`는 `backend/.env`의 기존 값에서 그대로 가져와 채웠다(값은 동일해야 하는 게 맞아서).
- `.env.example`을 `ai/`에 작성했고, 루트 `.gitignore`에 `.venv/`, `__pycache__/`, `*.pyc`, `.pytest_cache/`를 추가했다.

## 남은 작업

- ~~Phase 2 아키텍처 재작업(Mattermost 직접 수신 → backend 위탁 구조로 전환)~~ — **완료**.
  `mattermost-webhook-confirmed-decisions.md` §3-4 확정대로 재구현됐다. 상세는
  [ADR-0002](adr/0002-backend-receives-mattermost-webhook.md),
  [`flows/notice-analysis.md`](flows/notice-analysis.md) 참고.
- GMS 실제 연동 검증(값은 채워졌으나 실호출 자체가 검증됐는지는 미확인) →
  [decisions-later.md](decisions-later.md) P1 항목으로 이관.
- backend Swagger는 로컬 Postgres 자격증명 문제로 아직 UI로 직접 확인하지 못했다(코드/테스트로는 검증됨). 인프라 이슈가 해결되면 한 번 띄워서 최종 확인 권장.
