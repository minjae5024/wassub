# ADR-0018: 빌드 로그 AI 분석은 사용자 동의 후 전문을 보내고 우리 DB에 보관하지 않는다

- 상태: 제안
- 결정일: 2026-08-05
- 관련: [ADR-0017](0017-jenkins-build-history-heals-stored-status.md) (빌드 이력·상세, **결정 9를 이 ADR이 대체한다**), [ADR-0014](0014-jenkins-build-status-storage.md) (빌드 상태 저장), [ADR-0016](0016-jenkins-manual-build.md) (상태코드·권한 기준), [ADR-0009](0009-sse-notification-architecture.md) (SSE), 이슈 S15P11A502-165

## 문맥

[ADR-0017](0017-jenkins-build-history-heals-stored-status.md) 결정 9는 3단 상세 응답에 **AI 요약
필드를 넣지 않기로** 했다. AI 파트가 미구현이라 항상 `null`이 되고, 쓰지 않는 값을 계약에 넣으면
빼기 어렵기 때문이었다. 그 전제가 바뀌었다 — S15P11A502-192가 FastAPI 쪽 job 처리 레일을 깔면서
`JENKINS_FAILURE_ANALYSIS` executor와 콜백 경로 분기까지 구현했다. 이제 소비 지점이 있다.

동시에 세 가지 제약이 이 결정을 좁힌다.

- **`flows/jenkins-integration.md`의 「로그 처리 원칙」** — 우리는 지금까지 로그 **본문**을 다루지
  않았다. 웹훅 이벤트에도 `logUrl`만 싣는다([ADR-0009](0009-sse-notification-architecture.md) 결정 9).
- **SaaS다.** 자동 분석은 워크스페이스 수 × 실패 빌드 수만큼 LLM 호출이 곱해진다.
- **로그에는 사람 이름과 셸 명령이 그대로 들어 있다.** 이것을 프로세스 경계 밖으로 내보내는 것은
  지금까지 하지 않았던 종류의 행위다.

`ai_review_jobs` 테이블과 상태 기계는 MR 리뷰가 이미 job type에 무관하게 일반화해 뒀다
(`job_type`·`target` jsonb·`review_result` jsonb).

## 실측 — 로그는 우리 DB에 남지 않고 AI 서비스 DB에는 남는다

같은 작업 5건을 양쪽 DB에서 나란히 조회했다(2026-08-05, 로컬).

| 테이블 | `target`에 `logSnippet` |
|---|---|
| `ai_review_jobs` (우리) | **없음** — 5건 전부 |
| `ssagy_ai_dev.ai_job` (AI 서비스) | **있음** — 전달된 2건 전부 |

우리 쪽이 비는 이유는 저장 시점과 전송 시점의 `target`을 갈랐기 때문이다. 콜백은 `target`을
덮어쓰지 않는다 — `AiReviewCallbackService.saveResult`가 `applyResult(skipReason, errorCode, result)`
만 호출한다.

AI 서비스 쪽에 남는 것은 **의도된 설계**다. `ai/jobs/worker.py`의 `_process_job`은 점유할 때마다
`job["target"]`을 DB에서 다시 읽어 실행하고, 일시 오류면 `requeue_job`으로 되돌린 뒤
`MAX_ATTEMPTS=3`까지 다시 집는다. `target`에 로그가 없으면 재시도가 분석할 것을 잃는다.
AI 파트도 같은 이유를 밝혔다.

## 실측 — 「마지막 N줄」은 원인을 놓치고, 이 팀 로그는 앵커도 못 잡는다

실사용 Jenkins(2.568.1)의 실패 빌드 7건을 읽기 전용으로 분석했다.

| job | # | 원문 | 줄 수 | 원인 표지가 끝에서 | 마지막 50줄에 원인이? |
|---|---|---|---|---|---|
| `infra-test` | 25 | 1.5 KB | 19 | 8줄 | 예 |
| `project-ai-cd` | 1 | 3.1 KB | 46 | 1줄 | 예 |
| **`project-be-cd`** | **158** | **28.5 KB** | **543** | **158줄** | **아니오** |
| **`project-fe-cd`** | **142** | **25.6 KB** | **492** | **113줄** | **아니오** |
| `project-infra` | 10 | 2.4 KB | 35 | 1줄 | 예 |
| `project-infra` | 8 | 5.2 KB | 90 | 10줄 | 예 |

