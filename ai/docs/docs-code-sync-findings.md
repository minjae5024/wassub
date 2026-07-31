# 문서-코드 정합성 점검 결과 (2026-07-30)

> **후속 갱신 (2026-07-30)**: 이 점검 이후 `mattermost-webhook-confirmed-decisions.md`의
> 결정사항이 전부 구현됐다. 아래 **B절(ai/docs)은 모두 해결됨** — ai 서버는 이제
> `POST /api/v1/notices/analyze` 하나만 노출하고 Mattermost를 직접 수신하지 않는다
> ([ADR-0002](adr/0002-backend-receives-mattermost-webhook.md)). **A-2도 해결됨**
> (`backend/docs/decisions-later.md`에 `ai` 모듈 반영). A-1·A-3·A-4·A-5는 이번 리팩토링과
> 무관한 기존 문서 부채라 **미해결로 남아 있다** — 별도로 처리 필요.

`backend/docs`, `ai/docs`를 각각 실제 코드와 대조한 결과입니다. AI/Mattermost 설계를
구체화하기 전에, 아래 내용을 먼저 문서에 반영(또는 코드/문서 중 무엇이 맞는지 결정)하고
넘어가는 걸 권장합니다. 검토 후 반영 지시해주시면 문서 작성 진행하겠습니다.

---

## 요약 (가장 중요한 것부터)

1. **backend에 Mattermost 관련 엔드포인트 3종이 이미 존재하는데, 문서에는 전혀 없음.**
   지금 설계를 구체화하려는 대상이 바로 이 영역이라 가장 먼저 정리가 필요합니다.
2. **backend의 outgoing 웹훅 핸들러가 스텁(로그만 찍음)** — 그런데 `SecurityConfig`에는
   공개 엔드포인트로 이미 등록되어 있음. 지금 설계 단계에서 "이걸 실제로 채울지,
   ai 서버가 계속 직접 받을지"를 결정해야 함.
3. **ai/docs의 "확정" 문서(`mattermost-webhook-confirmed-decisions.md`)가 그리는 아키텍처
   (backend가 Mattermost 웹훅을 단일 접점으로 받고, ai는 REST로만 통신)는 설계로만
   확정됐고 코드에는 반영되지 않음.** 지금 ai 서버는 여전히 Mattermost 웹훅을 직접
   받고 있음 (`ai/main.py`의 `POST /mattermost/notice`). 즉 backend/ai 두 코드베이스가
   "누가 웹훅을 받는가"에 대해 서로 다른 상태(backend: 아직 옛 구조도 없음 / ai: 아직 옛
   구조 그대로) — 설계 확정 → 구현이 필요한 시점.
4. 존재하지 않는 파일 참조(`notice-ai-implementation_v1.md`,
   `merge-file-authors.md`)가 ai/docs 안에 남아있음.

---

## A. backend/docs

### A-1. Mattermost 관련 코드 3종이 문서에 전혀 없음 (최우선)

`backend/docs` 전체에서 "mattermost"를 검색해도 아래 코드는 어디에도 설명되어 있지 않음
(`architecture/overview.md`에 패키지명 한 줄만 있음, flow 문서 없음, ADR 없음,
CONTEXT.md 없음):

- `POST /api/mattermost/webhook/outgoing`
  (`MattermostOutgoingWebhookController.java:21`) — 토큰 검증(`MessageDigest.isEqual`)만
  하고 `MattermostOutgoingWebhookService.handleTrigger()`는 `log.info(...)`만 하는 스텁
  (`MattermostOutgoingWebhookService.java:26-29`).
- `POST /api/mattermost/webhook/incoming/messages`
  (`MattermostIncomingWebhookController.java:22`) — `MattermostIncomingWebhookClient`가
  `RestClient`로 `hooks/{incomingWebhookId}`에 POST해서 Mattermost로 메시지 전송.
- `POST /api/mattermost/slash-command`
  (`MattermostSlashCommandController.java:22`) — `{response_type: "ephemeral", text}` 응답.
- 관련 env 3종(`MATTERMOST_INCOMING_WEBHOOK_ID`, `MATTERMOST_OUTGOING_WEBHOOK_TOKEN`,
  `MATTERMOST_SLASH_COMMAND_TOKEN`)은 `.example.env`엔 있지만, `docs/flows/`에는
  대응하는 흐름 문서가 없음 (AGENTS.md의 "새 기능 플로우 → docs/flows/" 규칙 미준수).
