# MR 리뷰 AI — 구현 지침

> 이 문서는 `ai/` 저장소의 **MR 리뷰 기능**에만 해당한다.
> 공지 분석(`features/notice_analysis.py`)·Mattermost 관련 문서와는 무관하며,
> `ai/docs/` 상위의 기존 문서(`architecture/overview.md`, `adr/`)와 내용이 충돌하면
> **이 문서가 우선**이다. (상위 문서는 다른 기능 담당자가 작성한 것으로, 갱신하지 않는다.)

- 대상 범위: `ai/jobs/`(신규, 기존 `review/`를 개명), `ai/pr_agent/`, `ai/core/lifespan.py`, `ai/core/exceptions.py`
- 무수정 영역: `ai/core/config.py`, `ai/core/gms_client.py`, `ai/features/`, `ai/clients/`

## 문서 구성

| 파일 | 역할 |
|---|---|
| **README.md** (이 문서) | **구현 지침 + 구현 결과.** 무엇을 어떻게 만들었는지. 코드를 보기 전 읽는다 |
| [design.md](design.md) | **통신 설계서.** Spring↔FastAPI 전체 흐름과 계약. 원래 `mr-ai/docs/`에 있던 것을 여기로 옮겼다 |
| [runbook.md](runbook.md) | **운영 절차.** 기동→job 투입→확인→종료를 복사 가능한 명령어로. 트러블슈팅 포함 |
| [testing.md](testing.md) | **검증 기록.** 완료 조건 21개 ↔ 테스트 매핑, 수동 확인 절차, 못 한 것 |

두 문서가 충돌하면 **README.md가 우선**이다. 설계서는 Spring 쪽까지 포함한 전체 그림이고,
README는 그중 이번 FastAPI 범위에 맞게 좁히고 조정한 결과다. 차이는 아래
"[설계서와 달라지는 점](#설계서와-달라지는-점)"에 정리했다.

---

## 1. 목표

GitLab MR webhook을 Spring이 받아 FastAPI에 AI 리뷰 작업을 넘기면, FastAPI가 비동기로
리뷰를 생성해 Spring에 callback으로 돌려준다.

```
GitLab ──webhook──> Spring ──POST /internal/ai/jobs (202)──> FastAPI(ai/)
                       ^                                          │
                       │                                          ├─ ai_job INSERT (PENDING)
                       │                                          ├─ worker가 점유
                       │  <──credential 요청 (PAT)─────────────────┤
                       │  ──PAT──────────────────────────────────> │
                       │                                          ├─ GitLab 조회 + LLM 리뷰
                       └────────callback (결과 전달)───────────────┘
```

Spring이 GitLab MR note 작성과 대시보드 반영을 담당한다. **FastAPI는 GitLab에 쓰지 않는다.**

### 이번 범위에 포함

- FastAPI job 접수 엔드포인트 (`202 Accepted`)
- job 상태를 저장할 PostgreSQL 테이블
- lifespan에서 기동되는 async worker 2개
- worker의 job 점유(`FOR UPDATE SKIP LOCKED`), lease, 회수
- worker가 Spring에서 PAT를 받아오는 credential 클라이언트
- `pr_agent` 파이프라인으로 MR 리뷰 실행
- Spring callback 전송과 재시도
- Spring 없이 전 구간을 돌려볼 수 있는 가짜 Spring + 테스트

### 이번 범위 밖 (건드리지 않는다)

- **Spring 코드 일체** — 계약만 정의하고 구현은 다음 작업
- **SSE / `DashboardEventBus`** — Spring 쪽 미구현 기능이며 별도 이슈
- **Jenkins 로그 분석** — 확장 지점(`command2class`, `job_type`)만 열어두고 구현하지 않음
- GitLab note 작성, AI 리뷰 조회 API (모두 Spring 책임)
- 전처리 결과 gzip 영속화, 단계별 재개, `truncatedFiles` 기록, 관측성 지표

---

## 2. 확정된 결정 사항

| 항목 | 결정 | 근거 |
|---|---|---|
| **PAT 취득** | **worker가 job을 점유한 직후 Spring credential API로 조회** | 아래 2.1 참조 |
| PAT 전달 | **함수 인자로 도구에 직접 전달** (runner→AiAgent→PRReviewer→GitLabProvider) | starlette_context/deepcopy 의존 제거. PAT가 전역 상태에 안 들어가 격리가 구조적 |
| PAT 저장 | **DB·로그·trace에 절대 남기지 않는다.** `with` 블록 안에서만 사용 | |
| 인증 헤더 | `X-Internal-Api-Key` + `hmac.compare_digest` | 기존 `core/security.py`와 통일 |
| LLM 호출 | openai SDK(`AsyncOpenAI`) + GMS base_url | `core/gms_client.py`는 쓰지 않는다 |
| 모델 | `gpt-5-nano`, fallback `gpt-5-mini` | 테스트에 비싼 모델을 쓸 이유가 없다 |
| AI 핸들러 | `BaseAiHandler` ABC 제거, `OpenAIHandler` 단독 | 구현체가 하나뿐이다 |
| DB | PostgreSQL (`infra/` 공용 인스턴스), **별도 스키마**로 분리 | Spring이 `ddl-auto: update`라 같은 스키마에 두면 Hibernate가 간섭할 수 있다 |
| DB 드라이버 | `psycopg` 3 (`psycopg[binary,pool]`) | 쿼리가 10개 미만이고 전부 단일 테이블. ORM 불필요 |
| 마이그레이션 | 없음. `schema.sql`을 기동 시 `CREATE TABLE IF NOT EXISTS`로 실행 | Alembic은 과하다 |
| worker | lifespan에서 async task 2개 | |
| job 라우팅 | `pr_agent/agent`의 `command2class`에서 분기 | 분기 지점을 한 곳으로 모은다 |
| 설정 주입 | **PAT를 함수 인자로 전달** (컨텍스트 미사용) | `pr_agent` 전체가 `get_settings()`에 묶여 있지만, 작업마다 달라지는 값은 PAT뿐이므로 인자로 직접 넘긴다 (§4.3) |
| 디렉토리 | `review/` → **`jobs/`** 로 개명 | worker·db·callback은 리뷰 전용이 아니다. Jenkins가 와도 이름이 유효하다 |
| review 설정 | `jobs/config.py` 신설 | `core/config.py`는 공지 분석 자산이므로 건드리지 않는다 |
| 테스트 mock | `respx` | `responses`는 `requests` 전용이라 httpx를 못 잡는다 |

### 2.1 PAT를 접수 요청에 싣지 않는 이유

접수 시점에 PAT를 받으면 **job이 큐에서 대기하는 내내 PAT를 어딘가 들고 있어야 한다.**
그러면 다음 문제가 생긴다.

- 프로세스 메모리에 사실상 자격증명 저장소가 생긴다. 대기 job이 쌓이면 여러 팀의 PAT가
  동시에 상주한다.
- 프로세스가 죽으면 대기 job의 PAT가 전부 소실된다. Spring의 재전송 로직에 의존하게 된다.
- 힙 덤프·크래시 리포트에 PAT가 남을 수 있다.

worker가 점유 직후에 요청하면 **PAT 수명이 "점유 → GitLab 조회 → 폐기"(수십 초)로 한정**되고,
대기 시간과 무관해진다. 보관할 구간 자체가 없어진다.

PAT는 **함수 인자**로만 흐른다 — 점유 후 Spring에서 받아 runner → AiAgent → PRReviewer →
GitLabProvider 생성자로 전달되고, 리뷰가 끝나면 `del pat`로 메모리 참조가 제거된다.
전역 설정이나 컨텍스트에 PAT를 넣지 않으므로, 두 worker가 동시에 돌아도 서로의 PAT가
섞일 수 없다 (구조적 격리).

또한 Spring의 발급 검증(작업 상태가 `SUBMITTED`인지, `headSha`가 현재 유효한 SHA인지,
PAT가 만료되지 않았는지)은 **점유 시점에 해야 의미가 있다.** 접수 시점에 발급하면 그 사이
MR이 close되거나 새 commit이 와도 이미 PAT가 나간 뒤다.

> 접수 핸들러와 worker 사이의 전달 매개체는 **DB(`ai_job` 테이블)** 다. `asyncio.Queue` 같은
> 인메모리 큐를 쓰면 프로세스 종료 시 job이 사라진다. 작업별 식별자는 `target` JSONB에 들어가고,
> PAT는 DB에 넣을 수 없으므로 worker가 나중에 Spring에 되묻는 구조가 필연적이다.

### 설계서와 달라지는 점

