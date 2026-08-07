# MR 리뷰 AI — 테스트 문서

## 1. 사용 라이브러리와 이유

| 라이브러리 | 이유 |
|---|---|
| `pytest` | 저장소 기존 테스트가 이미 pytest다 |
| `pytest-asyncio` (`asyncio_mode = "auto"`) | worker·store·runner가 전부 async 함수라 async 테스트가 필요하다. auto 모드라 데코레이터 없이 `async def test_*`면 된다 |
| `respx` | `spring_client`가 httpx를 쓴다. `responses`는 requests 전용이라 httpx 호출을 가로채지 못한다 (README §8b) |

새 프레임워크는 도입하지 않았다. mock 대상은 외부 경계(spring_client, runner)뿐이고
DB·store는 실물 PostgreSQL로 검증한다.

## 2. 실행 방법

```bash
uv run pytest -q                              # 전체 (52개)
uv run pytest tests/test_store.py -q          # DB 점유 경합
uv run pytest tests/test_worker.py -q         # worker 상태 전이 (DB 필요)
uv run pytest tests/test_runner_isolation.py -q  # PAT 격리·병렬성 (DB 불필요)
```

### DB가 필요한 테스트와 준비

`test_store.py`, `test_worker.py`, `test_router.py`는 실제 PostgreSQL이 필요하다 —
`FOR UPDATE SKIP LOCKED`는 PostgreSQL 전용이라 SQLite로는 점유 경합을 검증할 수 없다.

```bash
docker compose -f ../backend/compose.yml up -d sixmen-postgres
```

만 해두면 된다. 테스트가 **별도 스키마 `ssagy_ai_test`** 를 스스로 만들고 매 테스트 전에
TRUNCATE하므로 dev 데이터(`ssagy_ai_dev`)와 섞이지 않는다.

## 3. 완료 조건 21개 ↔ 검증 매핑

"자동"은 pytest, "수동"은 실행·관측으로 확인한 것이다. 수동 항목의 재현 명령은
[runbook.md](runbook.md)와 아래 §4에 있다.

### 기능

| # | 완료 조건 | 검증 | 방식 |
|---|---|---|---|
| 1 | 같은 jobId 20회 POST → 행 1개, 전부 202 | `test_router.py::test_same_job_id_20_times_returns_202_and_one_row` | 자동 |
| 2 | job 투입 → 실제 리뷰 결과가 fake_spring 도착 | E2E: 실 MR(1373907!94) 리뷰 마크다운 4,744자가 callback으로 도착 | 수동 ✅ |
| 3 | GET으로 상태 전이 확인 | E2E에서 PENDING→PROCESSING→DONE 관측 + `test_router.py::test_get_status_reflects_job` | 수동+자동 ✅ |
| 4 | 파일 없는 MR → DONE + skip_reason + 빈 markdown | worker 계약은 `test_worker.py::test_skipped_becomes_done_with_empty_markdown`로 자동 검증. **단, pr_reviewer의 `no_files` 분기 자체는 미검증** — 변경 파일 0개인 실 MR을 확보할 수 없었다 (MR 생성은 GitLab 쓰기라 하지 않음) | 부분 ⚠️ |

### 동시성

| # | 완료 조건 | 검증 | 방식 |
|---|---|---|---|
| 5 | job 5건 → 정확히 1회 처리, 동시 최대 2 | E2E: 5건 투입, 3초 간격 폴링으로 PROCESSING ≤ 2 확인, 전부 attempt=1·callback 1회 (+ `test_store.py::test_five_jobs_claimed_exactly_once`) | 수동+자동 ✅ |
| 6 | 서로 다른 PAT 2건 동시 → 격리 | `test_runner_isolation.py::test_two_threads_do_not_mix_pats`, `::test_global_settings_have_no_pat` — PAT가 함수 인자로만 흐르므로 전역 상태에 결코 들어가지 않는다. 스레드 2개에 다른 PAT를 넘기고 각자 자기 PAT만 기록하는지 확인. 실 PAT은 1개뿐이라 라이브 검증은 불가, 격리 메커니즘 자체를 자동 검증 | 자동 |
| 7 | job 없을 때 /health 즉시 | idle 상태 5회 측정: 1.3~4.5ms | 수동 ✅ |
| 8 | 리뷰 중 /health·POST 즉시 | 리뷰 진행 중 /health 10회 1.2~2.5ms, POST 202 15ms | 수동 ✅ |
| 9 | 2건 병렬 (1건의 2배가 아님) | 1건 77초 / 동시 2건 ~85초 / 5건 186초(직렬이면 ~385초) (+ `test_runner_isolation.py::test_run_job_runs_parallel_and_keeps_loop_alive`) | 수동+자동 ✅ |
| 10 | 처리 중 트랜잭션 미보유 | 5건 처리 내내 3초 간격으로 `pg_stat_activity`의 `idle in transaction` = 0 | 수동 ✅ |

### 장애