- `SecurityConfig.PUBLIC_PATHS`(73-75줄)에 이 3개 경로가 공개로 등록되어 있는데, Jira
  웹훅 경로와 달리 왜 공개인지 설명 주석이 코드에도 문서에도 없음.

**→ 지금 설계 단계에서 정리할 내용**: `docs/architecture/overview.md`의 Mattermost 패키지
설명을 GitLab/Notion 수준으로 세분화하고, `docs/flows/`에 slash-command / incoming /
outgoing 3개 흐름 문서를 신설해야 함. outgoing이 스텁이라는 사실 자체도 명시 필요.

### A-2. `docs/decisions-later.md` — 이미 구현된 걸 "미래 작업"으로 서술

- 20번째 줄, 백로그 표에 "현재 모듈은 `global`, `auth`, `user`, `integration`, `notion`,
  `workspace`" 라고 되어 있어 `ai` 모듈이 아직 없는 것처럼 서술하지만, 실제로는
  `backend/src/main/java/com/sixmen/backend/ai/notice/**`가 엔티티/레포/서비스/컨트롤러/
  `InternalApiKeyFilter`까지 전부 구현되어 있음. 바로 아래 섹션인
  `docs/architecture/overview.md`의 "AI 어시스턴스 도메인"과 서로 모순.
- outgoing 웹훅이 스텁이라는 사실(A-1)도 이 파일이 추적해야 할 "미완성 상태"인데 빠져있음.

### A-3. `docs/README.md` 문서 인덱스 누락

flow 문서 인덱스 표에 `service-authentication.md`, `gitlab-integration.md`,
`notion-integration.md` 3개만 있고, 실제 존재하는 `gitlab-dashboard.md`,
`gitlab-access-token.md`, `jira-integration.md`, `workspace-setup.md`는 빠져있음.
(Mattermost 관련 문서도 A-1 해결 후 여기 추가 필요.)

### A-4. `docs/CONTEXT.md` 용어 누락

`ERD.md`가 `notice_analyses`를 1급 테이블로 다루고 `architecture/overview.md`가
`ai/notice/`를 첫 AI 기능으로 다루는데도, "공지"(이 프로젝트에서 특정 Mattermost 채널의
메시지를 의미)의 도메인 정의, `PENDING/SUCCESS/FAILED` 상태, "GMS"(SSAFY 게이트웨이) 용어
정의가 CONTEXT.md에 없음. AGENTS.md 자체 규칙("도메인 용어 등장 시 CONTEXT.md에 추가")에
해당하는 항목들.

### A-5. 사소함 — 경로 대소문자

실제 파일은 `backend/docs/ERD.md`(대문자)인데, AGENTS.md/README.md/CONTEXT.md/여러
flow·ADR 문서가 전부 `erd.md`(소문자)로 링크. Windows/NTFS에선 문제없지만 대소문자
구분하는 환경(Linux CI, GitLab Pages 등)에서는 깨짐. AI/Mattermost와 무관하지만 발견된
김에 기록.

### 확인 결과 문제 없음

- `NoticeAnalysis` 엔티티 필드(channel_id, raw_text, status, summary, keywords[],
  action_required, deadline, created_at, analyzed_at) ↔ `ERD.md` 완전 일치.
- `POST/GET/PATCH /api/ai/notices` 엔드포인트 시그니처, `X-Internal-Api-Key` vs JWT
  분리(`InternalApiKeyFilter` + `SecurityConfig` 92-96줄) ↔ `architecture/overview.md`의
  AI 섹션 설명과 일치.
- 최근 커밋(`860fe24`, `2d18df4` — GMS 응답 JSON화, 웹훅 포맷 변경, PATCH 직렬화 수정)은
  전부 `ai/` 쪽 파일만 건드렸고 `backend/src`는 무변경. 따라서 이 커밋들로 인해
  backend/docs가 stale해진 부분은 없음. 다만 이 사실 자체가 "Mattermost 웹훅을 여전히
  ai 서버가 직접 받고 있다"(backend의 outgoing 스텁은 안 쓰인다)는 현재 아키텍처를
  재확인해줌 — 그런데 이 상태가 `backend/docs` 어디에도 쓰여있지 않음.