**7건 중 2건에서 마지막 50줄에 원인이 없었고, 그 둘이 실제 배포 파이프라인이다.** 꼬리에는
`ERROR: script returned exit code 15`와 `Finished: FAILURE`만 있다.

그래서 에러 앵커(원인 문구) 기준 추출을 만들었는데, **로컬 probe 로그에서 그 방식이 실패했다.**
`pipe-probe #8`의 유일한 에러 표지가 `ERROR: 의도적 실패 — …`와 `Finished: FAILURE`인데,
둘 다 **결론만 알려주므로 의도적으로 앵커에서 제외**한 문구다(포함시키면 원인이 100줄 위에 있는
`*-cd`에서 정확히 실패한다). 앵커 방식이면 이 빌드는 꼬리 60줄로 떨어져 원인이 안 담긴다.

**전문을 보내면 두 경우 모두 해결된다.** 실제 왕복에서 AI는 `FAIL=true`와 한국어 `ERROR:` 문구를
정확히 인용했다(아래 실측).

## 실측 — 콘솔 로그는 받아보기 전에 크기를 알 수 없다

`GET {buildPath}consoleText` → `200 text/plain;charset=utf-8`. **`Content-Length`가 없고
`Transfer-Encoding: chunked`다**(2.541.3·2.568.1 양쪽). 그래서 읽으면서 상한을 걸어야 한다.

같은 빌드에서 우리가 3단에 주는 `logUrl`(`…/console`)은 HTML 111 KB, `consoleText`는 평문 365 B였다 —
끝 세그먼트만 바꾸면 된다. `consoleText`는 **ANSI escape와 콘솔 노트(`ha:////`)를 이미 제거해서
준다**(양쪽 0줄). `logText/progressiveText`는 꼬리만 받을 수 있지만 그 잡음이 섞여 온다.

## 실측 — 콜백 경로는 두 곳에 등록해야 열린다

`POST /internal/jenkins-analysis/callbacks`를 세 가지로 호출했다.

| 요청 | 응답 |
|---|---|
| 올바른 `X-Internal-Api-Key` | **200** |
| 틀린 키 | **401** (`Internal API key mismatch` 로그) |
| 키 헤더 없음 | **401** |

이 조합은 `InternalApiKeyFilter`(키 검증)와 `SecurityConfig`(JWT 필터 통과) **둘 다** 등록됐을 때만
나온다. 필터 등록이 빠지면 틀린 키가 200을 받고, `SecurityConfig` 등록이 빠지면 올바른 키도 401이다.

헤더 이름은 **양방향 모두 `X-Internal-Api-Key`이고 값만 다르다**(Spring→AI는 `INTERNAL_API_KEY`,
AI→Spring은 `app.internal-api-key` = `INTERNAL_AI_API_KEY`).

## 실측 — AI worker는 job type과 무관하게 GitLab PAT를 요구한다

`ai/jobs/worker.py`의 `_process_job`은 분기 없이 `fetch_credential`을 부른다. Jenkins executor
(`runner.py`의 `_run_jenkins_sync`)는 **그 PAT를 쓰지 않는다.**

| 워크스페이스 상태 | credential 응답 | 결과 |
|---|---|---|
| GitLab 미연동 | **409** (`GITLAB_NOT_CONNECTED`) ×3 | `requeue` ×3 → `attempt=4 > MAX_ATTEMPTS` → **FAILED**, `error_code=UNKNOWN`. 분석이 시작되지 않는다 |
| GitLab 연동 | **200** | 분석 진행 |

409는 401/403이 아니라 `CredentialDenied` 경로를 타지 않는다. 그래서 즉시 실패가 아니라
재시도 3회를 태운 뒤 `UNKNOWN`으로 죽는다.