| 설계서 | 이 문서 | 이유 |
|---|---|---|
| 상태 12개 (`RETRY_WAIT` + `resumeStage` 등) | **5개** | 단계별 재개를 하지 않으므로 불필요 |
| Spring/FastAPI 각각 상태 머신 | FastAPI 것만 | Spring은 이번 범위 밖 |
| `(projectId, mrIid, headSha, jobType)` unique | **넣지 않는다** | `jobId`를 Spring이 생성한다. 의미상 중복 제거는 Spring 책임이며, 여기 걸면 Spring 재시도 시 원인 불명 409가 난다 |
| 방향별 service token 2개 | 기존 `X-Internal-Api-Key` 헤더 체계 재사용 | 이미 구현·문서화된 관례 |
| SSE 발행 | 없음 | 범위 밖 |
| `project_id`/`mr_iid`/`head_sha` 컬럼 | **`target` JSONB 1개** | 작업 타입(MR/Jenkins/...)마다 식별자가 다른데 컬럼을 늘리면 테이블이 sparse해진다. JSONB면 새 작업 타입에도 스키마 변경이 없다 |
| PAT를 전역 설정에 주입(starlette_context) | **함수 인자로 전달** | deepcopy·lazy 로딩 트랙·컨텍스트 격리 등 복잡도가 전부 사라진다. PAT가 전역 상태에 결코 들어가지 않아 격리가 구조적으로 보장된다 |
| `run_job`이 MR 식별자를 직접 받음 | **job_type → executor 딕셔너리** | Jenkins 확장 시 executor 1개 + 라우팅 1줄만 추가. worker와 run_job 공통 뼈대는 건드리지 않는다 |

PAT 취득 방식은 **설계서 원안과 동일**하다.

---

## 3. 사전 정리 (완료)

구현에 앞서 `pr_agent`의 결함을 수정하고 라우터를 개명했다. 상세 기록은 남기지 않는다 —
현재 코드가 진실이다. 결과만 요약하면:

- `litellm_ai_handler` import 제거 (존재하지 않는 모듈이라 `/review`가 100% 실패하고 있었다)
- `BaseAiHandler` ABC 삭제 → `OpenAIHandler` 단독 (구현체가 하나뿐이라 과설계였고,
  미구현 `deployment_id` 때문에 인스턴스화도 불가능했다)