| # | 완료 조건 | 검증 | 방식 |
|---|---|---|---|
| 11 | PROCESSING 중 kill → lease 만료분 회수 | E2E: `kill -9` → PROCESSING 잔존 확인 → lease 수동 만료 → 재기동 → attempt+1로 회수, DONE + callback (`test_store.py::test_expired_lease_is_reclaimed`도 커버) | 수동+자동 ✅ |
| 12 | graceful shutdown → 진행 중 job PENDING 복귀 | E2E: SIGTERM 중 PROCESSING이던 job이 PENDING·lease NULL로 복귀, 재기동 후 완료 | 수동 ✅ |
| 13 | callback 500 → 재시도 후 DONE | `test_spring_client.py::test_callback_retries_500_then_succeeds` + `test_worker.py::test_reviewed_becomes_done_...` (실패 지속 시: `test_callback_gives_up_after_max_retries`, `test_worker.py::test_callback_failure_keeps_processing_for_reclaim`) | 자동 |
| 14 | credential 403 → 재시도 없이 FAILED + CREDENTIAL_DENIED | `test_spring_client.py::test_fetch_credential_403_...`, `test_worker.py::test_credential_denied_fails_without_retry` | 자동 |
| 15 | GitLab 5xx → attempt 증가 재시도, 상한 초과 FAILED | `test_error_classification.py::test_gitlab_5xx_is_retryable` + `test_worker.py::test_retryable_failure_requeues_without_callback`, `::test_attempt_over_cap_becomes_failed` | 자동 |
| 16 | job이 worker를 무한정 점유하지 않음 (5분 타임아웃) | `test_runner_isolation.py::test_run_job_times_out_with_llm_timeout_code` | 자동 |

### 보안

| # | 완료 조건 | 검증 | 방식 |
|---|---|---|---|
| 17 | 리뷰 후 DB·로그에 PAT 없음 | 리뷰 10건 처리 후 `pg_dump --schema=ssagy_ai_dev \| grep <PAT>` = 0건, 서버·fake_spring 로그 grep = 0건 | 수동 ✅ |
| 18 | PENDING job에 PAT 미결부 | 접수 스키마(`jobs/schemas.py`)에 PAT 필드 없음 + #17의 DB grep. PAT는 점유 후 credential API로만 취득하고 `del pat`으로 폐기 (`jobs/worker.py`) | 수동 ✅ |
| 19 | X-Internal-Api-Key 오류 → 401 | `test_router.py::test_wrong_internal_api_key_returns_401` + 라이브 curl 401 | 자동+수동 ✅ |
| 20 | 오류 응답·로그에 예외 원문/자격증명 없음 | HTTP 응답·callback에는 정규화 코드(`error_code` 고정 집합)만 나간다 (`test_worker.py::test_permanent_failure_...`). 자격증명은 #17 grep으로 부재 확인. **해석**: README §6이 "상세는 로그에만 남긴다"고 하므로 내부 로그의 예외 원문은 허용, 자격증명은 로그에서도 금지로 본다 | 자동+수동 ✅ |
| 21 | GitLab 쓰기 없음 (note·label) | 리뷰 10건 후 GitLab API로 확인: 당일 생성 note 0건, 라벨 0개 (`publish_output=false` + run()에서 게시 경로 제거) | 수동 ✅ |

## 4. 수동 확인 절차 (재현용)

- **#2, #3 (E2E)**: runbook §2~3 그대로.
- **#5, #10 (동시성)**: 3.1의 curl을 jobId만 바꿔 5회 → 3초 간격으로
  `SELECT count(*) ... WHERE status='PROCESSING'`과 `SELECT count(*) FROM pg_stat_activity WHERE state='idle in transaction'` 폴링.
- **#7, #8 (응답성)**: `curl -o /dev/null -w "%{time_total}" localhost:8000/health` 을 리뷰 전/중에 반복.
- **#11 (lease 회수)**: job 투입 → PROCESSING 확인 → `kill -9` → `UPDATE ... SET lease_until = now() - interval '1 second'` → 재기동 → attempt 증가·DONE 확인.
- **#12 (graceful)**: job 투입 → PROCESSING 확인 → SIGTERM(`kill`) → DB에서 `PENDING`/`lease_until IS NULL` 확인.
- **#17 (PAT grep)**:
  ```bash
  source .env
  docker exec sixmen-postgres pg_dump -U ssafy -d ssafydb --schema=ssagy_ai_dev | grep -c "$DEV_GITLAB_PAT"
  ```
- **#21 (GitLab 쓰기 없음)**: `GET /projects/{id}/merge_requests/{iid}/notes?sort=desc`로 최근 note 생성 시각 확인 + MR `labels` 배열 확인.

## 5. 테스트하지 못한 것과 이유

1. **변경 파일 0개 MR의 실측 (#4)** — 그런 MR을 만들려면 GitLab에 쓰기를 해야 해서 만들지
   않았다. `pr_reviewer.run()`의 `no_files` 분기는 코드 리딩으로만 확인했고, 그 아래 계층
   (worker의 skipped 처리)은 자동 테스트가 있다. Spring 연동 후 실 MR로 확인할 것.
2. **서로 다른 실 PAT 2개의 동시 처리 (#6)** — dev PAT가 1개뿐이다. 단, PAT가 이제
   함수 인자로만 흐르므로(전역 상태에 결코 들어가지 않음) 격리는 구조적으로 보장된다.
   가짜 PAT 2개로 스레드별 인자 전달이 섞이지 않음을 자동 검증했다.
3. **`empty_prediction` skip 경로** — LLM이 빈 응답을 주는 상황을 강제할 방법이 없다.
   분기 코드는 `no_files`와 같은 패턴이다.
4. **CONTEXT_TOO_LONG 실측** — 26개 파일 MR도 gpt-5-nano가 fallback 없이 소화했다
   (nano의 컨텍스트가 우려보다 컸다). 분류기는 단위 테스트로 검증했다
   (`test_error_classification.py::test_context_too_long`).
5. **lease 10분 자연 만료** — 테스트에서는 `UPDATE`로 앞당겼다. 만료 판정 로직 자체는
   `test_store.py::test_expired_lease_is_reclaimed`가 `lease_seconds=-1`로 검증한다.