## 실측 — 왕복 (실제 LLM 포함)

```
POST /internal/ai/jobs                                       → 202 Accepted
POST /internal/ai-review/jobs/{jobId}/gitlab-credential       → 200
SSAFY GMS LLM (Model: gpt-5.4-mini)  system_len=321 user_len=423
POST https://gms.ssafy.io/.../chat/completions                → 200 OK (약 2.3초)
POST /internal/jenkins-analysis/callbacks                     → 200
→ ai_review_jobs.status = COMPLETED
```

같은 콜백을 재전송하면 200이지만 `중복 callback을 무시합니다` 로그가 남고 **SSE는 1회만** 나갔다.
`result` 스키마는 `{markdown, data:{summary, failing_file, root_cause, suggested_fix}}`이며
**`data`의 키는 snake_case다** — `ai/features/jenkins_analysis.py`의 반환에서 worker가 `markdown`·
`data`만 뽑아 저장한다. 모델은 `handler.chat()`의 기본값 `gpt-5.4-mini`로 하드코딩돼 있다.

## 결정

1. **사용자가 버튼을 누른 빌드만 분석한다.** 웹훅 수신이나 이력 조회가 자동으로 분석을 걸지 않는다.
   대상은 **실패·불안정 빌드뿐**이고, 그 외에는 서버가 400으로 막는다
   (`JenkinsApiException.buildNotFailed`).

2. **전송 전에 보낼 본문을 그대로 보여주고 동의를 받는다.** 엔드포인트를 두 개로 나눈다 —
   `GET .../log-snippet`은 **아무것도 전송하지 않고** 보여주기만 하고,
   `POST .../analysis`가 실제로 보낸다. 두 경로가 **같은 규칙으로 같은 본문**을 만든다.

3. **콘솔 로그 전문을 보낸다.** `[Pipeline]` 골격 제거나 줄 절단 같은 가공을 하지 않는다 —
   AI 파트가 전문을 받아 자기들이 처리한다. **상한은 둔다**: 읽기 1 MiB(우리 서버의 메모리·시간
   보호), 전송 128 KiB(프롬프트 크기 보호). **전송 상한을 넘을 때만** 에러 앵커 기준 추출로
   좁히고, 앵커도 못 찾으면 꼬리 60줄로 떨어진다. 어느 방식인지를 응답의 `mode`
   (`FULL`/`ANCHORED`/`TAIL`/`EMPTY`)로 알려 화면이 사용자에게 표시한다.

4. **로그를 우리 DB에 저장하지 않는다.** 저장용 `target`에는 식별자와 메타데이터만 넣고
   **전송 요청 사본에만** `logSnippet`을 싣는다. **AI 서비스 DB에는 남는 것을 받아들인다** —
   재시도를 위한 그쪽의 의도된 설계다.

5. **`ai_review_jobs`와 상태 기계를 재사용하되 진입점을 따로 만든다.**
   `AiReviewDispatchService`는 `JOB_TYPE_MR_REVIEW`가 박혀 있고 시그니처가 MR을 전제하므로
   거기에 분기를 넣지 않는다. `AiReviewCallbackService.saveResult`/`isSettled`는 그대로 쓴다.
   조회는 **`ai/buildlog/repository/`에 리포지토리를 따로 두고** `AiReviewJobRepository`에는
   손대지 않는다 — 같은 엔티티에 리포지토리가 둘이어도 Spring Data는 허용한다.

   **패키지는 작업자 경계로 가른다.** `integration/jenkins/`에는 Jenkins REST 호출과 로그
   처리(`JenkinsClient.fetchConsoleText`·`JenkinsLogExtractor`·사용자 진입점)를 두고,
   `ai/buildlog/`에는 AI 파트와의 계약(job type 문자열·`target` 필드 이름·상태 기계·콜백 수신·
   결과 DTO)을 둔다. `architecture/overview.md`가 AI 기능을 `ai/{기능}/`로 예정했고,
   `ai/review/`(MR 리뷰)가 그 규칙을 따랐다.

