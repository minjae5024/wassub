# MR 리뷰 AI — 런북

이 문서만 보고 처음부터 끝까지 돌릴 수 있어야 한다. 모든 명령은 `ai/` 디렉토리 기준이다.

## 1. 사전 준비

### 1.1 `.env` 키 목록 (값은 팀 공유 저장소에서)

| 키 | 용도 |
|---|---|
| `GMS_API_KEY` | 공지 분석(`core/gms_client.py`) LLM 호출 |
| `OPENROUTER_API_KEY` | MR 리뷰 / Jenkins 분석 LLM 호출 (`pr_agent` `OpenAIHandler`). GMS와 **별개 키** |
| `OPENROUTER_BASE_URL` | 생략 가능. 없으면 `ssafy_settings.toml`의 `[openai] api_base` |
| `INTERNAL_API_KEY` | Spring → FastAPI 수신 인증 (`X-Internal-Api-Key`) |
| `INTERNAL_AI_API_KEY` | FastAPI → Spring 송신 인증 |
| `BACKEND_BASE_URL` | worker의 credential·callback 대상 (기본 `http://localhost:8080`) |
| `POSTGRES_HOST` / `POSTGRES_PORT` / `POSTGRES_DB` / `POSTGRES_USER` / `POSTGRES_PASSWORD` | job 상태 DB |
| `AI_DB_SCHEMA` | job 테이블 스키마. **로컬 전용 키다** — dev/prod 배포에서는 compose가 `ssagy_ai_dev` / `ssagy_ai_prod`로 고정하므로 `.env`에 넣어도 무시된다 |
| `DEV_GITLAB_PAT` | **개발 전용.** fake_spring이 credential 응답으로 돌려주는 PAT. FastAPI 본체는 읽지 않는다 |
| `DEV_PROJECT_ID` / `DEV_MR_IID` | 수동 테스트용 MR 식별자 |

### 1.2 DB 컨테이너 기동 (backend/compose.yml의 sixmen-postgres)

```bash
docker compose -f ../backend/compose.yml up -d sixmen-postgres
```

확인:

```bash
docker exec sixmen-postgres pg_isready -U ssafy -d ssafydb
```

스키마(`ssagy_ai_dev`)와 테이블은 서버가 기동할 때 스스로 만든다 (`jobs/db.py`가
`jobs/schema.sql`을 `CREATE ... IF NOT EXISTS`로 실행). 별도 마이그레이션 없음.

### 1.3 의존성 설치

```bash
uv sync
```

## 2. 기동

터미널 2개가 필요하다.

### 2.1 가짜 Spring (credential 발급 + callback 수신)

```bash
uv run uvicorn tests.fake_spring:app --port 9000
```

### 2.2 FastAPI 본체 — worker 2개가 lifespan에서 함께 뜬다

```bash
BACKEND_BASE_URL=http://localhost:9000 uv run uvicorn main:app --port 8000
```


> `BACKEND_BASE_URL` 오버라이드가 핵심이다 — worker가 credential/callback을
> fake_spring(:9000)으로 보내게 한다. 실제 Spring 연동 시에는 `.env` 값(:8080)을 그대로 쓴다.


기동 확인:

```bash
curl -s localhost:8000/health && curl -s localhost:9000/received
```

기대 출력: `{"status":"ok"}[]`

## 3. job 투입과 상태 확인

### 3.1 job 투입 (PAT를 싣지 않는다 — 메타데이터만)

```bash
source .env && curl -s -X POST localhost:8000/internal/ai/jobs \
  -H "X-Internal-Api-Key: $INTERNAL_API_KEY" \
  -H "Content-Type: application/json" \
  -d "{\"jobId\":\"manual-1\",\"jobType\":\"MR_REVIEW\",\"workspaceId\":5,\"target\":{\"projectId\":$DEV_PROJECT_ID,\"mrIid\":$DEV_MR_IID,\"headSha\":\"dev\"}}" \
  -w " HTTP %{http_code}\n"
```

기대 출력: `{"jobId":"manual-1"} HTTP 202` — **202는 "접수했다"이지 결과가 아니다.**
같은 `jobId`를 다시 보내도 202 (멱등, 행은 1개).

### 3.2 상태 조회 (디버깅 전용 — Spring이 폴링하는 용도가 아님)

```bash
source .env && curl -s localhost:8000/internal/ai/jobs/manual-1 \
  -H "X-Internal-Api-Key: $INTERNAL_API_KEY"
```

상태 전이: `PENDING` → (1초 내) `PROCESSING` → (26개 파일 MR 기준 60~90초) → `DONE`

```json
{"jobId":"manual-1","status":"DONE","attempt":1,"skipReason":null,"errorCode":null,...}
```