- `PRAgent` → `AiAgent`, `pr_url` → `target`, 파일도 `agent/agent.py`로.
  예외를 삼키던 `except: return False`를 제거하고 반환을 `dict`로 바꿨다 ([4.2](#42-job-라우팅과-라우터-개명))
- 모델 `gpt-5-nano` / fallback `gpt-5-mini` — GMS 게이트웨이로 **실제 호출해 응답 확인**
- LLM 자격증명을 **`GMS_API_KEY` 하나로 통일** — `OpenAIHandler`가 `OPENAI_API_KEY` 대신
  `GMS_API_KEY`를 읽는다. 공지 분석(`core/gms_client.py`)과 같은 키라 `.env`에 값이 하나면 된다
  → **2026-08-07 철회**: MR 리뷰/Jenkins 분석은 요청 본문이 GMS 한도(~100KB)를 넘겨
  400으로 실패했다. 두 경로만 OpenRouter로 옮기면서 `OpenAIHandler`는 `OPENROUTER_API_KEY`,
  공지 분석은 `GMS_API_KEY`를 읽는다. 게이트웨이가 다르므로 **키를 합칠 수 없다**
- `openai`, `psycopg[binary,pool]`를 `pyproject.toml`에 명시

~~**남은 작업**~~ **완료**: dev 그룹에 `respx`, `pytest-asyncio` 추가했다. `litellm`은
착수 시점에 이미 정리돼 있었다 (`uv.lock`·`.venv` 어디에도 없음).

⚠️ nano는 컨텍스트 윈도우가 작아 diff가 큰 MR에서 `CONTEXT_TOO_LONG`이 날 수 있다.
fallback인 mini로 넘어가고, 그것도 부족하면 주 모델을 mini로 올린다.
→ **실측**: 26개 파일 MR(1373907!94)을 nano가 fallback 없이 소화했다 (60~90초/건).

### 구현 중 발견한 문제 (전부 수정·실행 검증됨, 상세는 [runbook.md](runbook.md) §6)

1. **설정 키 유실** — 업스트림 발췌 때 `[config]` 키 4개(`enable_custom_labels`,
   `use_extra_bad_extensions`, `verbosity_level`, `enable_auto_approval`)가 빠져 속성 접근에서
   즉사했다. `configuration.toml`에 복원했고, 속성 접근 키 전수 스캔으로 잔여 유실 없음을 확인.
2. **temperature** — gpt-5 계열은 temperature 기본값(1)만 지원한다. 업스트림 기본 0.2를 보내면
   400으로 전 모델이 실패한다. `ssafy_settings.toml`에 `temperature = 1`.

> 과거엔 Dynaconf lazy 초기화(`AttributeError: config`) 문제도 있었으나, PAT를 설정
> 컨텍스트가 아닌 함수 인자로 전달하도록 리팩토링하면서 `deepcopy` 의존이 통째로
> 사라져 이 문제는 재발 불가다.

---

## 4. 아키텍처

### 4.0 수신부와 worker는 어떻게 이어지는가

FastAPI 프로세스 안에는 성격이 다른 두 축이 있다.

```
uvicorn 프로세스 (단일)
├── HTTP 수신부       — Spring의 요청을 받고 즉시 응답. 리뷰를 하지 않는다
├── async worker A ┐
└── async worker B ┴─ lifespan에서 뜬 장수명 task. 무한 루프로 DB를 본다
```

**둘은 서로를 직접 호출하지 않는다.** 함수 호출도, `asyncio.Queue`도, 이벤트도 쓰지 않는다.
**유일한 통신 수단은 `ai_job` 테이블이다.**

```
수신부 ──INSERT (PENDING)──> [ ai_job 테이블 ] <──SELECT ... SKIP LOCKED── worker
```

인메모리 큐를 쓰지 않는 이유는 **프로세스가 죽으면 대기 중인 job이 전부 사라지기 때문**이다.
DB에 쓰면 재기동 후에도 남아 있고, worker가 여러 개여도 `SKIP LOCKED`가 중복 처리를 막는다.
"Spring과 FastAPI가 재시작돼도 접수된 작업이 유실되지 않는다"는 요구가 여기서 충족된다.

#### 전체 흐름 — DB 쓰기 시점을 중심으로

```
[수신부]  POST /internal/ai/jobs 도착
   │
   ├─ ① X-Internal-Api-Key 검증 → 틀리면 401
   ├─ ② payload 검증 (pydantic)
   ├─ ③ ▼DB쓰기: INSERT ai_job (status=PENDING)
   │      ON CONFLICT (job_id) DO NOTHING   ← 멱등. 같은 jobId 재전송이면 무시
   ├─ ④ commit
   └─ ⑤ 202 Accepted 반환               ← 여기서 HTTP 요청 끝. 리뷰는 시작도 안 했다

        ······ (수 ms ~ 수 분 뒤, worker가 한가해지면) ······

[worker]  1초마다 폴링
   │
   ├─ ⑥ ▼DB쓰기: 짧은 트랜잭션으로 점유
   │      SELECT ... WHERE status='PENDING' ORDER BY created_at
   │        FOR UPDATE SKIP LOCKED LIMIT 1
   │      UPDATE status='PROCESSING', lease_until=now()+10min, attempt=attempt+1
   │      COMMIT                          ← 트랜잭션 즉시 종료 (중요)
   │
   ├─ ⑦ Spring에 credential 요청 → PAT 수령        ┐
   ├─ ⑧ to_thread: 설정 주입 → GitLab 조회 → LLM   ├─ 전부 트랜잭션 "밖"
   ├─ ⑨ PAT 폐기                                   ┘
   │
   ├─ ⑩ ▼DB쓰기: UPDATE result=... (상태는 아직 PROCESSING)
   ├─ ⑪ Spring에 callback 전송 (backoff 재시도)
   └─ ⑫ ▼DB쓰기: callback 2xx 시 status=DONE|FAILED 확정
```

> ⑩에서 상태를 확정하지 않는 이유: DONE으로 먼저 바꾸면 callback 전달이 끝내 실패했을 때
> 아무도 다시 시도하지 않는다. PROCESSING으로 두면 lease 만료 후 재점유되어 전달까지
> 보장된다 (리뷰 재실행 비용은 들지만, 단계별 재개를 하지 않기로 한 트레이드오프의 일부다).

**DB 쓰기는 4번뿐이다** — ③ 접수, ⑥ 점유, ⑩ 결과 저장, ⑫ 완료.

#### 지켜야 할 규칙 3가지

**1. 수신부는 리뷰를 하지 않는다.** `INSERT` 후 바로 반환한다. 리뷰가 수십 초~수 분 걸리므로
HTTP 요청 안에서 처리하면 Spring이 타임아웃되고, GitLab webhook까지 밀린다.
`BackgroundTasks`도 쓰지 않는다 — 프로세스가 죽으면 사라져서 DB에 넣는 의미가 없어진다.

**2. 외부 호출은 트랜잭션 밖에서 한다.** ⑥에서 점유 트랜잭션을 **즉시 커밋**하고, GitLab·LLM·
Spring 호출(⑦⑧⑪)은 커넥션을 잡지 않은 상태로 한다. 리뷰 내내 트랜잭션을 열어두면 커넥션 풀이
마르고 다른 worker까지 막힌다.

**3. 점유는 원자적이어야 한다.** `SELECT` 후 `UPDATE`를 따로 하면 두 worker가 같은 행을 집는다.
`FOR UPDATE SKIP LOCKED`가 이걸 막는다 — 한 worker가 잠근 행을 다른 worker는 **기다리지 않고
건너뛴다**(`SKIP LOCKED` 없이 `FOR UPDATE`만 쓰면 두 번째 worker가 대기해버려 동시성이 사라진다).

#### 상태가 남기 때문에 가능한 것

- **재기동 복구** — `PENDING`은 그대로 처리되고, `PROCESSING`인 채 lease가 만료된 행은 다른
  worker가 회수한다
- **멱등** — 같은 `jobId`가 두 번 와도 `job_id` PK가 막는다
- **디버깅** — `GET /internal/ai/jobs/{jobId}`로 지금 어느 단계인지 볼 수 있다 (7.4절)

### 4.1 계층

```
main.py                  — 앱 조립. jobs 라우터 등록
core/lifespan.py         — DB 풀 + schema.sql 1회 → worker 2개 기동, 종료 시 cancel·정리
jobs/                    — 기존 review/를 개명
├── router.py            — POST /internal/ai/jobs, GET /internal/ai/jobs/{jobId}
├── config.py            — job 처리 전용 설정 (POSTGRES_*, AI_DB_SCHEMA, BACKEND_BASE_URL)
├── schemas.py           — 요청/응답 계약 (camelCase alias)
├── db.py                — psycopg AsyncConnectionPool, schema.sql 실행
├── schema.sql           — 테이블 정의 (target JSONB)
├── store.py             — job CRUD, 점유(SKIP LOCKED), lease 회수. SQL은 이 파일에만
├── worker.py            — worker 루프, 상태 전이, attempt 상한
├── runner.py            — job_type별 executor 라우팅 + to_thread + 전체 타임아웃
└── spring_client.py     — credential 조회 + callback 전송(backoff 재시도)

pr_agent/                — 오픈소스 개조본
├── agent/agent.py       — 범용 라우터  (개명 완료)
├── tools/pr_reviewer.py — 리뷰 실행 + classify_review_exception  (결과 계약·ID 전달 반영)
├── git_providers/__init__.py     — 팩토리  (ID 전달, 캐시 키 f"{project_id}!{mr_iid}")
└── git_providers/gitlab_provider.py — GitLab API 호출  (ID 경로 반영)
```

계획과 달라진 것:

- **`jobs/dependencies.py`는 삭제**했다 — 인증을 `core/security.py`의
  `verify_internal_api_key`(X-Internal-Api-Key + `hmac.compare_digest`)로 통일하니
  재수출만 하는 파일이 돼서다. (§2의 "인증 헤더" 결정과 일치)
- **`settings_injection.py`도 삭제**했다 — PAT를 함수 인자로 전달하도록 바꾸면서
  `gitlab_settings_context`·`_build_settings`·`deepcopy`·lazy 강제 초기화가 전부
  불필요해졌다. starlette_context 의존도 `pr_agent/`에서 제거했다 (§4.3).

**분리 근거** — 각 파일이 존재해야 하는 이유가 있다. 이유가 없는 파일은 만들지 않는다.

- `store.py` ↔ `worker.py`: SQL과 오케스트레이션 분리. `store.py`만 SQL을 알아서 점유 경합
  테스트를 worker 없이 할 수 있다.
- `runner.py`: `pr_agent` 경계. 설정 컨텍스트 주입과 `to_thread` 처리가 이 한 파일에 갇히고,
  worker는 `await run_review(...)`만 안다.
- `spring_client.py`: Spring 호출(credential + callback)을 한 곳에 모은다. respx로 갈아끼우는 지점.

**만들지 않는다**: `repositories/`, `services/`, `models/`, ORM 엔티티 계층, 추상 base class.
함수 몇 개로 끝나는 것을 패키지로 감싸지 않는다.

### 4.2 job 라우팅과 라우터 개명

기존 `pr_agent/agent/pr_agent.py`에는 Git 종속 코드가 없었다(import도, `git_provider` 참조도
없음). `pr_url`은 단지 첫 인자의 이름일 뿐이었으므로 **이름만 일반화해서 범용 라우터**로 만들었다.

| 이전 | 현재 |
|---|---|
| `PRAgent` | `AiAgent` |
| `pr_url` 파라미터 | `target` |
| `pr_agent/agent/pr_agent.py` | [`pr_agent/agent/agent.py`](../../pr_agent/agent/agent.py) |
| `command2class` | 유지 (이미 범용) |

```python
command2class = {
    "review": PRReviewer,
    "review_pr": PRReviewer,
    # 확장 예: "jenkins_failure": JenkinsAnalyzer,
}

class AiAgent:
    async def handle_request(self, target, request) -> dict:
        ...
        if action not in command2class:
            raise ValueError(f"Unknown command: {action}")
        with get_logger().contextualize(command=action, target=target):
            return await command2class[action](target, args=[]).run()
```

함께 바뀐 것:

- `ai_handler` 인자 제거 → `PRReviewer`의 기본값(`OpenAIHandler`)이 쓰인다. `litellm` import도 사라졌다
- **`except: return False` 제거** — 예외를 그대로 올린다. 삼키면 worker가 실패 원인을 알 수 없어
  재시도와 영구 실패를 구분하지 못한다
- 반환을 `bool` → `dict`
- `_handle_request`/`handle_request` 이중 구조를 하나로 합쳤다 (예외 래핑이 사라졌으므로 불필요)

값 클래스의 규약(생성자 `(target, args=[], pat=None)` + `async run()`)은 abstract class로
강제하지 않고 docstring으로만 명시했다. worker는 `job_type`으로 executor를 골라
`target`(작업별 식별자 dict)과 `pat`를 넘기고(`jobs/runner.py`의 `_EXECUTORS`),
executor가 command 문자열을 정해 이 라우터에 넘긴다. **분기 지점을 두 곳으로 나누지 않는다.**

**구현 노트 — ID는 target으로 전달한다.** 라우터 규약이 `(target, args)`뿐이므로 worker
경로에서는 `target=(project_id, mr_iid)` 튜플을 넘기고, `PRReviewer.__init__`이 튜플이면
ID 경로로, 문자열이면 URL 경로로 해석한다. 별도 키워드 인자를 라우터에 뚫는 것보다
"target은 도구가 해석할 식별자"라는 기존 규약에 맞다.

### 4.3 PAT는 함수 인자로 전달한다

`pr_agent` 전체가 dynaconf `get_settings()`에 묶여 있다. 과거엔 PAT를 전역 설정의
깊은 복사본에 박아넣고 `starlette_context`로 스레드별로 격리했는데, 이 방식은
`deepcopy`·lazy 로딩 트랩·컨텍스트 격리 검증 등 복잡도가 높았다.

**PAT를 함수 인자로 전달하는 것으로 단순화했다.** PAT는 결국 `GitLabProvider.__init__`
한 곳에서만 쓰이므로, 거기까지 인자로 전달하면 된다.

```
worker.fetch_credential() → pat (문자열)
  → runner._run_review_sync(pat, target)
    → AiAgent.handle_request(target, command, pat=pat)
      → PRReviewer(target, args=[], pat=pat)
        → get_git_provider_with_context(target, pat=pat)
          → GitLabProvider(target, pat=pat)    ← private_token=pat 로 GitLab 클라이언트 생성
```

PAT가 전역 설정이나 컨텍스트에 결코 들어가지 않으므로:

- 두 worker가 동시에 돌아도 **서로의 PAT가 섞일 수 없다** (구조적 격리)
- `deepcopy`가 없으니 Dynaconf lazy 로딩 트랩(`AttributeError: config`)도 재발 불가
- `starlette_context` 의존을 `pr_agent/`에서 완전히 제거했다

`get_settings()`는 이제 단순히 `global_settings`를 반환한다. PAT·URL·SSL_VERIFY 중
PAT만 작업마다 다르고, 나머지는 고정값이므로 전역 설정에서 읽어도 된다.

> CLI 호환: `GitLabProvider.__init__`은 `pat or get_settings().get("GITLAB.PERSONAL_ACCESS_TOKEN")`
> 순으로 폴백한다. SSAGY worker 경로에선 항상 pat 인자가 주어진다.

### 4.4 동기 GitLab 호출을 스레드로 밀어낸다

`python-gitlab`은 **동기** 라이브러리다(내부적으로 `requests` 사용). FastAPI/uvicorn은 단일
스레드 이벤트 루프에서 모든 async task를 번갈아 실행하는데, **동기 호출은 `await`이 없으니
차례를 넘기지 않는다.** 그동안 이벤트 루프 전체가 멈춘다.

GitLab 호출을 2초로 흉내내고 worker 2개 + `/health`를 동시에 돌려 재현한 결과:

```
worker1 완료 @2.0s
worker2 완료 @4.0s     ← 순차 실행 (동시성 없음)
health 응답 @4.0s      ← 4초 동안 서버가 죽어 있었음
```

두 가지가 깨진다.

1. **HTTP 엔드포인트 전체가 멈춘다** — `/health`는 물론 Spring의 `POST /internal/ai/jobs`도
   대기한다. [9장](#9-완료-조건)의 "job이 없을 때 `/health`가 즉시 응답"이 실패한다.
2. **worker 2개가 동시에 돌지 않는다** — "최대 2건 동시 처리"라는 전제가 무너진다.

실제 리뷰 1건은 GitLab을 **여러 번** 호출하므로(4.5 참조) 큰 MR이면 수십 초간 서버가 멈춘다.

**해결: 리뷰 실행 전체를 `asyncio.to_thread`로 밀어낸다.** 같은 코드에 한 줄만 바꾼 결과:

```
health 응답 @0.0s / @0.5s / @1.0s / @1.5s   ← 서버가 계속 살아 있음
worker1 완료 @2.0s
worker2 완료 @2.0s                           ← 진짜 동시 실행
```

`gitlab_provider.py`의 호출 20여 곳을 하나씩 감싸지 않는다 — 침습적이고 놓치기 쉽다.
`PRReviewer.run()` 안에 동기 GitLab 호출과 async LLM 호출이 **섞여 있으므로**, 실행 전체를
스레드에 두고 그 안에서 자체 이벤트 루프를 돌리는 편이 깔끔하다.

```python
# jobs/runner.py
def _run_review_sync(pat, project_id, mr_iid):
    """동기 컨텍스트. PAT를 인자로 넘기고 설정 컨텍스트는 열지 않는다."""
    return asyncio.run(AiAgent().handle_request((project_id, mr_iid), "/review", pat=pat))

pat = await spring_client.fetch_credential(job_id)   # 점유 직후에만 조회
try:
    result = await asyncio.to_thread(_run_review_sync, pat, project_id, mr_iid)
finally:
    del pat                                     # 메모리 참조 제거
```

PAT 수명이 이 블록으로 한정되므로, 설계서의 "GitLab 호출이 끝나면 worker 메모리 참조를
제거한다"가 코드 구조로 강제된다.

> ⚠️ **PAT 격리** — PAT가 전역 상태가 아닌 **함수 인자**로만 흐르므로, 두 worker가
> 서로 다른 PAT로 동시 실행돼도 섞일 수 없다. `test_runner_isolation.py`가 이를
> 회귀로 묶어둔다 (스레드 2개 × 서로 다른 pat → 각자 자기 pat만 기록).

### 4.5 GitLab API 호출 위치

GitLab API를 호출하는 파일은
[`pr_agent/git_providers/gitlab_provider.py`](../../pr_agent/git_providers/gitlab_provider.py)
**하나뿐이다.** `python-gitlab` SDK를 쓴다.

| 줄 | 호출 | 목적 |
|---|---|---|
| 387 | `gl.projects.get(id_project).mergerequests.get(id_mr)` | **MR 로드 (모든 것의 시작)** |
| 111 | `mr.diffs.list(get_all=True)` | diff 목록 |
| 154, 230 | `mr.changes()` | 변경 파일 |
| 125 | `projects.get(...).files.get(path, branch)` | 원본 파일 전체 (맥락 확장) |
| 308 | `projects.get(...).languages()` | 주 언어 판별 |
| 305, 319 | `mr.title`, `mr.description` | MR 메타데이터 |

호출 흐름:

```
PRReviewer.__init__
  └─ get_git_provider_with_context(pr_url, pat=pat)   ← 팩토리. 인자로 받은 pat를 전달
       └─ GitLabProvider(pr_url, pat=pat)
            └─ _set_merge_request()
                 └─ 387행에서 실제 API 호출     ← PAT는 pat 인자에서 온다
```

⚠️ **쓰기 호출이 남아 있다** — `notes.create`(publish_comment), `mr.save()`(publish_labels).
→ **확인 완료**: 리뷰 실행 경로(run())는 이 메서드들을 호출하지 않는다 —
`set_review_labels`는 run()에서 호출부가 제거됐고 `publish_output=false` 가드도 있으며,
`publish_comment`는 auto_approve/config-에러 폴백 경로에서만 접근 가능하다.
리뷰 10건 처리 후 GitLab API로 실측: **생성된 note 0건, 라벨 0개** (완료 조건 §9 보안 참조).

> **python-gitlab을 httpx로 바꾸지 않는다.** 이 코드는 `get_all=True`(페이지네이션 자동 처리),
> `.decode()`(base64 자동 디코딩), lazy iterator 등 SDK 기능에 의존한다. 특히 페이지네이션을
> 직접 구현하면 파일 30개 넘는 MR에서 **조용히 일부 파일이 누락**될 수 있다. 동기라는 단점은
> 위 `to_thread`로 해소된다.

### 4.6 MR 식별 — `projectId` + `mrIid`

387행이 이미 **숫자 ID 두 개로만** API를 호출한다. `python-gitlab`의 시그니처도
`ProjectManager.get(id: str | int)`로 확인했다. URL은 `_parse_merge_request_url`로 쪼개서
이 두 값을 얻는 용도일 뿐이다.

따라서 payload에 URL을 실으면 **URL 조립 → 파싱 → ID 추출**이라는 불필요한 왕복이 된다.
Spring은 webhook에서 `projectId`와 `iid`를 이미 구조화된 값으로 갖고 있다. 게다가 URL 파싱은
subgroup 경로(`/a/b/c/-/merge_requests/42`) 등에서 깨질 여지가 있지만 숫자 ID는 그렇지 않다.

**payload는 `projectId` + `mrIid`로 한다.** 대신 **호출 경로 4곳**을 함께 고쳐야 한다 —
provider 생성자만 고치면 ID가 전달될 방법이 없다.

| # | 파일 | 변경 |
|---|---|---|
| 1 | `gitlab_provider.py` `__init__` | `project_id`/`mr_iid` 키워드 인자 추가 |
| 2 | `gitlab_provider.py` `_set_merge_request` | URL 파싱을 건너뛰는 분기 |
| 3 | `git_providers/__init__.py` `get_git_provider_with_context` | ID 전달. **캐시 키를 `f"{project_id}!{mr_iid}"`로** |
| 4 | `tools/pr_reviewer.py` `__init__` | ID를 팩토리로 전달 |

```python
def __init__(self, merge_request_url=None, *, project_id=None, mr_iid=None, incremental=False):
    ...
    if project_id is not None:
        self.id_project, self.id_mr = project_id, mr_iid
    else:
        self.id_project, self.id_mr = self._parse_merge_request_url(merge_request_url)
```

`_parse_merge_request_url`은 **남겨둔다** (URL 경로도 계속 동작하게).

`self.pr_url`은 로그·프롬프트에서 쓰이므로 ID 경로에서도 채운다 — MR 로드 후 `self.mr.web_url`.
248행이 이미 이 값을 쓰고 있으므로 존재가 보장된다.

---

## 5. 데이터 모델

테이블 하나로 끝난다. 스키마는 Spring과 분리한다.

**구현 노트**: 실제 [schema.sql](../../jobs/schema.sql)은 스키마 이름을 **한정하지 않는다** —
스키마가 `AI_DB_SCHEMA` 환경변수로 정해지기 때문이다. `jobs/db.py`가 접속 옵션
`search_path`로 스키마를 고정하고 `CREATE SCHEMA IF NOT EXISTS`를 먼저 실행한다.
덕분에 테스트는 같은 SQL로 별도 스키마(`ssagy_ai_test`)를 쓴다. 아래는 dev 기준 결과 형태다.

```sql
CREATE SCHEMA IF NOT EXISTS ssagy_ai_dev;

CREATE TABLE IF NOT EXISTS ssagy_ai_dev.ai_job (
    job_id        TEXT PRIMARY KEY,          -- Spring이 생성. 멱등성 키
    job_type      TEXT NOT NULL,             -- MR_REVIEW (확장 지점: JENKINS_FAILURE_ANALYSIS 등)
    workspace_id  BIGINT NOT NULL,
    target        JSONB NOT NULL,            -- 작업별 식별자. MR: {projectId, mrIid, headSha}, Jenkins: {jobName, buildNumber}
    status        TEXT   NOT NULL,           -- 아래 상태 머신 참조
    skip_reason   TEXT,                      -- no_files | empty_prediction
    error_code    TEXT,                      -- 정규화된 오류 코드
    result        JSONB,                     -- {markdown, data}
    lease_until   TIMESTAMPTZ,
    attempt       INT    NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_ai_job_claim
    ON ssagy_ai_dev.ai_job (status, created_at);
```

**PAT 컬럼은 없다.** worker가 점유 후 Spring에서 받아 메모리에서만 쓴다.

**`target`은 작업별 식별자를 JSONB에 넣는다.** MR 리뷰면 `{projectId, mrIid, headSha}`,
Jenkins 분석이면 `{jobName, buildNumber}`. 새 작업 타입이 와도 스키마 변경 없이 target
필드만 추가하면 된다 (마이그레이션 불필요 원칙 유지).

### 상태 머신

```
PENDING ──점유──> PROCESSING ──┬─ 리뷰 성공 + callback 성공 ──> DONE
   ^                           ├─ 리뷰 skip (no_files 등) ────> DONE (+ skip_reason)
   │                           ├─ LLM/영구 오류 ──────────────> FAILED (+ error_code)
   │                           └─ GitLab 일시 오류, lease 만료 ┐
   └───────────────────────────────────────────────────────────┘
                                                    (attempt 증가, 상한 초과 시 FAILED)

SUPERSEDED — 컬럼과 상태만 준비한다. 이번 범위에는 전이 트리거가 없다.
             새 SHA를 알려줄 주체가 Spring인데 그 코드가 없기 때문이다.
```

`skipped`는 실패가 아니므로 별도 상태를 만들지 않고 `DONE` + `skip_reason`으로 둔다.
Spring은 callback의 `markdown`이 비어 있으면 GitLab에 note를 쓰지 않으면 된다.

### 스키마 생성 시점

`schema.sql`은 **lifespan에서 worker를 스폰하기 전에 1회만** 실행한다. worker 2개가 각자
실행하면 경합한다(`CREATE TABLE IF NOT EXISTS`가 멱등이더라도 동시 실행 시 Postgres가
`duplicate key ... pg_type_typname_nsp_index` 오류를 낼 수 있다).

```
lifespan startup:
  1. 커넥션 풀 생성
  2. schema.sql 실행  ← 여기서 1회
  3. worker 2개 스폰
```

### DB 접속 설정

접속 정보는 `POSTGRES_HOST` / `POSTGRES_PORT` / `POSTGRES_DB` / `POSTGRES_USER` /
`POSTGRES_PASSWORD`로 쪼개서 쓴다(Spring과 같은 관례). `jobs/config.py`가 이 변수들을 읽고,
스키마 이름만 `AI_DB_SCHEMA`로 새로 추가한다. `.env.example`에 반영해 뒀다.

**로컬 개발은 [`backend/compose.yml`](../../../backend/compose.yml)의 `sixmen-postgres`를 쓴다.**
5432 포트가 호스트에 열려 있어 바로 붙을 수 있다 (접속 확인 완료).

```
localhost:5432 / ssafydb / ssafy
```

⚠️ `infra/docker-compose.infra.yml`의 `ssafy-postgres`는 **포트를 열지 않고** `global-net`
전용이다. 배포 시에는 `ai` 컨테이너도 그 네트워크에 붙어야 하고, 이때 `POSTGRES_HOST`는
`localhost`가 아니라 컨테이너명이 된다.

### `result` 크기

리뷰 markdown과 구조화 데이터를 `JSONB`에 그대로 저장한다. 설계서에 있던 gzip 압축은 쓰지
않는다. 큰 MR이면 수십 KB가 될 수 있으나 Postgres `JSONB`가 감당하는 범위이고, 조회 주체가
디버깅용 `GET` 하나뿐이라 문제되지 않는다. **보관 기간 정책은 이번 범위 밖이다** — 운영에서
행이 쌓이면 그때 정리 정책을 정한다.

---

## 6. 재시도 정책

**핵심: 재시도 계층이 이미 두 겹 있다.** 여기에 worker 재시도를 얹으면 곱해진다.

1. [`openai_ai_handler.py:31`](../../pr_agent/algo/ai_handlers/openai_ai_handler.py) —
   `@retry(stop=stop_after_attempt(3))`. LLM 호출당 최대 3회 (`RateLimitError`는 제외).
2. [`pr_reviewer.py:146`](../../pr_agent/tools/pr_reviewer.py) —
   `retry_with_fallback_models`. 주 모델 실패 시 fallback 모델로. 모델 2개.

이미 **3 × 2 = 최대 6회** LLM 호출이 일어난다. worker가 3회 더 하면 18회가 되고, worker가
2개뿐이라 그동안 다른 job이 전부 대기한다.

| 실패 지점 | 재시도 주체 | 정책 |
|---|---|---|
| LLM 호출 | tenacity(3) × fallback(2) | worker는 재시도하지 **않는다**. 바로 `FAILED` |
| **GitLab 조회** | **worker** | tenacity는 openai 예외만 잡는다. GitLab 5xx/timeout은 아무도 재시도하지 않는 구멍이다. LLM을 태우지 않으므로 싸다. 최대 2~3회 |
| credential 조회 | worker | Spring 일시 오류면 재시도. `401`/`403`이면 즉시 `FAILED` |
| Spring callback | worker | 결과는 이미 DB에 있고 전달만 실패한 것이므로 반드시 재시도 (backoff) |
| 프로세스 종료 | lease 회수 | 재시도가 아니라 다른 worker가 주워간다 |

즉 **"LLM만 재실행하지 않는다"**가 정확한 표현이다.

### 오류 코드

`error_code`는 자유 문자열이 아니라 고정 집합이다. 원문 예외 메시지나 PAT를 로그·응답에
넣지 않는다.

```
RATE_LIMITED | CONTEXT_TOO_LONG | LLM_TIMEOUT | INVALID_RESPONSE
GITLAB_AUTH  | GITLAB_NOT_FOUND | GITLAB_UNAVAILABLE
CREDENTIAL_DENIED | UNKNOWN
```

분류는 LLM 호출부에 가까운 `pr_reviewer` 쪽에서 하고, worker는 코드만 보고 판단한다.
worker에 LLM 지식을 두지 않는다.

**분류기는 `pr_reviewer.py`의 `classify_review_exception` 하나다.** 예외 타입으로 나눈다
(`openai.RateLimitError`, `gitlab.GitlabAuthenticationError`, `gitlab.GitlabGetError` 등).

**구현 노트 — 호출 지점은 두 곳이 됐다.** GitLab 인증 실패·404는 `PRReviewer` **생성자**
(MR 로드)에서 나는데, 생성은 `run()` 밖이라 run()의 except가 못 잡는다. 그래서
`run()`의 except와 `jobs/runner.py`(생성자 예외가 올라오는 곳)가 **같은 분류기**를 쓴다.
분류 지식 자체는 한 곳에 있다.

⚠️ **한 가지 난관**: `retry_with_fallback_models`는 모든 모델이 실패하면 원인을 뭉개서 던진다.

```python
raise Exception(f"Failed to generate prediction with any model of {all_models}") from e
```

원본 예외는 `__cause__`(`from e`)에 남아 있으므로 **`exc.__cause__`를 확인해 분류**한다.
그래도 판별이 안 되면 `UNKNOWN`으로 떨어뜨리고 상세는 로그에만 남긴다. 필요하면
`pr_processing.py`의 해당 줄을 고쳐 원인 예외를 그대로 올리도록 바꾸는 것도 방법이다.

[`pr_reviewer.py:166`](../../pr_agent/tools/pr_reviewer.py)이 현재 모든 예외를
`{"status": "error", "reason": str(e)}`로 삼켜서 worker가 판단할 근거가 없다. 결과 계약을
아래로 바꾼다.

```python
{"status": "reviewed", "markdown": ..., "data": ...}
{"status": "skipped",  "skip_reason": "no_files"}
{"status": "failed",   "error_code": "CONTEXT_TOO_LONG", "retryable": False}
```

---

## 7. 엔드포인트 계약

**이 절이 다음 작업(Spring 연동)의 명세 역할을 한다.**

### 7.0 전체 그림

방향이 헷갈리기 쉬우므로 **누가 누구를 부르는지**부터 정리한다.

| # | 엔드포인트 | 사는 곳 | 부르는 쪽 | 목적 |
|---|---|---|---|---|
| ① | `POST /internal/ai/jobs` | **FastAPI** | Spring | 작업 요청 수신 → `202` |
| ② | `POST /internal/ai-review/jobs/{jobId}/gitlab-credential` | **Spring** | FastAPI worker | PAT 받아오기 |
| ③ | `POST /internal/ai-review/callbacks` | **Spring** | FastAPI worker | **최종 결과 전달** |
| ④ | `GET /internal/ai/jobs/{jobId}` | **FastAPI** | 개발자·테스트 | 디버깅용 상태 조회 |

```
Spring ──① POST /internal/ai/jobs──────────> FastAPI
       <─────────── 202 (접수 완료, 결과 아님) ─┘
                                                  │ (worker가 나중에 처리)
       <─② credential 요청 (PAT 달라)────────────┤
       ──── PAT ────────────────────────────────>│   (PAT는 함수 인자로만 흐름)
                                                  │ GitLab 조회 + LLM 리뷰
       <─③ callback (리뷰 결과) ──────────────────┘
       ──── 2xx ────────────────────────────────>
```

**핵심: ①의 HTTP 응답으로 결과를 주지 않는다.** 리뷰가 수십 초~수 분 걸리므로 요청을
붙잡고 있을 수 없다. `202`로 "접수했다"만 즉시 답하고, 결과는 나중에 ③으로 **별도 요청**을
보내 전달한다. 요청-응답 한 쌍이 아니라 **왕복 두 번**이다.

②③은 FastAPI가 **클라이언트**로서 Spring을 호출한다. 이번 범위에서 만드는 것은
`jobs/spring_client.py`(호출하는 코드)뿐이고, 엔드포인트 자체는 Spring 몫이라 범위 밖이다.
테스트는 [8장](#8-spring-없이-동작-확인하기)의 `fake_spring.py`로 대신한다.

**FastAPI에 새로 만드는 것은 ①과 ④ 둘뿐이다.**

### 7.1 job 접수 — Spring → FastAPI (①)

```http
POST /internal/ai/jobs
X-Internal-Api-Key: <INTERNAL_API_KEY>
Content-Type: application/json
```

```json
{
  "jobId": "0198f7e2-...",
  "jobType": "MR_REVIEW",
  "workspaceId": 5,
  "target": {
    "projectId": 17,
    "mrIid": 42,
    "headSha": "abc123"
  }
}
```

- **PAT를 싣지 않는다.** 메타데이터만 받는다 (2.1 참조)
- **`target`은 작업별 식별자** — job_type에 따라 키가 다르다. MR_REVIEW면
  `projectId`/`mrIid`/`headSha`, Jenkins 분석이면 `jobName`/`buildNumber` (§5 참조)
- 검증 후 DB commit → `202 Accepted`
- **같은 `jobId`가 이미 있으면 새로 만들지 않고 `202`** (멱등)
- 저장에 실패하면 `202`를 반환하지 않는다

### 7.2 GitLab credential 조회 — FastAPI → Spring (②)

worker가 job을 점유한 **직후**에만 호출한다.

```http
POST /internal/ai-review/jobs/{jobId}/gitlab-credential
X-Internal-Api-Key: <INTERNAL_AI_API_KEY>
```

Spring이 검증할 조건 (설계서 §GitLab credential 제공):

- `jobId`가 존재하고 작업 상태가 유효하다 (`CANCELLED`/`FAILED`/`COMPLETED`/`SUPERSEDED`가 아님)
- `workspaceId`, `projectId`, `mrIid`가 저장 정보와 일치한다
- `headSha`가 현재 유효한 리뷰 SHA다
- workspace의 GitLab 연결과 PAT가 존재하고 만료되지 않았다

응답은 **PAT만** 반환한다.

```json
{ "pat": "glpat-..." }
```

GitLab base URL은 받지 않는다 — `pr_agent/settings/ssafy_settings.toml`에
`[gitlab] url = "https://lab.ssafy.com"`이 이미 있고, GitLab 인스턴스가 하나뿐이라
Spring이 매번 보낼 이유가 없다.

FastAPI는 PAT를 **DB·로그·trace에 남기지 않는다.**

### 7.3 결과 callback — FastAPI → Spring (③)

```http
POST /internal/ai-review/callbacks
X-Internal-Api-Key: <INTERNAL_AI_API_KEY>
```

```json
{
  "jobId": "0198f7e2-...",
  "jobType": "MR_REVIEW",
  "target": {
    "projectId": 17,
    "mrIid": 42,
    "headSha": "abc123"
  },
  "status": "DONE",
  "skipReason": null,
  "errorCode": null,
  "result": { "markdown": "...", "data": {} }
}
```

Spring이 `2xx`를 주면 전달 책임 완료. timeout·비2xx면 같은 `jobId`로 재시도한다.

### 7.4 job 조회 — 디버깅·테스트 전용 (④)

```http
GET /internal/ai/jobs/{jobId}
X-Internal-Api-Key: <INTERNAL_API_KEY>
```

```json
{
  "jobId": "test-1",
  "status": "PROCESSING",
  "attempt": 0,
  "skipReason": null,
  "errorCode": null,
  "createdAt": "2026-08-01T07:00:00Z",
  "updatedAt": "2026-08-01T07:00:12Z"
}
```

> **Spring이 쓰라고 만드는 것이 아니다.** Spring도 자기 DB에 job 상태를 갖고 있고 결과는
> ③ callback으로 밀어주므로 polling할 이유가 없다. Spring이 이걸 주기적으로 부르면
> callback 구조 자체가 무의미해진다.
>
> 용도는 **개발 중 디버깅**이다. worker가 비동기라 job을 넣어도 즉시 아무 일도 일어나지
> 않고, 실패해도 로그를 뒤져야 한다. 이 엔드포인트가 없으면 매번 `psql`로 DB를 직접 봐야
> 한다. [9장](#9-완료-조건)의 "상태 전이를 확인할 수 있다"도 이것으로 검증한다.
>
> 결과 본문(`result`)은 반환하지 않는다 — 상태 추적이 목적이고, 리뷰 본문은 callback으로
> 이미 Spring에 전달된다.

### 7.5 기존 `POST /review`

**삭제했다.** 버전 접미사(`v2`)를 붙이지 않는다. 함께 제거된 것: `jobs/dependencies.py`
(X-Internal-Key 검증 — core/security.py로 통일), `inject_gitlab_settings`,
`RawContextMiddleware`, 그리고 PAT를 함수 인자로 전달하도록 바꾸면서
`jobs/settings_injection.py`와 `starlette_context` 의존 전체 (§4.3).

---

## 8. Spring 없이 동작 확인하기

Spring 코드가 없어도 **전 구간 실동작 테스트가 가능하다.**

### (a) 가짜 Spring — 실제 동작 확인

`tests/fake_spring.py`에 **credential 발급 + callback 수신** 두 엔드포인트를 가진 FastAPI 앱을
둔다. **Spring이 이번 범위에서 하는 일이 그게 전부다.**

```python
# tests/fake_spring.py (요지)
@app.post("/internal/ai-review/jobs/{job_id}/gitlab-credential")
def credential(job_id: str):
    return {"pat": os.environ["DEV_GITLAB_PAT"]}

@app.post("/internal/ai-review/callbacks")
def callback(body: dict):
    print(json.dumps(body, ensure_ascii=False, indent=2))
    return {}
```

```bash
uv run uvicorn tests.fake_spring:app --port 9000
```

job 투입은 `curl`로 한다. **PAT를 싣지 않는다.**

```bash
curl -X POST localhost:8000/internal/ai/jobs \
  -H "X-Internal-Api-Key: dev-key" \
  -H "Content-Type: application/json" \
  -d '{"jobId":"test-1","jobType":"MR_REVIEW","workspaceId":5,"projectId":17,"mrIid":42,"headSha":"abc123"}'
```

**실제 GitLab MR + 실제 GMS LLM + 실제 DB로 전 구간이 돈다.** "있다고 가정"이 아니다.

`fake_spring.py`는 그대로 **Spring 구현 명세**가 된다. 다음 작업에서 이 파일을 보고 맞추면
양쪽이 다른 모양으로 만들어지는 일이 없다.

> 개발용 PAT는 **가짜 Spring이 발급**한다. FastAPI가 `.env`에서 PAT를 직접 읽는 폴백을 만들면
> 안 된다. Spring 연동 시 죽은 코드가 되고 "PAT는 credential API로만 온다"는 계약이 흐려진다.

### (b) 단위·통합 테스트 — respx

credential 실패, callback 재시도처럼 실패를 유도해야 하는 검증에 쓴다.

### (c) DB 테스트는 PostgreSQL로

`FOR UPDATE SKIP LOCKED`는 **PostgreSQL 전용**이다. SQLite로 테스트하면 점유 경합 검증이
불가능하다. 로컬 컨테이너나 dev DB의 별도 스키마를 쓴다.

---

## 9. 완료 조건

"유실되지 않는다" 같은 문장은 판정할 수 없으므로 전부 실행 가능한 형태로 적는다.

**각 항목이 어느 테스트/절차로 검증됐는지는 [testing.md](testing.md) §3의 매핑 표 참조.**

### 기능

- [x] 같은 `jobId`로 20회 POST → job 행 1개, 응답 전부 `202`
- [x] job 투입 → 실제 GitLab MR 리뷰 결과가 `fake_spring`에 도착
- [x] `GET /internal/ai/jobs/{jobId}`로 상태 전이를 확인할 수 있다
- [ ] 변경 파일이 없는 MR → `DONE` + `skip_reason="no_files"`, callback의 `markdown`이 빈 문자열
      — **부분 검증**: worker 계층(skipped → DONE + 빈 markdown callback)은 자동 테스트로
      통과했으나, `pr_reviewer`의 `no_files` 분기는 변경 파일 0개인 실 MR을 확보할 수 없어
      (MR 생성은 GitLab 쓰기라 하지 않음) 미검증. Spring 연동 후 실 MR로 확인할 것

### 동시성 (가장 중요)

- [x] worker 2개 기동 + job 5건 → 각 job이 **정확히 1회** 처리, 동시 실행 최대 2
      (실측: 5건 전부 attempt=1·callback 1회, PROCESSING 최대 2, 186초 — 직렬이면 ~385초)
- [x] **서로 다른 PAT 2건 동시 처리 → 각 job이 자기 PAT로만 GitLab 호출** (4.3의 격리 검증).
      PAT가 함수 인자로만 흐르므로 전역 상태에 결코 들어가지 않는다 — 구조적 격리
      (스레드 2개 × 다른 PAT 자동 테스트. 실 PAT는 1개뿐이라 라이브는 불가 — testing.md §5)
- [x] job이 없을 때 `/health`가 즉시 응답 (실측 1.3~4.5ms)
- [x] **리뷰가 진행 중일 때도 `/health`와 `POST /internal/ai/jobs`가 즉시 응답**
      (실측: /health 1.2~2.5ms, POST 202 15ms)
- [x] **worker 2건이 실제로 병렬** — 1건 77초 / 동시 2건 ~85초
- [x] 처리 중 DB transaction을 붙잡고 있지 않다 (5건 처리 내내 `idle in transaction` 0)

### 장애

- [x] `PROCESSING` 중 프로세스 kill → 재기동 후 lease 만료분을 다른 worker가 회수
      (kill -9 실측, lease는 UPDATE로 앞당겨 만료)
- [x] graceful shutdown: 종료 신호 시 새 job 점유를 멈추고 진행 중 job을 `PENDING`으로 되돌린다
      (SIGTERM 실측)
- [x] callback이 500을 반환 → 재시도 후 성공하면 `DONE` (respx)
- [x] credential API가 403 → 재시도 없이 `FAILED` + `CREDENTIAL_DENIED`
- [x] GitLab 5xx → `attempt` 증가 후 재시도, 상한 초과 시 `FAILED` (상한 `MAX_ATTEMPTS`=3)
- [x] job 하나가 무한정 worker를 점유하지 않는다 (전체 타임아웃 `JOB_TIMEOUT_SECONDS`=300)

### 보안

- [x] 리뷰 1건 처리 후 DB 전체와 로그 파일에 PAT 문자열이 **없다**
      (리뷰 10건 후 pg_dump·로그 grep 0건)
- [x] **대기 중(`PENDING`)인 job에는 PAT가 결부되지 않는다** — 접수 요청에 PAT가 없고,
      메모리에도 보관하지 않는다
- [x] `X-Internal-Api-Key`가 틀리면 `401`
- [x] 오류 응답·로그에 예외 원문이나 자격증명이 들어가지 않는다
      (응답·callback은 정규화 코드만. 내부 로그의 예외 상세는 §6의 "상세는 로그에만"에 따라 허용,
      자격증명은 로그에서도 grep으로 부재 확인)
- [x] **GitLab에 쓰기가 발생하지 않는다** — 리뷰 10건 처리 후 GitLab API 실측:
      당일 생성 note 0건, 라벨 0개

---

## 10. 구현 순서 제안 — **전 단계 완료 (2026-08-01)**

각 단계가 끝날 때마다 동작하는 상태를 유지한다.

1. ~~**사전 정리**~~ ([3장](#3-사전-정리-완료)) — **완료**
2. ~~**전 구간 1회 실행 검증**~~ — **완료.** 기존 `/review`로 실 MR 리뷰 성공 (77초, 마크다운
   3,888자). 이 단계에서 3장의 "발견한 문제 3건"이 전부 드러나 수정됐다
3. ~~**`review/` → `jobs/` 개명**~~ — **완료** (import 4곳)
4. ~~**provider ID 경로**~~ (4.6) — **완료.** ID·URL 두 경로 모두 실 MR 로드 확인
5. ~~**DB 계층**~~ — **완료** + 점유 경합 테스트 (`tests/test_store.py`)
6. ~~**worker + runner**~~ — **완료.** 격리(4.3)·병렬성(4.4)은 `tests/test_runner_isolation.py`
7. ~~**엔드포인트 교체**~~ — **완료** (`tests/test_router.py`)
8. ~~**spring_client + fake_spring**~~ — **완료.** 실 MR 전 구간 E2E 통과
9. ~~**장애 처리**~~ — **완료.** SIGTERM·kill -9·lease 회수 라이브 검증
10. ~~**문서화**~~ — **완료** ([runbook.md](runbook.md), [testing.md](testing.md), 이 문서)

---

## 11. 작업 원칙

[`ai/AGENTS.md`](../../AGENTS.md)의 3원칙을 따른다. 특히 이 작업에서 중요한 것:

- **추측 제로** — 문서와 코드가 충돌하면 **코드를 진실로 본다.** 이 문서도 예외가 아니다.
  구현 중 사실과 다른 내용을 발견하면 그대로 진행하지 말고 지적한다.
- **단순함이 먼저** — 요청받지 않은 추상화·유연성·설정 가능성을 넣지 않는다.
  일어날 수 없는 상황에 대한 예외 처리를 넣지 않는다.
- **최소 침습** — 무수정 영역(`core/config.py`, `core/gms_client.py`, `features/`, `clients/`)을
  건드리지 않는다. 기존에 죽어 있던 코드는 요청받지 않으면 지우지 않고 **말만 한다.**

### 로깅 — loguru와 stdlib 혼용을 유지한다

`pr_agent`는 **loguru**(`pr_agent/log/__init__.py`의 `get_logger()`)를 쓰고, 기존 notice 경로와
`main.py`는 **stdlib logging**을 쓴다. **통일하지 않고 그대로 둔다.**

실제로 확인한 결과 두 로거가 섞여도 문제없이 stdout으로 나간다. 형식만 다르다.

```
INFO:notice:stdlib logging 메시지
2026-08-01 07:32:53.111 | INFO     | __main__:<module>:7 - loguru 메시지
```

통일하지 않는 이유:

- `pr_agent` 전체가 `get_logger().info(..., artifact=...)` 같은 **loguru 전용 kwargs**를 쓴다.
  stdlib으로 바꾸면 `TypeError`가 나서 호출부를 전부 고쳐야 한다.
- `agent.py`가 쓰는 `contextualize()`도 loguru 전용이다.
- 오픈소스 개조본을 최소 침습으로 유지하는 편이 낫다.

**나중에 통일이 필요해지면 반대 방향이 훨씬 싸다** — loguru의 `InterceptHandler`로 stdlib
로그를 loguru로 흘려보내면 `main.py`에 10줄 추가로 끝나고 `pr_agent`는 건드리지 않는다.
지금은 출력이 stdout뿐이라 실익이 없다. 로그 수집기(Loki 등)를 붙여 파싱 규칙이 두 벌
필요해지는 시점이 판단 기준이다.

> `pr_agent/log/__init__.py`의 `setup_logger()`는 **아무도 호출하지 않는다.** 실제로 쓰이는
> 것은 `get_logger()`가 loguru 기본 logger를 돌려주는 것뿐이고, JSON 포맷·analytics 파일
> 출력 경로는 죽은 코드다.

### 알려진 미해결 항목 (판단 필요, 임의로 처리하지 않는다)

- 증분 리뷰(`-i`) 관련 코드(`parse_incremental`, `_can_run_incremental_review`, `IncrementalPR`)는
  CLI 기능이라 우리 경로에서 쓰이지 않는다. `pr_reviewer.py`의 `incremental_gate` skip도 마찬가지.
- `configuration.toml`의 `[litellm]` 블록은 **읽는 코드가 하나도 없다.** 죽은 설정.
- `algo/__init__.py`의 litellm 관련 주석 2곳(230, 238행).
- `PyGithub`는 `pr_processing`이 `RateLimitExceededException` 예외 타입만 import하기 위해
  설치된다. 단, 이 타입을 3곳(`pr_processing.py:91,190,452`)의 `except` 절에서 실제로 잡고
  있어 import 한 줄만 지울 수 없다 — except 절 3곳을 `gitlab.GitlabGetError` 등으로 교체해야
  의존성을 뺄 수 있다.
- `pr_agent/tools/progress_comment.py` — GitLab에 쓰기를 하는 도구로 보인다. 우리는 GitLab에
  쓰지 않으므로 사용처가 없을 가능성이 높다.
- `pr_agent/agent/` 디렉토리에 `agent.py` 하나뿐이다. 확장을 미리 대비한 구조가 아니라
  **원본 pr-agent의 디렉토리 구조가 남은 것**이다. `tools/`도 파일 2개뿐이라 같은 상황.
  평탄화하면 upstream 코드와 대조가 어려워지고 import 경로만 바뀌므로 **그대로 둔다.**
  결과적으로 Jenkins 분석 같은 확장이 `tools/`에 들어가면 자연스러운 위치가 되기는 한다.
- **(신규) 타임아웃된 리뷰 스레드는 즉시 죽지 않는다** — `asyncio.to_thread`는 취소해도
  스레드가 협조 없이 종료되지 않는다. worker는 다음 job으로 넘어가고 스레드는 백그라운드에서
  끝나게 둔다 (`jobs/runner.py`의 ponytail 주석 참조). 타임아웃이 빈발하면 협조적 취소 도입.
- **(신규) callback 영구 실패 시 리뷰가 재실행된다** — 결과를 저장하고도 PROCESSING으로
  남겨 lease 회수를 태우는 구조라, Spring이 장시간 죽어 있으면 같은 리뷰에 LLM을 다시
  태운다 (attempt 상한 3회로 제한됨). 단계별 재개를 하지 않기로 한 트레이드오프.

---

## 12. 이후 할 일 (다음 작업자용)

### Spring 연동 (최우선)

- [`tests/fake_spring.py`](../../tests/fake_spring.py)가 **구현 명세**다. Spring에 만들 것:
  - `POST /internal/ai-review/jobs/{jobId}/gitlab-credential` → `{"pat": "..."}`
    (검증 조건은 §7.2 — 작업 상태·workspace/project/MR 일치·headSha 유효·PAT 미만료)
  - `POST /internal/ai-review/callbacks` → 2xx (payload는 §7.3. **at-least-once**이므로
    같은 jobId 중복 수신을 멱등 처리해야 한다)
  - 둘 다 `X-Internal-Api-Key: <INTERNAL_AI_API_KEY>` 검증
- Spring → FastAPI 접수(`POST /internal/ai/jobs`)와 202까지 재시도, `PENDING_DELIVERY` 상태 머신
- FastAPI 쪽은 `.env`의 `BACKEND_BASE_URL`이 실제 Spring을 가리키게만 하면 끝
  (로컬 fake_spring 오버라이드를 빼면 된다)

### SUPERSEDED 트리거

컬럼·상태는 준비돼 있지만 전이시키는 코드가 없다. 새 headSha를 아는 주체가 Spring이므로,
Spring 연동 때 함께 설계할 것 — 예: 접수 API에서 같은 (projectId, mrIid)의 이전 PENDING을
SUPERSEDED로 바꾸거나, 별도 취소 엔드포인트를 둔다. callback의 낡은 SHA 무시는 Spring 책임(§설계서).

### 그 외

- **SSE** (`DashboardEventBus`) — Spring 쪽 선행 과제 (design.md 참조)
- **Jenkins 분석** — `jobs/runner.py`의 `_EXECUTORS`에 executor(예:
  `_run_jenkins_sync`)를 한 줄 추가하고, `command2class`에 대응 도구를 등록하면
  worker·run_job 공통 뼈대는 건드리지 않고 동작한다. target JSONB에 Jenkins 식별자
  (`jobName`/`buildNumber`)를 넘기면 executor가 알아서 해석한다 (스키마 변경 불필요).
- **배포** — `infra/`의 `ssafy-postgres`는 포트를 안 열므로 `ai` 컨테이너가 `global-net`에
  붙고 `POSTGRES_HOST`를 컨테이너명으로 바꿔야 한다 (§5)
- **result 보관 정책** — 운영에서 행이 쌓이면 정리 정책을 정한다 (§5)
- **FastAPI 전용 읽기 PAT** — 현재 PAT는 필요 권한보다 강하다 (design.md §보안)
- **완료 조건 §9의 미검증 1건** — 변경 파일 0개 MR의 실측 (Spring 연동 후 실 MR로)

---

## 13. 최종 산출 문서

구현이 끝나면 **`ai/docs/review/` 안에만** 문서를 남긴다. 이 디렉토리 밖의 문서
(`ai/docs/architecture/`, `ai/docs/adr/`, `ai/AGENTS.md`, backend·infra 문서)는 **수정하지 않는다.**

| 파일 | 상태 | 내용 |
|---|---|---|
| `README.md` | **갱신 완료** | 계획과 달라진 부분을 실제 구현에 맞게 수정. 완료 조건 체크박스를 채웠다 |
| `design.md` | **수정 안 함** | 전체 통신 설계(Spring 포함) |
| [`runbook.md`](runbook.md) | **작성 완료** | 아래 참조 |
| [`testing.md`](testing.md) | **작성 완료** | 아래 참조 |

### `runbook.md` — 복사해서 바로 실행할 수 있어야 한다

읽는 사람이 이 문서만 보고 처음부터 끝까지 돌릴 수 있어야 한다. 설명보다 **실행 가능한
명령어**가 중심이다.

- 사전 준비: `.env` 키 목록(값 없이), DB 컨테이너 기동(`backend/compose.yml`)
- 기동: `uv sync`, 서버 실행, `fake_spring` 실행 — 각각 복사 가능한 명령어로
- 동작 확인: job 투입 `curl`, 상태 조회 `curl`, 기대 출력 예시
- DB 확인: 스키마·테이블 확인 쿼리, job 상태 직접 조회 쿼리
- 종료와 정리
- **트러블슈팅**: 실제로 겪은 오류와 원인·해결 (추측이 아니라 겪은 것만)

### `testing.md` — 무엇을 어떻게 검증했는지

- **사용 라이브러리와 이유**: `pytest`, `pytest-asyncio`(async worker 테스트),
  `respx`(httpx mock — `responses`는 `requests` 전용이라 쓸 수 없다), 그 외 도입한 것
- 테스트 실행 방법 (전체 / 특정 파일 / DB가 필요한 것)
- **완료 조건 21개 ↔ 테스트 매핑** — 각 항목을 어느 테스트가 검증하는지 표로.
  자동화하지 않고 수동으로 확인한 항목은 **그렇다고 명시**하고 확인 절차를 적는다
- DB가 필요한 테스트와 그 준비 방법
- 테스트하지 못한 것과 그 이유

### README.md 갱신 시

- 계획과 다르게 구현한 부분은 **실제 구현에 맞춘다** (문서가 코드를 따라간다)
- 9장 체크박스: 통과한 것만 체크한다. 미통과·미검증은 남겨두고 이유를 적는다
- 11장 "알려진 미해결 항목": 처리한 것은 지우고, 새로 발견한 것은 추가한다
- **이후 할 일**을 절로 추가한다 — Spring 연동에 필요한 것, `SUPERSEDED` 트리거,
  SSE, Jenkins 확장 등 다음 작업자가 알아야 할 것
