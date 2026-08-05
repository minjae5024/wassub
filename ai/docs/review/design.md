# Spring–FastAPI AI 작업 통신 설계

> 📌 **이 문서의 위치**
>
> **FastAPI(`ai/`) 구현은 [README.md](README.md)를 따른다.** 이 설계서는 Spring 쪽까지
> 포함한 목표 그림이고, README는 그중 현재 FastAPI 범위에 맞게 좁히고 조정한 결과다.
> 두 문서가 충돌하면 **README.md가 우선**이며, 주요 차이는 README의
> "설계서와 달라지는 점" 절에 정리돼 있다.
>
> 이번 범위에서 **구현하지 않는** 것: Spring 코드 전체, SSE(`DashboardEventBus`),
> GitLab note 작성, AI 리뷰 조회 API, Jenkins 분석.

## 목표

GitLab Merge Request webhook으로 시작한 AI 코드 리뷰를 유실 없이 처리하고, 결과를 GitLab
MR과 SSAGY 대시보드 양쪽에 반영한다.

Spring은 webhook 검증, 작업 조율, GitLab 쓰기, SSE 알림을 담당한다. FastAPI는 GitLab
조회, 코드 전처리, AI 작업을 담당한다. 두 서비스는 같은 PostgreSQL 인스턴스를 사용할 수
있지만 schema와 DB 사용자를 분리하고 상대 서비스의 테이블을 직접 읽지 않는다.

## 범위

### 포함

- GitLab MR webhook의 AI 리뷰 대상 분기
- Spring과 FastAPI 사이의 영속 작업 전달
- FastAPI 단일 프로세스 안의 비동기 worker 2개
- FastAPI worker의 GitLab PAT 일시 사용
- GitLab 원본 파일 조회와 Python 전처리
- FastAPI 결과 callback
- Spring의 GitLab MR note 작성
- AI 리뷰 조회 API와 SSE 재조회 알림
- webhook, 작업, callback, GitLab note의 멱등성
- 새 MR commit에 의한 기존 작업 무효화
- 사람과 AI가 작성한 Note Hook 구분

### 명시적 비범위

- FastAPI 전용 읽기 PAT 발급과 수명주기
- Kafka, RabbitMQ, Celery, Redis 작업 queue
- PostgreSQL `LISTEN/NOTIFY`
- FastAPI API 프로세스와 worker 프로세스 분리
- GitLab 인라인 discussion 작성
- Jenkins webhook payload와 에러 로그 전달 형식
- Jenkins AI 분석 prompt와 결과 계약

Jenkins 연동은 내부 `jobType` 분기 확장 지점만 둔다. 세부 payload와 로그 보관 정책은 별도
설계에서 확정한다.

## 핵심 결정

| 관심사 | 결정 |
|---|---|
| GitLab PAT 소유 | Spring만 암호화 보관 |
| FastAPI의 PAT 사용 | worker가 작업 시점에 Spring 내부 API로 조회하고 메모리에서만 사용 |
| 작업 전달 | 양쪽 PostgreSQL 작업 상태 + HTTP `202 Accepted` |
| FastAPI 실행 | Uvicorn process 1개 + 내부 async worker 2개 |
| 작업 획득 | 1초 DB polling + `FOR UPDATE SKIP LOCKED` |
| AI 결과 영속화 | FastAPI 결과 저장 후 callback, Spring도 callback 결과 저장 |
| GitLab 리뷰 | Spring이 Notes API 호출 |
| 대시보드 리뷰 | Spring AI 리뷰 조회 API 제공 |
| SSE 역할 | 전체 결과가 아닌 프론트 REST 재조회 트리거 |
| 전달 보장 | at-least-once + 단계별 멱등성 |

## 컴포넌트 책임

### Spring

- GitLab·Jenkins webhook secret 검증
- webhook payload의 routing 필드 파싱
- webhook delivery 중복 제거
- MR 상태와 SHA에 따른 AI 작업 생성·무효화
- FastAPI 작업 접수 요청과 재시도
- 유효한 AI 작업에 대한 GitLab PAT 제공
- FastAPI callback 결과 영속화
- GitLab MR note 작성과 재시도
- AI 리뷰 조회 API 제공
- `DashboardEventBus`를 통한 SSE 이벤트 발행
  (⚠️ 이 컴포넌트는 **아직 구현돼 있지 않다.** ADR-0009는 `제안` 상태이고 Java 소스에
  `DashboardEventBus`·`SseEmitterRegistry`·`WorkspaceEvent`가 존재하지 않는다.
  SSE는 별도 선행 과제다)