---

## B. ai/docs

전체적으로 **현재 구현 아키텍처**(Mattermost → `ai/main.py` 직접 수신, form/JSON 겸용
파싱, GMS 호출 시 `response_format: json_object`)를 설명하는 문서들
(`usage.md`, `docs/architecture/overview.md`, `docs/flows/notice-analysis.md`,
`docs/conventions/code.md`, `docs/adr/0001-standalone-python-service.md`,
`docs/decisions-later.md`, `.env.example`)은 코드와 한 줄씩 대조해도 불일치 없음.
불일치는 **새로 작성된 "목표 아키텍처" 기획 문서 2개**에 집중되어 있음 — 이건 "설계는
확정했지만 아직 구현 전"이라 당연한 간극이지만, 지금 설계를 구체화하는 시점이므로
정확히 어디가 아직 구현 안 됐는지 목록화해둠.

### B-1. `docs/mattermost-webhook-confirmed-decisions.md` — "확정"인데 코드엔 없음 — **해결됨 (2026-07-30)**

- §3-1 "확정: `POST /api/v1/notices/analyze`"(ai 쪽 신규 엔드포인트) — 존재하지 않음.
  `ai/main.py:24`는 여전히 `POST /mattermost/notice`만 노출.
- §3-1 "웹훅 수신 주체를 backend 단일 접점으로 통합" / "ai 서버는 이후 Mattermost로부터
  직접 webhook을 받지 않는다" — `ai/main.py:24-56`이 여전히 HMAC 토큰 검증(43줄),
  bot/channel 필터링(47, 59-65줄)을 직접 수행 중. 문서가 "backend로 이관"이라 서술한
  로직이 그대로 ai 쪽에 남아있음.
- §3-2 "AI Server: `INTERNAL_API_KEY`" / "ai→backend 방향은 `INTERNAL_AI_API_KEY`로
  통일 — 확정" — 코드는 여전히 `AI_INTERNAL_API_KEY` 사용
  (`core/config.py:20`, `.env.example:10`, `clients/backend_client.py:19`).
  `INTERNAL_API_KEY`라는 이름은 코드 어디에도 없음.
- §3-2 "`POST /api/v1/notices/analyze` 요청 페이로드 — 확정: noticeId/rawText/channelName"
  — 실제로는 방향/형태가 다름: `clients/backend_client.py:26`이
  `NoticeAnalysisCreateRequest(channel_id, raw_text)`를 만들어 `POST /api/ai/notices`로
  ai→backend 방향 전송 (문서가 서술한 backend→ai 방향이 아님).
- §3-2 "ai 서버 `.env`에서 제거 대상: `MATTERMOST_OUTGOING_WEBHOOK_TOKEN`,
  `MATTERMOST_BOT_USERNAME`, `MATTERMOST_ALLOWED_CHANNEL_NAMES`" — 셋 다 여전히 존재하고
  사용 중 (`.env.example:13-17`, `core/config.py:22-26`, `main.py:43,60,65`).
- §3-6 "확정: 0001의 결정 3을 뒤집는 새 ADR 작성" — `docs/adr/`엔 여전히
  `0001-standalone-python-service.md`(status: 제안) 하나뿐, 이를 뒤집는 ADR 없음.
- §5 "참고 문서 경로"가 인용하는 `ai/docs/flows/notice-analysis.md`(신설 예정)는, 실제
  `flows/notice-analysis.md`가 구(舊) 직접수신 흐름을 설명 중이라 문서가 말하는 "신설" 버전이
  아직 아님.

> 이 문서 자체가 "확정 결정 사항" 헤더를 달고 있고, `notice-analysis-implementation-log.md`
> 에도 이 간극을 인지하는 배너가 있어 "몰랐던 모순"은 아님. 다만 지금 설계를 구체화하는
> 시점이라 "확정했지만 코드에 반영 안 된 항목" 목록으로 정리해둘 가치가 있음.

### B-2. `docs/mattermost-webhook-pending-decisions.md` — **해결됨 (2026-07-30)**