6. **콜백 경로를 MR 리뷰와 나눈다**(`/internal/jenkins-analysis/callbacks`). 후처리가 다르고
   AI 파트가 `job_type`으로 경로를 갈라 보낸다. **`InternalApiKeyFilter`와 `SecurityConfig`
   두 곳에 등록해야 열린다** — 하나만 하면 인증이 뚫리거나 401이 된다.
   등록 자체는 S15P11A502-192가 develop에 먼저 넣었다(`CALLBACK_PATH` 정규식에
   `(ai-review|jenkins-analysis)` 교체). 이 브랜치는 그것을 그대로 쓴다.

7. **결과를 저장한 뒤 곧바로 `COMPLETED`로 올린다.** `isSettled`가 걸러내는 집합은
   `COMPLETED`·`SKIPPED`·`FAILED`이고 `RESULT_RECEIVED`는 들어 있지 않다. 거기서 멈추면 우리 2xx가
   유실됐을 때 FastAPI의 재시도(5회)가 전부 통과해 SSE가 중복 발행된다. `markCompleted(null)`을
   쓴다 — `gitlab_note_id`는 nullable이고 Jenkins에는 note가 없다.

8. **후처리는 SSE 발행과 3단 상세 응답 노출 둘뿐이다.** `jenkins.analysis.completed`에
   **분석 본문을 싣지 않는다** — 식별자만 주고 상세 조회로 읽게 한다
   ([ADR-0009](0009-sse-notification-architecture.md) 결정 9와 같은 기준). Mattermost 알림은 하지
   않는다 — 팀이 `infra/notifier.groovy`로 자체 알림을 돌리고 있어 중복이고, 로그 요약을 알림
   경로로 흘리는 것은 결정 4의 방향과 어긋난다.

9. **3단 상세 응답에 `aiAnalysis`를 넣는다.** [ADR-0017](0017-jenkins-build-history-heals-stored-status.md)
   결정 9를 **대체한다.** 상태와 결과를 함께 담는다 — 새로고침하면 SSE 이력이 없어 "분석 중"과
   "아직 안 눌렀다"를 구분할 수 없다. **아무도 요청하지 않은 빌드에서는 필드 자체가 `null`이다.**

10. **`target`의 `triggerUser` 자리에 커밋 작성자를 보낸다.** Jenkins REST는 유발자를 주지 않는다
    ([ADR-0017](0017-jenkins-build-history-heals-stored-status.md) 실측). 이름과 값이 어긋나므로
    필드명 변경을 AI 파트에 제안했다. 선택 필드이므로 값이 없으면 키를 넣지 않는다.

11. **중복 분석은 조회로 막는다.** `ai_review_jobs`에 유니크 제약을 추가하지 않는다 — MR 리뷰와
    공유하는 표라 제약을 더하는 편이 침습이 크다. `PENDING_DELIVERY`·`SUBMITTED`·`RESULT_RECEIVED`·
    `COMPLETED`면 기존 작업을 그대로 돌려주고, **`FAILED`·`SKIPPED`면 새 작업을 허용한다.**

12. **디스패치를 동기로 두고 `@Async`로 빼지 않는다.** MR 리뷰의 디스패치는 GitLab 웹훅 수신
    스레드에서 불려 비동기가 필수지만, 이쪽은 사용자가 버튼을 누른 요청이다. 동기면 전달 실패를
    그 자리에서 알릴 수 있고, FastAPI는 접수만 하고 즉시 202를 준다.

13. **빌드 → 분석 작업 조회는 `target` jsonb를 보는 native 질의로 한다.**
    `BuildLogAnalysisJobRepository.findLatestByJobNameAndBuildNumber`. 식별자가 jsonb 안에 있어
    JPQL로는 볼 수 없다.

## 검토한 대안들

### 에러 앵커 기준 60줄만 보낸다 (결정 3의 대안)

- 장점: 전송량이 3~5 KB로 작다. 시크릿 노출 면적이 좁다.
- 단점: **원인을 우리 판단으로 버릴 수 있다.** 앵커 목록이 이 팀의 실패 유형을 다 덮지 못하면
  꼬리로 떨어진다 — 실제로 로컬 probe 로그가 그랬다.