Spring은 GitLab diff, 원본 파일, hunk를 조립하거나 코드 전처리를 수행하지 않는다.

### FastAPI

- Spring이 분류한 내부 AI 작업 접수
- 접수 작업과 상태 영속화
- DB worker를 통한 작업 점유
- Spring에서 PAT를 받아 GitLab 조회
- diff 조립, hunk 분해, 줄 번호 삽입, 파일 제한과 압축
- 전처리 입력과 AI 결과 영속화
- AI 작업 실행
- Spring callback과 재시도

FastAPI는 GitLab 쓰기 API를 호출하지 않고 PAT를 DB에 저장하지 않는다.

## 전체 시퀀스

```mermaid
sequenceDiagram
    participant GL as GitLab
    participant S as Spring
    participant SP as Spring Processor
    participant F as FastAPI API
    participant W as FastAPI Worker
    participant B as Browser

    GL->>S: Merge Request Hook
    S->>S: secret 검증, 분기, delivery 중복 제거
    S->>S: Spring 작업 PENDING_DELIVERY 저장
    S-->>GL: 204 No Content

    SP->>F: POST AI 작업 메타데이터
    F->>F: FastAPI 작업 PENDING 저장
    F-->>SP: 202 Accepted
    SP->>SP: Spring 작업 SUBMITTED

    W->>W: PENDING 작업 점유
    W->>S: jobId로 GitLab credential 요청
    S->>S: 작업 상태, projectId, headSha, PAT 만료 검증
    S-->>W: GitLab PAT
    W->>GL: MR, diff, 원본 파일 조회
    GL-->>W: GitLab 데이터
    W->>W: Python 전처리와 입력 영속화
    W->>W: PAT 메모리 폐기
    W->>W: AI 리뷰와 결과 영속화

    W->>S: AI 결과 callback
    S->>S: 결과 저장
    S-->>W: 202 Accepted
    W->>W: callback 완료

    SP->>GL: MR note 작성
    GL-->>SP: noteId
    SP->>SP: COMPLETED와 noteId 저장
    SP->>B: ai.review.completed SSE
    B->>S: AI 리뷰 REST 재조회
    S-->>B: 저장된 AI 리뷰 결과
```

## Spring에서 FastAPI로 작업 전달

### 전달 계약

Spring은 GitLab webhook 원문이나 PAT를 FastAPI 작업 접수 요청에 포함하지 않는다. FastAPI가
작업을 식별하고 이후 credential을 요청할 수 있는 최소 메타데이터만 전달한다.

```http
POST /internal/ai/jobs
X-Internal-Api-Key: <INTERNAL_API_KEY>
Content-Type: application/json
```

> 인증은 방향별 service token 대신 기존 `X-Internal-Api-Key` 헤더 체계를 재사용한다
> (`ai/core/security.py`에 이미 구현·문서화된 관례). `Authorization: Bearer`를 쓰면 Spring의
> `JwtAuthenticationFilter`가 JWT로 파싱하려다 실패하는 문제도 함께 피한다.

```json
{
  "jobId": "0198f7e2-...",
  "jobType": "MR_REVIEW",
  "workspaceId": 5,
  "projectId": 17,
  "mrIid": 42,
  "headSha": "abc123"
}
```

FastAPI는 요청을 검증하고 작업을 DB에 commit한 뒤 `202 Accepted`를 반환한다. 같은 `jobId`가
이미 존재하면 새 작업을 만들지 않고 기존 상태를 기준으로 `202 Accepted`를 반환한다.

### Spring 전달 상태