### 3.3 결과 확인 — fake_spring이 받은 callback

fake_spring 터미널에 수신 로그가 찍히고, 다음으로도 볼 수 있다:

```bash
curl -s localhost:9000/received | python3 -m json.tool | head -40
```

### 3.4 DB 직접 확인

```bash
docker exec sixmen-postgres psql -U ssafy -d ssafydb \
  -c "SELECT job_id, status, attempt, skip_reason, error_code, lease_until FROM ssagy_ai_dev.ai_job ORDER BY created_at DESC LIMIT 10;"
```

result(마크다운 포함)까지 보려면:

```bash
docker exec sixmen-postgres psql -U ssafy -d ssafydb \
  -c "SELECT job_id, left(result->>'markdown', 200) FROM ssagy_ai_dev.ai_job WHERE job_id='manual-1';"
```

## 3.4 실제 Spring 연동 E2E (fake_spring 없이)

> 위 3.1~3.3은 `fake_spring`으로 도는 경로다. Spring 구현이 끝난 뒤에는 **진짜 Spring**으로
> 전 구간을 돌린다. 이 절차가 마지막 미검증 항목(**GitLab MR에 실제로 note가 써지는가**)을 덮는다.
>
> ⚠️ **이 절만 예외적으로 저장소 루트 기준이다** — `backend/`와 `ai/`를 함께 띄워야 하기 때문이다.
> 나머지 절은 문서 상단대로 `ai/` 기준이다.

### 준비

`backend/.env`에 **두 키가 모두 채워져 있어야 한다.** 비어 있으면 안 된다:

| 키 | 방향 | 비고 |
|---|---|---|
| `INTERNAL_AI_API_KEY` | FastAPI → Spring | `ai/.env`의 같은 이름과 **값이 일치**해야 한다 |
| `INTERNAL_API_KEY` | Spring → FastAPI | `ai/.env`의 `INTERNAL_API_KEY`와 일치 |

> ⚠️ **키를 비워두면 안 된다.** 예전에는 빈 값일 때 `""=="" `가 되어 헤더 없는 요청이 인증을
> 통과했다. 지금은 "미설정 = 전부 거부"로 고쳐져 있어, 비워두면 FastAPI worker가 credential을
> 못 받아 job이 `FAILED`(`CREDENTIAL_DENIED`)로 떨어진다.

GitLab이 로컬에 도달할 수 있어야 한다(localtunnel 등). `backend/.env`의
`GITLAB_WEBHOOK_PUBLIC_BASE_URL`이 그 주소여야 한다.

### 기동

```bash
cd backend && ./gradlew bootRun
```

```bash
cd ai && BACKEND_BASE_URL=http://localhost:8080 uv run uvicorn main:app --port 8000
```

> `BACKEND_BASE_URL`을 **8080(진짜 Spring)** 으로 준다. 3.2의 9000(fake_spring)과 다른 점이 이것뿐이다.

### 트리거 — curl이 아니라 push다

```bash
git commit --allow-empty -m "test: trigger AI review" && git push
```

Spring이 MR webhook을 받아 분기하므로 **job 투입 curl이 필요 없다.** MR이 열려 있고 Draft가
아니어야 하며, `action=update`에는 `oldrev`가 실려야 코드 변경으로 인식된다.

### 확인 (순서대로)

```bash
# 1. Spring이 job을 만들고 FastAPI에 넘겼는가
docker exec sixmen-postgres psql -U ssafy -d ssafydb \
  -c "SELECT job_id, status, target->>'mrIid' AS mr, gitlab_note_id FROM ai_review_jobs ORDER BY created_at DESC LIMIT 3;"
```

기대 전이: `PENDING_DELIVERY` → `SUBMITTED` → (리뷰 60~90초) → `COMPLETED` + `gitlab_note_id`

```bash
# 2. FastAPI 쪽 job도 함께 본다
docker exec sixmen-postgres psql -U ssafy -d ssafydb \
  -c "SELECT job_id, status, attempt, error_code FROM ssagy_ai_dev.ai_job ORDER BY created_at DESC LIMIT 3;"
```

```bash
# 3. GitLab MR 화면에 AI 리뷰 댓글이 달렸는지 눈으로 확인
#    본문 끝에 <!-- ssagy-ai-review:{jobId} --> marker가 있어야 한다
```

**성공 조건**: `ai_review_jobs`가 `COMPLETED` + `gitlab_note_id`가 채워지고, MR에 댓글이 보이면 끝.

### 자주 막히는 곳