- 기각 사유: AI 파트가 전문을 요청했고, 실측에서 앵커 방식이 실패하는 로그가 나왔다.
  추출기는 **상한 초과 시 폴백으로만** 남긴다.

### 로그를 `target`에 싣지 않고 AI가 따로 받아간다 (pull, 결정 4의 대안)

- 장점: AI 서비스 DB에 로그가 남지 않는다. MR 리뷰의 GitLab PAT가 이미 이 방식이다
  (`POST /internal/ai-review/jobs/{jobId}/gitlab-credential`).
- 단점: 남의 컴포넌트를 바꿔야 하고, **재시도할 때 우리 서버가 떠 있어야** 분석을 다시 할 수 있다.
- 기각 사유: AI 파트가 `target` 보관을 재시도 설계로 명시했고 코드가 그와 일치한다
  (`_process_job`이 매 점유마다 `target`을 다시 읽는다). 그쪽 컴포넌트의 정당한 이유다.

### 실패 빌드를 자동으로 분석한다 (결정 1의 대안)

- 장점: 사용자가 아무것도 누르지 않아도 원인이 준비된다.
- 단점: SaaS라 워크스페이스 수 × 실패 빌드 수만큼 LLM 비용이 곱해진다. **로그가 사용자 동의 없이
  프로세스 경계를 넘는다.**
- 기각 사유: [ADR-0017](0017-jenkins-build-history-heals-stored-status.md)이 같은 성격의 판단을 이미
  했고(호버는 사용자 의도라 빈도가 낮다), 결정 2와 일관되지 않는다.

### `RESULT_RECEIVED`에서 멈춘다 (결정 7의 대안)

- 장점: `COMPLETED`가 "note를 썼다"는 MR 쪽 의미를 유지한다.
- 단점: `isSettled`가 걸러주지 않아 **재전송마다 SSE가 다시 나간다.**
- 기각 사유: 중복 알림이 사용자에게 보이는 결함이고, `SETTLED` 집합을 바꾸면 MR 리뷰의 중복 판정에
  영향이 간다.

### 빌드 → 작업 매핑용 표를 새로 만든다 (결정 13의 대안)

- 장점: DB 종속 SQL이 없어 H2에서도 테스트할 수 있다.
- 단점: 같은 식별자를 두 곳에 저장하게 되고, 엔티티·리포지토리·ERD가 늘어난다.
- 기각 사유: 조회 한 곳을 위해 표를 만드는 것이 native 질의 한 개보다 침습이 크다.

### 전부 `integration/jenkins/`에 둔다 (결정 5의 대안)

- 장점: 사용자 진입점과 서비스가 한 도메인에 모인다. `JenkinsClient`·`JenkinsJobPath`·
  `JenkinsApiException`·`JenkinsConnection` 의존이 자연스럽다.
- 단점: `architecture/overview.md`가 AI 기능을 `ai/{기능}/`로 예정했고 `ai/review/`가 그 규칙을
  따랐는데 혼자 어긋난다. 그리고 `integration/jenkins → ai/review` 의존이 생겨
  기존 `ai/review → integration/gitlab`과 방향이 엇갈린다.
- 기각 사유: 문서가 명시한 자리가 있고, 작업자 경계(Jenkins 담당 / AI 담당)와도 맞지 않는다.
  대신 **로그·REST는 `integration/jenkins/`에 남겨** 두 도메인의 책임을 갈랐다.

## 이유

**결정 2~4가 한 덩어리다.** 로그 본문을 외부로 보내는 것은 우리가 지금까지 하지 않았던 행위이고,
그것을 안전하게 만드는 방법은 두 가지뿐이다 — 우리가 알아서 지우거나, 사용자가 보고 판단하게 하는
것. **우리가 지우는 쪽은 검증할 수 없다.** 실측 시크릿 스캔에서 Bearer 토큰·`KEY=` 대입·PAT 형태는
0건이었지만 60자 이상 base64가 7건 중 5건에 있었고 그 값을 확인하지 않았다. 지운다고 선언하면
지워지지 않은 것에 대한 책임이 우리에게 온다. **보여주고 동의받는 쪽은 검증이 필요 없다.**