```text
PENDING_DELIVERY
    ├─ FastAPI 202 → SUBMITTED
    ├─ 일시 오류 → DELIVERY_RETRY
    └─ 영구 오류 → FAILED

SUBMITTED
    ├─ callback → RESULT_RECEIVED
    ├─ 새 headSha → SUPERSEDED
    └─ MR close/merge → CANCELLED

RESULT_RECEIVED
    ├─ GitLab note 성공 → COMPLETED
    ├─ 일시 오류 → PUBLISH_RETRY
    └─ 영구 오류 → FAILED
```

Spring processor는 `PENDING_DELIVERY`, `DELIVERY_RETRY`, `RESULT_RECEIVED`,
`PUBLISH_RETRY` 상태를 처리한다. 별도 message broker를 두지 않는다.

## FastAPI worker

### 실행 모델

FastAPI는 Uvicorn process 1개로 시작한다. application lifespan에서 장수명 async worker task
2개를 시작한다.

```text
FastAPI process
├── HTTP endpoint
├── async worker A
└── async worker B
```

동시 HTTP 요청 수가 worker 수를 늘리지 않는다. HTTP endpoint는 작업을 저장하고 빠르게
반환하며, 고정 worker 2개가 최대 2개의 AI 작업을 동시에 처리한다. 나머지는 DB에서
`PENDING` 상태로 기다린다.

### polling과 작업 점유

각 worker는 다음 순서를 반복한다.

1. 처리 가능한 작업 한 건을 짧은 transaction에서 조회한다.
2. `FOR UPDATE SKIP LOCKED`로 다른 worker가 점유한 행을 건너뛴다.
3. 선택한 행을 `PROCESSING`으로 변경하고 `workerId`, `leaseUntil`, `attempt`를 갱신한다.
4. transaction을 종료한다.
5. GitLab과 AI 외부 호출을 transaction 밖에서 수행한다.
6. 작업이 없으면 1초 동안 비동기 대기한다.

`FOR UPDATE`는 현재 worker가 선택한 행을 잠근다. `SKIP LOCKED`는 다른 worker가 이미 잠근
행을 기다리지 않고 다음 처리 가능한 행을 선택하게 한다.

### 장애 복구

- worker는 긴 작업 중 `leaseUntil`을 주기적으로 연장한다.
- FastAPI가 종료되면 새 작업 점유를 중지한다.
- `PROCESSING` 상태에서 lease가 만료된 작업은 다른 worker가 회수할 수 있다.
- 외부 호출 중 프로세스가 종료돼도 작업 행은 남는다.
- 전처리 입력이 이미 저장됐으면 GitLab 재조회 없이 AI 단계부터 재개한다.
- 전처리 입력 저장 전 종료됐으면 worker가 Spring에서 PAT를 다시 받아 GitLab 조회부터
  재시작한다.

### FastAPI 작업 상태