- 6~11번 항목(BackgroundTasks 이중 비동기, Mattermost 코드 제거 범위,
  `python-multipart` 제거, `X-Internal-Api-Key` 검증 위치, 테스트 재작성, env 변수
  리네이밍)은 점검 시점엔 전부 미해결이었으나, 이후 §3-6의 인증 흐름(§3-6은 원문서 기준)까지
  포함해 전부 구현됐다. `main.py`는 더 이상 `background_tasks.add_task`로 form을 받지 않고
  JSON(`NoticeAnalysisRequest`)만 받으며, `schemas/mattermost.py`·`hmac.compare_digest`는
  삭제됐고, `python-multipart` 의존성도 제거됐다.

### B-3. `docs/notice-analysis-implementation-log.md` — 부분 해결

- `notice-ai-implementation_v1.md`, `merge-file-authors.md` dangling 참조(로컬/미커밋 작업
  파일로 추정) — 해당 문서에 "저장소에는 커밋되지 않아 현재 찾을 수 없다"는 설명을 덧붙여
  **해결**.
- "15개 pytest, 웹훅 필터링 4가지 시나리오" 서술은 실제 테스트와 일치 확인됨
  (`test_main.py` 5 + `test_notice_analysis.py` 3 + `test_gms_client.py` 4 +
  `test_schemas.py` 3 = 15). 이 부분은 문제 없음. 단, 이 서술 자체는 이제 폐기된 옛
  구조(Mattermost 직접 수신) 기준이라 문서 상단 배너가 "과거 기록"임을 명시하도록 갱신했다.

### B-4. `docs/README.md`, `AGENTS.md` — 문서 인덱스 누락 — **README.md는 이미 해결, AGENTS.md는 미해결**

- `docs/README.md`의 인덱스 표는 이미 `mattermost-webhook-confirmed-decisions.md`,
  `mattermost-webhook-pending-decisions.md`, `notice-analysis-implementation-log.md` 세 파일을
  전부 열거하고 있다 (점검 시점 이후 갱신된 것으로 보임).
- `AGENTS.md`의 "문서 맵" 표는 여전히 이 세 파일을 언급하지 않는다. 다만 이 표는 카테고리
  단위 지도이고 실제 열거형 인덱스는 `docs/README.md`가 담당하므로, 우선순위는 낮다고 판단해
  이번 정리에서는 손대지 않았다.

### 확인 결과 문제 없음

- 삭제된 `ai/docs/mattermost-refactoring-plan.md`, 루트의
  `mattermost-webhook-consolidation-decisions.md`에 대한 잔여 참조 없음 (grep 전체 확인,
  정리 잘 됨).
- `features/` 폴더(현재 `notice_analysis.py` 하나)는 `flows/notice-analysis.md`,
  `architecture/overview.md`가 완전히 커버 — 미문서화 기능 없음.
- `core/config.py`의 모든 `Settings` 필드가 `.env.example`과 이름까지 정확히 대응 —
  누락/과잉 env 변수 없음 (단, B-1에서 지적한 "제거 예정" 3개는 아직 안 지워졌을 뿐).

---

## 다음 단계 제안

> 아래 1·3·4는 2026-07-30 구현 완료로 해결됐다. 2는 이번 리팩토링과 무관해 미해결로 남는다.

1. ~~**"누가 Mattermost 웹훅을 받을 것인가"를 최종 확정**~~ — **해결**: backend 단일 접점
   (`POST /api/mattermost/notices/receive`)으로 이관 완료. outgoing 스텁도 실제 구현으로
   교체됐고, 흐름은 `backend/docs/flows/notice-analysis.md`에 반영됨.
2. backend의 slash-command/incoming 웹훅을 설계 범위에 포함할지 여부 — **미해결**. 이번
   notice-analysis 리팩토링과는 별개 사안이라 그대로 남겨둔다.
3. ~~`INTERNAL_API_KEY` vs `AI_INTERNAL_API_KEY` 네이밍 확정~~ — **해결**: backend→ai는
   `INTERNAL_API_KEY`(backend 쪽 설정명은 `INTEGRATION_AI_API_KEY`), ai→backend PATCH
   콜백은 `INTERNAL_AI_API_KEY`로 코드 전체가 통일됐다.
4. ~~`notice-ai-implementation_v1.md`, `merge-file-authors.md` 참조 정리~~ — **해결**:
   `notice-analysis-implementation-log.md`에 로컬 미커밋 파일이라는 설명을 덧붙였다.