그 선택이 결정 3을 가능하게 한다. 전문을 보내도 되는 이유는 사용자가 그 전문을 보고 눌렀기
때문이다. 반대로 결정 3이 결정 2를 무겁게 만든다 — 동의 화면이 15줄이 아니라 수백 줄을 보여줘야
한다. 그 비용을 받아들인다.

**결정 4의 비대칭(우리 DB에는 없고 AI DB에는 있다)을 숨기지 않는다.** 「로그 처리 원칙」이 말하는
"DB"의 범위를 문서에서 분명히 하는 것이 원칙을 조용히 어기는 것보다 낫다. 그 로그는 이미
Jenkins에서 팀원 누구나 볼 수 있고, AI 서비스는 같은 팀·같은 인프라다.

## 결과

- **AI 서비스 DB(`ai_job.target`)에 로그가 무기한 남는다.** `DELETE`가 없다. 재시도는 분 단위인데
  보관은 무기한이므로 재시도 근거가 무기한 보관까지 정당화하지는 않는다 → `decisions-later.md`.
- **Jenkins 로그 분석이 GitLab 연동 여부에 묶인다.** AI worker가 job type과 무관하게 PAT를 요구하기
  때문이다. 미연동 워크스페이스에서는 `FAILED`/`UNKNOWN`으로 끝난다. 성공 경로에서도 쓰지 않는
  GitLab PAT가 프로세스 경계를 넘는다.
- **동의 화면이 수백 줄을 보여줘야 한다.** 스크롤 영역이 필요하고, 실측 최대는 543줄이다.
- **전문 전송으로 시크릿 노출 면적이 넓어졌다.** 60줄만 보낼 때는 대부분 빠졌던 긴 base64가 전부
  나간다. 사용자의 눈이 유일한 안전판이다.
- **코드베이스 최초의 native 질의가 들어왔다.** `->>`가 PostgreSQL 연산자라 **H2에서 실행되지
  않는다** — 이 메서드를 쓰는 서비스 테스트는 리포지토리를 mock한다. native 질의는 기동 시
  검증되지 않아 컨텍스트 로딩에는 영향이 없다.
- **`ai_review_jobs` 한 표에 리포지토리가 둘이 붙는다.** MR 리뷰의 `AiReviewJobRepository`와
  빌드 로그의 `BuildLogAnalysisJobRepository`다. 남의 파일을 건드리지 않는 대가로 같은 표를
  두 인터페이스가 가리키게 됐다.
- **`ai_review_jobs`가 두 도메인의 작업을 담는다.** `gitlab_note_id`는 Jenkins 작업에서 항상 비고,
  `AiReviewJob.projectId()`·`mrIid()`·`headSha()`는 Jenkins `target`에서 부르면 실패한다.
- **기능 하나가 두 패키지로 갈린다.** 로그·REST는 `integration/jenkins/`, AI 계약은
  `ai/buildlog/`다. `integration/jenkins → ai/buildlog` 방향 의존이 생긴다(그 역방향은 없다).
- 3단 상세 조회가 DB를 한 번 더 읽는다. Jenkins 왕복은 늘지 않는다.

## 후속 결정

- `ai_job` 보관 기간(TTL) — MR 리뷰도 같은 표를 쓰므로 우리만의 문제가 아니다. → `decisions-later.md`
- AI worker의 credential 조회를 job type별로 건너뛸지 — 192에 요청했다. → `decisions-later.md`
- `target.triggerUser` 필드명을 `commitAuthor`로 바꿀지 — 192에 제안했다. → `decisions-later.md`
- 전송 상한 128 KiB의 적정값 — 실측 최대(28.5 KB)의 4.5배로 잡았을 뿐 실사용 분포를 다 본 것은
  아니다. → `decisions-later.md`