> ⚠️ **구현에서는 이 상태 머신을 쓰지 않는다.** 단계별 재개(`resumeStage`)를 하지 않기로
> 했으므로 상태 5개(`PENDING`/`PROCESSING`/`DONE`/`FAILED`/`SUPERSEDED`)로 축소했다.
> [README.md §5](README.md#5-데이터-모델) 참조. 아래는 원래 설계안이다.

```text
PENDING
    └─ CONTEXT_BUILDING
         ├─ CONTEXT_READY
         ├─ RETRY_WAIT
         ├─ FAILED
         └─ SUPERSEDED

CONTEXT_READY
    └─ AI_PROCESSING
         ├─ RESULT_READY
         ├─ RETRY_WAIT
         ├─ FAILED
         └─ SUPERSEDED

RESULT_READY
    ├─ callback 202 → COMPLETED
    └─ callback 실패 → CALLBACK_RETRY
```

`RETRY_WAIT`은 `resumeStage`를 함께 저장해 `CONTEXT_BUILDING`, `AI_PROCESSING`, callback 중
실패한 단계부터 재개한다.

## GitLab credential 제공

FastAPI worker는 작업을 점유한 뒤 Spring에 PAT를 요청한다.

```http
POST /internal/ai-review/jobs/{jobId}/gitlab-credential
X-Internal-Api-Key: <INTERNAL_AI_API_KEY>
```

Spring은 다음 조건을 모두 만족할 때만 PAT를 반환한다.

- `jobId`가 존재한다.
- Spring 작업 상태가 `SUBMITTED`다.
- 작업이 `CANCELLED`, `FAILED`, `COMPLETED`, `SUPERSEDED`가 아니다.
- 작업의 `workspaceId`, `projectId`, `mrIid`가 저장 정보와 일치한다.
- 작업의 `headSha`가 현재 유효한 리뷰 SHA다.
- workspace의 GitLab 연결과 PAT가 존재한다.
- PAT가 만료되지 않았다.
- FastAPI service token이 유효하다.

FastAPI는 PAT를 요청 body, 작업 테이블, 전처리 결과, 로그, trace에 저장하지 않는다.
GitLab 호출이 끝나면 worker 메모리 참조를 제거한다.

현재 PAT는 `api`, `self_rotate` scope와 Maintainer access level을 가지므로 FastAPI가 실제로
사용하는 읽기 권한보다 강하다. FastAPI 전용 읽기 PAT는 향후 보안 개선으로 남긴다.

## GitLab MR webhook 분기

GitLab `Merge Request Hook`의 `update`는 코드 변경뿐 아니라 제목, label, reviewer 변경도
포함한다. 실제 코드 변경이 있는 `update`에는 `object_attributes.oldrev`가 포함된다.

Spring webhook DTO는 분기를 위해 다음 routing 필드를 읽어야 한다.

- `object_attributes.iid`
- `object_attributes.action`
- `object_attributes.oldrev`
- `object_attributes.last_commit.id`
- `object_attributes.draft`
- `object_attributes.state`
- `object_attributes.system`
- `object_attributes.system_action`
- `changes.draft`

| 이벤트 | 조건 | AI 작업 | SSE |
|---|---|---|---|
| `open` | Draft 아님 | 현재 `headSha`로 `MR_REVIEW` 생성 | MR 갱신 |
| `open` | Draft | 생성 안 함 | MR 갱신 |
| `update` | `oldrev` 있음, Draft 아님, 새 `headSha` | `MR_REVIEW` 생성 | MR 갱신 |
| `update` | 제목·label·reviewer 등 일반 변경 | 생성 안 함 | MR 갱신 |
| Draft에서 Ready | 현재 SHA 리뷰 없음 | `MR_REVIEW` 생성 | MR 갱신 |
| Ready에서 Draft | 미완료 작업 존재 | 기존 작업 `SUPERSEDED` | MR 갱신 |
| `reopen` | Draft 아님, 현재 SHA 리뷰 없음 | `MR_REVIEW` 생성 | MR 갱신 |
| `approval`, `approved`, `unapproval`, `unapproved` | 코드 변경 없음 | 생성 안 함 | MR 갱신 |
| `close`, `merge` | 미완료 작업 존재 | 기존 작업 `CANCELLED` | MR 갱신 |
| `Push Hook` | MR Hook과 중복 가능 | 생성 안 함 | 기존 Push 정책 유지 |

새 commit으로 `headSha`가 바뀌면 이전 SHA의 `PENDING`, `PROCESSING`, `RESULT_READY` 작업을
`SUPERSEDED` 처리한다. 이전 작업의 callback이 늦게 와도 Spring은 결과를 GitLab에 작성하지
않는다.

## 내부 작업 타입

### `MR_REVIEW`

- GitLab MR 메타데이터 조회
- diff와 원본 파일 조회
- diff 조립과 hunk 분해
- 줄 번호 삽입
- binary, generated, vendor 파일 제외
- 파일 개수와 파일·전체 크기 제한
- prompt 한도 초과 시 changed hunk와 인접 문맥을 우선하고 낮은 우선순위 파일을 제외
- 제외된 경로와 사유를 `truncatedFiles`에 기록
- DB에 보관하는 전처리 snapshot은 gzip 압축
- AI 코드 리뷰
- Spring callback

작업의 의미상 고유 키는 다음과 같다.

```text
(projectId, mrIid, headSha, jobType)
```

### `JENKINS_FAILURE_ANALYSIS`

FastAPI worker가 처리할 수 있는 내부 타입으로만 예약한다. Spring은 Jenkins event를 검증하고
상태에 따라 FastAPI AI 작업 또는 즉시 SSE를 선택한다. Jenkins webhook payload, build
상태 목록, 로그 본문 크기, 압축, 보관, 결과 표현은 이 설계에서 확정하지 않는다.

worker는 특정 타입 전용으로 나누지 않는다. 공용 worker 2개가 `jobType`에 맞는 handler를
선택한다.

## FastAPI callback

FastAPI는 AI 결과를 자기 DB에 먼저 저장한 뒤 Spring에 callback한다.

```http
POST /internal/ai-review/callbacks
X-Internal-Api-Key: <INTERNAL_AI_API_KEY>
Content-Type: application/json
```

```json
{
  "jobId": "0198f7e2-...",
  "jobType": "MR_REVIEW",
  "projectId": 17,
  "mrIid": 42,
  "headSha": "abc123",
  "result": {
    "summary": "리뷰 요약",
    "findings": []
  }
}
```

Spring은 callback 요청 안에서 GitLab API를 호출하지 않는다.

1. FastAPI service token을 검증한다.
2. `jobId`와 작업 메타데이터를 검증한다.
3. 중복 callback이면 기존 접수 상태를 반환한다.
4. 최신 유효 SHA가 아니면 `SUPERSEDED`로 처리한다.
5. 유효한 결과를 Spring DB에 저장한다.
6. transaction commit 후 `202 Accepted`를 반환한다.
7. Spring processor가 별도로 GitLab note 작성을 수행한다.

FastAPI는 Spring의 `202 Accepted`를 받으면 callback 전달 책임을 완료한다. timeout 또는
비-2xx 응답이면 같은 `jobId`로 재시도한다.

## GitLab MR note 작성

Spring processor는 `RESULT_RECEIVED` 또는 `PUBLISH_RETRY` 작업을 GitLab Notes API로
작성한다.

```http
POST /projects/{projectId}/merge_requests/{mrIid}/notes
```

note 본문 끝에는 AI가 작성한 note임을 식별하는 marker를 넣는다.

```html
<!-- ssagy-ai-review:{jobId} -->
```

처리 순서는 다음과 같다.

1. 작업이 최신 SHA인지 다시 확인한다.
2. 같은 marker의 기존 note가 있는지 확인한다.
3. 기존 note가 없으면 GitLab Notes API를 호출한다.
4. `gitlabNoteId`와 `COMPLETED` 상태를 저장한다.
5. commit 후 `ai.review.completed` 이벤트를 발행한다.

GitLab note 작성 성공 직후 Spring이 종료되면 성공 상태 저장 전에 재시도가 발생할 수 있다.
marker 조회로 이미 작성된 note를 찾아 중복 작성을 막는다.

라인별 리뷰가 필요해질 때는 Notes API 대신 Discussions API 도입을 별도로 설계한다.

## Note Hook 처리

GitLab project webhook에서 Note event를 활성화하면 사람과 AI의 MR comment가 모두
`Note Hook`으로 들어온다.

Spring은 webhook secret과 delivery 중복을 먼저 검증한 뒤 note를 분류한다.

| 조건 | 처리 |
|---|---|
| `noteable_type`이 MR이 아님 | 이 기능에서는 무시 |
| AI marker 존재 | `IGNORED_AI_NOTE`, SSE 발행 안 함 |
| AI PAT bot author와 marker 일치 | `IGNORED_AI_NOTE`, SSE 발행 안 함 |
| 사람이 작성한 MR note | `gitlab.note` SSE 발행 |

AI note는 GitLab note 작성 성공 경로에서 이미 `ai.review.completed` SSE가 발행되므로
Note Hook에서 다시 알리지 않는다. 사람 note는 대시보드 갱신용 `gitlab.note` SSE만 발행하며
AI 작업을 시작하지 않는다.

## Spring AI 리뷰 조회 API와 SSE

GitLab note와 SSE는 서로 다른 목적을 가진다.

- GitLab note: GitLab MR 화면의 영속 리뷰
- Spring DB: SSAGY 대시보드용 AI 리뷰 결과
- Spring REST API: 실제 AI 리뷰 내용 조회
- SSE: 새 결과가 있다는 재조회 신호

현재 backend의 GitLab MR 응답은 `userNotesCount`를 제공하지만 note 본문 조회 API는 제공하지
않는다. 따라서 AI 결과는 Spring DB에서 조회하는 별도 API가 필요하다.

```http
GET /api/workspaces/{workspaceId}/ai-reviews/{jobId}
```

```json
{
  "jobId": "0198f7e2-...",
  "jobType": "MR_REVIEW",
  "mrIid": 42,
  "headSha": "abc123",
  "status": "COMPLETED",
  "review": {
    "summary": "리뷰 요약",
    "findings": []
  },
  "gitlabNoteId": 921
}
```

GitLab note 작성과 Spring 상태 저장이 성공한 뒤 다음 SSE를 발행한다.

```json
{
  "type": "ai.review.completed",
  "workspaceId": 5,
  "occurredAt": "2026-07-31T10:00:00Z",
  "data": {
    "jobId": "0198f7e2-...",
    "mrIid": 42
  }
}
```

프론트는 `jobId`로 AI 리뷰 조회 API를 호출한다. SSE에는 전체 리뷰를 넣지 않는다. SSE를
놓치거나 브라우저를 새로 열어도 REST API로 같은 결과를 조회할 수 있어야 한다.

## 멱등성

전달 방식은 exactly-once가 아니라 at-least-once다. 각 단계에서 중복을 안전하게 제거한다.

| 단계 | 멱등성 기준 |
|---|---|
| GitLab webhook delivery | `X-Gitlab-Webhook-UUID`, Redis TTL 중복 제거 |
| 의미상 AI 작업 | `(projectId, mrIid, headSha, jobType)` unique |
| Spring의 FastAPI 요청 | 동일 `jobId` |
| FastAPI 작업 접수 | `jobId` unique |
| FastAPI callback | `jobId` |
| Spring 결과 접수 | `jobId`와 현재 상태 |
| GitLab note | `ssagy-ai-review:{jobId}` marker |
| AI Note Hook | marker와 bot author로 무시 |

webhook delivery UUID 중복 제거와 의미상 AI 작업 중복 제거는 별개다. 서로 다른 webhook
delivery가 같은 MR SHA를 가리킬 수 있으므로 DB unique 제약이 필요하다.

## 오류와 재시도

### 재시도 대상

- 연결 실패
- connect·read timeout
- HTTP `429`
- 외부 서비스 `5xx`
- Spring callback의 비-2xx 또는 응답 유실

재시도는 exponential backoff와 최대 간격을 적용하고 `nextAttemptAt`, `attempt`,
`lastErrorCode`를 저장한다.

### 영구 실패 대상

- 계약에 맞지 않는 payload
- 잘못된 service token
- GitLab `401`, `403`
- MR 또는 프로젝트 `404`
- 만료되거나 사용할 수 없는 PAT
- 취소·merge·close된 MR
- `SUPERSEDED` 작업

영구 실패 원문이나 PAT를 로그와 응답에 포함하지 않는다. 공개 가능한 정규화 오류 code만
저장한다.

### SSE 실패

SSE는 best-effort 알림이다. GitLab note와 Spring DB 결과가 이미 영속화됐으므로 SSE 전송
실패 때문에 작업을 rollback하거나 GitLab note를 다시 작성하지 않는다.

## 보안

- Spring과 FastAPI는 방향별로 다른 내부 키(`X-Internal-Api-Key` 헤더)로 상호 인증한다.
  Spring→FastAPI는 `INTERNAL_API_KEY`, FastAPI→Spring은 `INTERNAL_AI_API_KEY`를 싣는다.
  비교는 상수 시간(`hmac.compare_digest`)으로 한다.
- GitLab PAT를 Spring–FastAPI 인증 수단으로 사용하지 않는다.
- PAT는 Spring DB에만 암호화 저장한다.
- FastAPI는 PAT를 메모리에서만 사용한다.
- PAT, service token, raw authorization header를 로그와 trace에서 제외한다.
- credential API는 외부에 노출하지 않는다.
- FastAPI DB 사용자는 Spring schema를 읽을 수 없다.
- Spring DB 사용자는 FastAPI schema를 직접 수정하지 않는다.
- callback은 `jobId`, `jobType`, project·MR·SHA 일치를 검증한다.
- GitLab 원본 파일과 AI 결과의 보관 기간 종료 시 큰 payload를 정리한다.

## 관측성

Spring과 FastAPI는 모든 작업 로그와 trace에 같은 `jobId`를 기록한다.

최소 지표:

- Spring `PENDING_DELIVERY`, `DELIVERY_RETRY`, `PUBLISH_RETRY` 작업 수
- FastAPI `PENDING`, `PROCESSING`, `CALLBACK_RETRY` 작업 수
- 가장 오래 기다린 작업 시간
- GitLab 자료 수집 시간
- AI 처리 시간
- callback 지연
- GitLab note 작성 지연
- 작업 타입별 성공·실패·재시도 수
- `SUPERSEDED` 작업 수

## 테스트 전략

### Spring webhook routing

- Draft MR `open`은 AI 작업을 만들지 않는다.
- Draft에서 Ready 전환은 현재 SHA 작업을 만든다.
- `oldrev`가 있는 `update`만 코드 변경 작업을 만든다.
- 일반 MR metadata 변경은 AI 작업을 만들지 않는다.
- 같은 SHA의 webhook 여러 건은 작업 하나만 만든다.
- 새 SHA가 오면 이전 작업을 `SUPERSEDED` 처리한다.
- close·merge된 MR 작업은 GitLab에 작성되지 않는다.

### Spring–FastAPI 전달

- Spring은 FastAPI가 `202`를 반환할 때까지 전달을 재시도한다.
- 같은 `jobId` 재전송은 FastAPI 작업을 중복 생성하지 않는다.
- FastAPI 저장 실패 시 `202`를 반환하지 않는다.

### FastAPI worker

- worker 2개가 같은 작업을 점유하지 않는다.
- 서로 다른 작업은 최대 2개까지 동시에 처리한다.
- 작업이 없을 때 polling loop가 event loop를 막지 않는다.
- 처리 중 DB transaction lock을 유지하지 않는다.
- lease 만료 작업을 다른 worker가 회수한다.
- 전처리 완료 여부에 따라 적절한 단계부터 재개한다.

### PAT

- 유효하지 않은 `jobId`로 PAT를 받을 수 없다.
- project·MR·SHA가 다른 요청은 거부된다.
- `SUPERSEDED`, `CANCELLED`, `COMPLETED` 작업은 PAT를 받을 수 없다.
- PAT가 FastAPI DB, 로그, trace에 남지 않는다.

### callback과 GitLab note

- 중복 callback은 결과를 중복 저장하지 않는다.
- 이전 SHA callback은 GitLab note를 작성하지 않는다.
- GitLab 일시 오류는 `PUBLISH_RETRY`가 된다.
- note 작성 성공 후 재시도돼도 marker로 중복 작성을 막는다.
- GitLab note 성공과 Spring 상태 commit 뒤 SSE를 발행한다.

### Note Hook과 SSE

- AI marker가 있는 Note Hook은 무시한다.
- 사람 MR note는 `gitlab.note` SSE를 발행한다.
- 사람 note는 AI 작업을 생성하지 않는다.
- `ai.review.completed` SSE는 전체 리뷰가 아니라 `jobId`, `mrIid`만 전달한다.
- 프론트는 SSE 수신 후 AI 리뷰 REST API로 결과를 조회한다.

## 완료 조건

- GitLab MR webhook 요청이 FastAPI·AI 지연과 무관하게 빠르게 종료된다.
- Spring과 FastAPI가 재시작돼도 접수된 작업이 유실되지 않는다.
- FastAPI worker 2개가 동일 작업을 중복 처리하지 않는다.
- FastAPI DB와 로그에 GitLab PAT가 남지 않는다.
- Draft와 일반 metadata 변경은 AI 리뷰를 시작하지 않는다.
- 새 commit이 오면 이전 SHA 결과가 GitLab에 작성되지 않는다.
- 같은 SHA, callback, GitLab note의 중복이 방지된다.
- AI 리뷰가 GitLab MR note로 작성된다.
- GitLab note 성공 후 대시보드에 SSE 갱신 신호가 전달된다.
- 프론트가 Spring AI 리뷰 API에서 실제 리뷰 내용을 조회할 수 있다.
- AI Note Hook은 무시되고 사람 Note Hook은 정상적으로 대시보드 갱신을 유도한다.