| 증상 | 원인 |
|---|---|
| job이 안 생김 | webhook 미도달(터널 주소), Draft MR, `oldrev` 없는 update(제목만 변경) |
| `FAILED` + `CREDENTIAL_DENIED` | 내부 키 불일치 또는 미설정. 양쪽 `.env` 대조 |
| `SUBMITTED`에서 멈춤 | FastAPI worker가 안 돌거나 `BACKEND_BASE_URL`이 9000을 가리킴 |
| `RESULT_RECEIVED`에서 멈춤 | GitLab note 작성 실패. PAT 권한(Reporter 이상) 확인 |
| note가 두 번 달림 | marker 중복 검사 실패 — 버그다. `gitlab_note_id`와 MR note 목록을 함께 볼 것 |

## 4. 테스트 실행

```bash
uv run pytest -q                      # 전체 (DB 필요 — ssagy_ai_test 스키마를 스스로 만든다)
uv run pytest tests/test_store.py -q  # 점유 경합만
```

상세는 [testing.md](testing.md).

## 5. 종료와 정리

두 uvicorn을 Ctrl-C로 끄면 된다. graceful shutdown이 진행 중 job을 `PENDING`으로
되돌리므로 재기동 시 이어서 처리된다.

테스트 데이터 정리:

```bash
docker exec sixmen-postgres psql -U ssafy -d ssafydb -c "TRUNCATE ssagy_ai_dev.ai_job;"
```

스키마까지 지우려면 (다음 기동 때 다시 만들어진다):

```bash
docker exec sixmen-postgres psql -U ssafy -d ssafydb -c "DROP SCHEMA ssagy_ai_dev CASCADE; DROP SCHEMA IF EXISTS ssagy_ai_test CASCADE;"
```

## 6. 트러블슈팅 (전부 실제로 겪은 것)

### `AccessError: 'enable_custom_labels'` 등 — 설정 키 유실

**증상**: 리뷰 시작 직후 `dynaconf.nodes.AccessError: 'enable_custom_labels'`
(또는 `use_extra_bad_extensions`, `verbosity_level`).

**원인**: 업스트림 pr-agent의 `configuration.toml`을 발췌하면서 `[config]` 키 일부가
유실됐는데, 코드가 `.get()`이 아닌 속성 접근으로 읽어서 즉사한다.

**해결**: `pr_agent/settings/configuration.toml`에 복원했다 (`enable_custom_labels`,
`use_extra_bad_extensions`, `verbosity_level`, `enable_auto_approval`). 유사 증상이 나면
같은 방식으로 키를 복원하면 된다. 속성 접근 키 전수 스캔으로 잔여 유실이 없음은 확인했다.

### 모든 모델이 400으로 실패 — temperature

**증상**: `Unsupported value: 'temperature' does not support 0.2 with this model.` 이
gpt-5-nano, gpt-5-mini 양쪽에서 나며 리뷰가 `Failed to generate prediction with any model`로 끝남.

**원인**: gpt-5 계열은 temperature **기본값(1)만** 지원한다. 업스트림 기본값이 0.2였다.

**해결**: `pr_agent/settings/ssafy_settings.toml`에 `temperature = 1` (이미 반영됨).

### job이 PROCESSING에서 멈춰 보인다

- 리뷰는 26개 파일 MR 기준 60~90초 걸린다. 90초 안에는 정상.
- 프로세스가 죽었다면 lease(10분) 만료 후 재기동한 worker가 자동 회수한다.
  즉시 회수하려면: `UPDATE ssagy_ai_dev.ai_job SET lease_until = now() WHERE job_id='...';`
- callback 전달이 계속 실패해도 PROCESSING으로 남는다 (fake_spring/Spring이 떠 있는지 확인).

### `during-review` 중에도 서버가 응답하는지 궁금할 때

리뷰가 도는 동안 `/health`는 2ms 내로 응답해야 정상이다. 느리다면 to_thread 경로가
망가진 것이니 `jobs/runner.py`의 `asyncio.to_thread` 호출을 확인하라.

### Windows 기동 시 `Psycopg cannot use the 'ProactorEventLoop'` 경고

**증상**: Windows 환경에서 `uv run uvicorn main:app` 실행 시 `WARNING:psycopg.pool:error connecting in 'pool-1': Psycopg cannot use the 'ProactorEventLoop' to run in async mode.` 경고 발생.

**원인**: uvicorn의 기본 이벤트 루프 생성기(`uvicorn.loops.asyncio`)가 Windows 환경일 경우 `ProactorEventLoop`를 하드코딩하여 생성하므로, `main.py` 로드 이전에 이벤트 루프가 결정됨.

**해결**: `core/loop.py`에 `SelectorEventLoop` 생성 함수(`selector_loop_factory`)를 정의하고, uvicorn 실행 시 `--loop core.loop:selector_loop_factory` 옵션을 부여한다.

```bash
uv run uvicorn main:app --port 8000 --loop core.loop:selector_loop_factory
```


