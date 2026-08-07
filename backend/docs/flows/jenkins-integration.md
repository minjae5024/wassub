# Jenkins 연동 (빌드 상태 웹훅)

## 개요

Jenkins 기반 CI/CD의 진행 상황·완료·실패를 WASSUB 대시보드로 알리는 흐름을 다룬다.
**Jenkins는 각 사용자 EC2 안의 도커에서 동작**하므로, WASSUB 서버가 직접 Jenkins API를
호출하는 방향(서버 → 사용자 EC2)은 사설망/접근 제한 때문에 어렵다. 대신 **Jenkins가 밖으로
웹훅을 밀어내는 방향(Jenkins → WASSUB 서버)** 을 쓴다. 알림 인프라 전체는
[`sse-notification.md`](sse-notification.md)와 [ADR-0009](../adr/0009-sse-notification-architecture.md)를
따른다.

## 두 가지 출력 채널을 함께 쓴다

Jenkins 빌드 결과는 **두 곳에 동시에** 기록되도록 설정한다. 둘 다 Jenkins(또는 Jenkins
플러그인)가 밖으로 밀어내는 것이다.

```
Jenkins (사용자 EC2)
   │ 빌드 이벤트
   ├─▶ GitLab Commit Status API  — 커밋에 ✓/✗ 배지, 프론트가 GitLab API로 조회 가능
   └─▶ WASSUB 웹훅                — 실시간 SSE 알림용
```

- **GitLab Commit Status**는 WASSUB가 아닌 GitLab이 들고 있는 "진실"이다. 프론트는 GitLab
  API(워크스페이스 PAT 사용)로 언제든 빌드 상태를 재조회할 수 있다. 알림을 놓쳐도 여기서
  복구된다(→ "사실만 전달" 설계).
- **WASSUB 웹훅**은 실시간 알림 트리거 전용이다. 수신·검증 후 job별 최근 빌드 상태를 갱신하고
  이벤트 버스로 `cicd.build`를 발행한다.

이 둘을 분리한 이유는 GitLab이 Jenkins CI를 직접 다루지 않기 때문이다 — GitLab Pipeline
웹훅은 GitLab 자체 CI를 쓸 때만 발생하고, Jenkins를 쓰면 GitLab은 "누군가 커밋에 상태를
기록했다"만 안다.

## 수신 흐름

```mermaid
sequenceDiagram
    participant JK as Jenkins
    participant Ctl as JenkinsConnectionController
    participant Svc as JenkinsWebhookService
    participant Repo as JenkinsConnectionRepository
    participant DB as jenkins_build_statuses
    participant Bus as DashboardEventBus

    JK->>Ctl: POST /api/workspaces/5/jenkins/webhook/{secret}<br/>(payload)
    Ctl->>Svc: receive(workspaceId=5, secret, payload)
    Svc->>Repo: findByWorkspaceId(5)
    Repo-->>Svc: JenkinsConnection
    Svc->>Svc: 저장된 secret 복호화 → 상수시간 비교
    Svc->>Svc: payload 파싱 · phase≠FINALIZED면 여기서 종료
    Svc->>DB: job full name 기준 upsert<br/>(빌드 번호가 저장값 이하면 무시)
    Svc->>Bus: publish(CicdBuildEvent)
    Svc-->>Ctl: void
    Ctl-->>JK: 200
```

### 라우팅 키 — URL에 박힌 workspaceId

GitLab 웹훅은 payload의 `projectId`로 `WorkspaceToolConnection`을 역조회해 `workspaceId`를
얻는다. **Jenkins 웹훅은 URL에 workspaceId를 박아 넣어 이 과정을 생략한다.**

```
POST /api/workspaces/{workspaceId}/jenkins/webhook/{webhookSecret}
```

이 URL은 연동 시점에 조립돼 Jenkins Credential에 저장된다. 별도 매핑 테이블 없이 URL 자체가
라우팅 키다. **단, URL이 노출되면 누구나 그 워크스페이스에 알림을 쏠 수 있으므로 토큰 검증이
필수**다.

### 토큰 검증

경로가 `SecurityConfig`에서 POST만 `permitAll`이고, **마지막 경로 세그먼트의 토큰**을
`jenkins_connections.webhook_secret`(암호화 저장)과 비교한다. 복호화한 평문끼리
`MessageDigest.isEqual`로 상수시간 비교한다.

헤더가 아니라 경로를 쓰는 이유는 Notification 플러그인이 커스텀 `Authorization` 헤더를 보낼 수
없기 때문이다 — 근거는 [ADR-0010](../adr/0010-jenkins-webhook-url-path-token.md) 결정 1 참조.
워크스페이스마다 secret이 다르므로 전역 설정값은 쓰지 않는다.

### payload

Notification Plugin이 보내는 형태로 확정됐다(ADR-0010 결정 4). 주입되는 엔드포인트가
`event=finalized`, `loglines=0`으로 고정되므로 **빌드 1회에 1건**이 오고 `log`는 비어 있다.

```json
{"name":"be-ci","url":"job/be-ci/",
 "build":{"full_url":"http://localhost:8088/job/be-ci/1/","number":1,"queue_id":103,
          "phase":"FINALIZED","status":"SUCCESS","url":"job/be-ci/1/","log":""}}
```

`full_url`은 Jenkins 자신의 설정값이라 우리 사용자가 열 수 없는 주소로 온다. 딥링크는 저장된
`jenkins_url`과 상대 경로 `build.url`로 조립해야 한다(ADR-0010 결정 10). 실측 근거는
[ADR-0011](../adr/0011-jenkins-webhook-injection-state.md) 참조.

파싱은 우리가 쓰는 필드만 한다 — 최상위 `url`, `build.number`, `build.phase`, `build.status`,
`build.url`. `name`은 폴더 경로가 빠져 있고 `full_url`은 신뢰할 수 없어 매핑조차 하지 않는다
([ADR-0014](../adr/0014-jenkins-build-status-storage.md) 결정 1·7).

## `cicd.build` 이벤트 (SSE 명세)

[`sse-notification.md`](sse-notification.md)의 명세를 따른다:

```json
{
  "type": "cicd.build",
  "workspaceId": 5,
  "occurredAt": "...",
  "data": {
    "jobName": "my-folder/be-ci",
    "buildNumber": 42,
    "status": "SUCCESS",
    "logUrl": "http://user-ec2:8080/job/my-folder/job/be-ci/42/console"
  }
}
```

- `jobName`: Jenkins job **full name**. 페이로드의 `name`은 폴더 경로가 빠진 leaf 이름이라
  쓰지 않는다([ADR-0014](../adr/0014-jenkins-build-status-storage.md) 결정 1).
- `buildNumber`: 빌드 번호. `jobName`과 함께 빌드를 식별한다.
- `status`: `SUCCESS` | `FAILURE` | `UNSTABLE` | `NOT_BUILT` | `ABORTED` — Jenkins가 보낸 대문자 그대로.
- `logUrl`: Jenkins 로그 페이지. 저장된 `jenkins_url` + 페이로드의 상대 경로로 조립한다
  (ADR-0010 결정 10). WASSUB는 로그 본문을 저장/전달하지 않는다.

**빌드 1회에 이벤트 1건**이다. 진행 중 상태는 오지 않는다 — 주입 엔드포인트가
`event=finalized` 고정이고 수신 측도 `phase != FINALIZED`를 버린다(ADR-0010 결정 4).

## 로그 처리 원칙

**WASSUB는 Jenkins 로그 본문을 우리 DB에 저장하거나 SSE로 전달하지 않는다.** 이유:

- 로그는 Jenkins가 갖고 있는 진실이고, 용량·수명·보안 책임이 크다.
- 실패 시 `logUrl`만 주면 프론트가 그 페이지로 바로 가면 된다.

"실데이터는 외부에서" 원칙을 따른다(`sse-notification.md` 개요 참조).

**단 하나의 예외가 AI 분석이다**([ADR-0018](../adr/0018-jenkins-build-log-ai-analysis.md)).
사용자가 버튼을 누르고 보낼 본문을 확인한 뒤에만 콘솔 로그 **전문**이 AI 서비스로 전송된다.
그때도 원칙의 범위를 지킨다 — 아래 표가 "DB"의 범위를 분명히 한다.

| 어디 | 로그 본문 | 근거 |
|---|---|---|
| `ai_review_jobs.target` (우리 DB) | **없다** | 저장용 `target`에는 메타데이터만. 로그는 전송 요청 사본에만 싣는다 |
| `jenkins_build_statuses` (우리 DB) | 없다 | 번호와 결과만 저장한다 |
| `cicd.build` · `jenkins.analysis.completed` (SSE) | 없다 | 식별자만 싣는다 |
| `ai_job.target` (**AI 서비스 DB**) | **있다** | worker가 재시도할 때마다 `target`을 다시 읽어 실행한다. 그쪽의 의도된 설계다 |

**AI 서비스 DB에 남는 것을 감추지 않는다.** 보관 기간은 미정이다
([decisions-later.md](../decisions-later.md) 참조).

## 연동이 Jenkins에 보장하는 것

`POST /jenkins/connect`는 사용자의 Jenkins에 **플러그인 세 개**를 보장한다. 이것이 이후 주입·수신
흐름 전체가 딛는 계약이다.

| 플러그인 | 왜 필요한가 |
|---|---|
| `notification` | 빌드 결과를 우리 수신 엔드포인트로 보낸다 |
| `credentials` | Credential 저장소(`SystemCredentialsProvider`) |
| `plain-credentials` | 수신 URL을 `StringCredentialsImpl`에 담는다. 주입이 이 Credential을 `UrlType.SECRET`으로 참조하므로 **없으면 주입 자체가 불가능하다** |

**스크립트를 두 번 실행한다.** Groovy는 컴파일 시점에 import를 해석하므로, 플러그인 보장과
Credential 등록을 한 스크립트에 두면 credentials 플러그인이 없는 Jenkins에서 스크립트 전체가
컴파일에 실패해 **설치 코드에 도달조차 못 한다**(실측).

1. `jenkins-plugins.groovy` — 플러그인 클래스를 **import하지 않고** core API로만 셋을 보장한다
2. `jenkins-setup.groovy` — 1단계가 깔아 둔 클래스를 써서 Credential을 upsert한다

동적 설치된 클래스는 Jenkins 재시작 없이 2단계에서 보인다(실측).

> **설치 위저드를 통과한 Jenkins는 `credentials`·`plain-credentials`를 이미 갖고 있다** — 위저드
> 권장 플러그인 19개의 의존성 폐포에 포함된다(`credentials-binding` → `plain-credentials`, 실측).
> 위저드를 건너뛴 인스턴스만 1단계가 셋 전부를 깐다.

**소요 시간**(2026-08-05 실측, Jenkins 2.541.3 LTS jdk17): 위저드 통과형 신규 인스턴스 **29.7초**,
플러그인 0개 인스턴스 **42.4초**, 재연동 **0.18초**. 그래서 setup만 read timeout이 55초다
([`JenkinsRestClientConfig`](../../src/main/java/com/sixmen/backend/integration/jenkins/config/JenkinsRestClientConfig.java)).

## 웹훅 주입 흐름

연동만 하면 알림이 오지 않는다. Jenkins가 우리 서버를 호출하려면 **job마다** Notification
엔드포인트가 설정돼 있어야 한다. 이 설정을 Groovy Script Console로 심는 것이 "주입"이다.
진입점은 네 개다.

```
GET  /api/workspaces/{id}/jenkins/jobs             목록·주입 현황 (멤버 전원)
POST /api/workspaces/{id}/jenkins/jobs/inject      주입 (OWNER)
POST /api/workspaces/{id}/jenkins/jobs/remove      제거 (OWNER)
```

`inject`·`remove` 본문은 `{"all": true}` 또는 `{"jobNames": ["be-ci"]}` 중 하나다
(둘 다 주면 400 — [ADR-0011](../adr/0011-jenkins-webhook-injection-state.md) 결정 4).

```mermaid
sequenceDiagram
    participant C as 클라이언트
    participant Ctl as JenkinsJobController
    participant Svc as JenkinsJobInjectionService
    participant Repo as JenkinsJobInjectionRepository
    participant Cli as JenkinsClient
    participant JK as Jenkins Script Console

    C->>Ctl: POST /jenkins/jobs/inject {all:true}
    Ctl->>Svc: inject(userId, workspaceId, request)
    Svc->>Svc: requireOwner
    Svc->>Cli: syncCredentialAndListJobs(credentialId, webhookUrl)
    Cli->>JK: POST /scriptText (action=LIST + Credential upsert)
    JK-->>Cli: jobs[] + containers[]
    Svc->>Repo: findByWorkspaceId
    Repo-->>Svc: 주입 기록
    Svc->>Svc: 기록과 실제 상태 대조 → 주입 대상 결정
    Svc->>Cli: injectJobs(대상 job만)
    Cli->>JK: POST /scriptText (action=ADD)
    JK-->>Cli: job별 outcome
    Svc->>Repo: save / reinjected
    Svc-->>Ctl: job별 Outcome
    Ctl-->>C: 200 { results: [...] }
```

### 단계

1. **권한 확인** — 주입·제거는 `requireOwner`, 목록 조회는 `requireMember`.
2. **Credential 동기화 + 실제 상태 조회** — 한 번의 호출로 Credential을 현재 수신 URL로 맞추고
   job 설정을 읽는다. DB 기록만으로 판단하지 않는 이유는
   [ADR-0011](../adr/0011-jenkins-webhook-injection-state.md) 결정 1, 동기화를 주입이 아니라
   조회에 얹은 이유는 [ADR-0013](../adr/0013-jenkins-credential-resync-on-inject.md) 결정 2에 있다.
3. **대상 결정** — 기록과 실제 상태를 대조해 주입할 job만 고른다. 이미 양쪽에 있으면 Jenkins를
   호출하지 않고, Jenkins에만 있으면 기록만 복구한다.
4. **주입 실행** — `ADD`로 대상 job에만 심는다. 우리 엔드포인트는 Credential ID로 식별하며
   팀이 직접 설정한 다른 엔드포인트는 건드리지 않는다.
5. **기록 갱신** — 성공한 job만 저장한다. 실패한 job은 기록하지 않는다.

### job별 outcome

| outcome | 의미 |
|---|---|
| `INJECTED` | 새로 주입 |
| `REINJECTED` | 기록은 있었지만 Jenkins에 없어 다시 주입 |
| `ALREADY_INJECTED` | 양쪽에 이미 있어 건너뜀 |
| `RECORD_RESTORED` | Jenkins에만 있어 기록만 복구 |
| `REMOVED` / `NOT_INJECTED` | 제거됨 / 제거 요청이지만 주입돼 있지 않음 |
| `FAILED` | 해당 job만 실패. 다른 job은 영향 없음 |
| `NOT_FOUND` | 요청한 이름의 job이 Jenkins에 없음 |

### 주입 대상이 되는 아이템

`HudsonNotificationProperty`는 `JobProperty<Job>`이므로 **`Job`인 아이템만** 대상이다.

| 아이템 종류 | 응답 위치 |
|---|---|
| Freestyle / Pipeline / Multi-configuration / Maven | `jobs[]` |
| Multibranch 하위 브랜치 job | `jobs[]` (`recomputed=true`) |
| Folder / Multibranch / Organization Folder 자체 | `containers[]` — 주입 대상 아님 |

아이템 종류(New Item에서 고르는 것)와 Jenkinsfile 문법(Declarative / Scripted)은 다른 축이다.
전자가 대상 여부를, 후자가 주입 지속 여부를 가른다 — 실측 결과와 근거는
[ADR-0011](../adr/0011-jenkins-webhook-injection-state.md) 참조.

**브랜치 job의 주입은 재인덱싱을 견딘다**(2026-08-04 실측). ADR-0011 작성 시점에는 측정하지
못한 항목이었다. 브랜치에 새 커밋을 넣어 재계산을 강제한 뒤 재인덱싱했더니, 브랜치 job이
갱신·재실행되고도(`builds 5 → 6`) 주입된 엔드포인트가 그대로 남았다. Jenkins가 모르는
`JobProperty`를 걷어내지 않기 때문이며(ADR-0011 실측), 그래서 브랜치 job도 다른 job과 같다.

`recomputed`는 그래도 응답에 남겨 둔다 — 브랜치가 삭제됐다 다시 생기면 **새 job**이므로 주입이
없고, 그때는 "job이 새로 생기면 사용자가 다시 주입한다"는 기존 결정이 적용된다(ADR-0011 결과).

### 예외

| 상황 | 응답 |
|---|---|
| `all`과 `jobNames`를 함께 지정 / 둘 다 없음 | 400 |
| OWNER 아님 (주입·제거) | 403 |
| Jenkins 연동 없음 | 404 |
| Script Console 실행 실패 (admin 권한 부족 등) | 502 |
| job 일부만 실패 | 200 — 해당 job의 `outcome`이 `FAILED` |

## 수동 빌드 흐름

대시보드에서 job을 직접 빌드한다. 주입과 달리 우리 DB를 건드리지 않는다 — Jenkins 큐에 넣는
것까지가 전부이고, 완료는 위의 수신 흐름을 그대로 타고 들어와 `cicd.build`로 나간다.

**파라미터 유무에 따라 Jenkins 엔드포인트가 갈리고, 잘못 고르면 양방향 모두 400이다**(실측).
그래서 트리거 전에 파라미터 정의를 반드시 조회한다 —
[ADR-0016](../adr/0016-jenkins-manual-build.md) 결정 1.

```mermaid
sequenceDiagram
    participant FE as 프론트
    participant BE as 백엔드
    participant J as Jenkins

    FE->>BE: GET /jenkins/jobs/parameters?jobName=...
    BE->>J: GET {jobPath}api/json?tree=property[...]
    J-->>BE: parameterDefinitions
    BE-->>FE: 파라미터 목록 (없으면 빈 배열)
    Note over FE: 비어 있으면 폼 없이 바로 빌드<br/>PASSWORD가 있으면 버튼 비활성

    FE->>BE: POST /jenkins/jobs/build { jobName, parameters }
    BE->>J: GET {jobPath}api/json?tree=property[...]
    J-->>BE: parameterDefinitions
    Note over BE: 비밀 파라미터 → 400<br/>선택지 밖의 값 → 400
    alt 파라미터 없는 job
        BE->>J: POST {jobPath}build
    else 파라미터 있는 job
        BE->>J: POST {jobPath}buildWithParameters (폼 본문)
    end
    J-->>BE: 201 (큐에 이미 같은 빌드가 있으면 303)
    BE-->>FE: 202 (본문 데이터 없음)

    Note over J,FE: 이후 빌드가 끝나면 수신 흐름을 타고 cicd.build SSE
```

job fullName을 URL 경로로 바꾸는 규칙은 [ADR-0015](../adr/0015-jenkins-job-path-encoding.md)
참조. 단순 `/` → `/job/` 치환이 아니다.

### 왜 빌드 번호를 응답에 담지 않는가

`POST .../build`는 `Location` 헤더로 **큐 아이템** URL을 준다. 빌드 번호는 큐에서 실행으로 넘어가야
정해지므로 이 시점에 존재하지 않는다. 진행 상황 실시간 표시는 후순위라 큐 아이템 ID를 폴링할
소비자도 없어, 응답에 담지 않는다(ADR-0016 결정 5).

### 수동 빌드 예외

| 상황 | 응답 |
|---|---|
| `jobName` 누락 | 400 |
| 비밀 파라미터가 있는 job | 400 |
| 선택형 파라미터에 선택지 밖의 값 | 400 |
| 워크스페이스 멤버 아님 | 403 |
| Jenkins 연동 없음 | 404 |
| Jenkins에 job이 없음 | 404 |
| 비활성(disabled) job | 409 |
| Jenkins 호출 실패 (인증·연결·5xx) | 502 |

## 빌드 이력·상세 조회 흐름

대시보드 헤더 드롭다운이 3단이다. **1단만 우리 DB에서 나오고 2·3단은 Jenkins REST가 유일한
출처다** — 수신 흐름은 job당 최근 1건만 저장하므로 이력이 되지 않는다
([ADR-0014](../adr/0014-jenkins-build-status-storage.md) 결정 2).

| 단 | 엔드포인트 | 출처 |
|---|---|---|
| 1단 — 주입된 job + 최근 성공·실패 | `GET /jenkins/jobs/statuses` | 우리 DB 두 테이블 |
| 2단 — job 호버 → 최근 5건 | `GET /jenkins/jobs/builds?jobName=` | Jenkins REST 1회 |
| 3단 — 빌드 클릭 → 상세 | `GET /jenkins/jobs/builds/{buildNumber}?jobName=` | Jenkins REST 1회 |

목록과 상세를 나눈 이유는 데이터 묶음이 다르기 때문이다. 호버는 자주 일어나므로 2단은 4필드로
가볍고, 클릭은 사용자가 하나를 고른 것이므로 3단은 커밋 메시지·브랜치·로그 URL까지 담는다.
이력 개수는 **5건 고정**이며 `limit` 파라미터를 두지 않는다.

```mermaid
sequenceDiagram
    participant FE as 프론트
    participant BE as 백엔드
    participant DB as 우리 DB
    participant J as Jenkins

    Note over FE: 1단 — 드롭다운 열기
    FE->>BE: GET /jenkins/jobs/statuses
    BE->>DB: jenkins_job_injections 조회
    BE->>DB: jenkins_build_statuses 조회
    Note over BE: 주입 기록을 기준으로 조인<br/>SUCCESS / FAILURE / NONE 3색으로 좁힌다
    BE-->>FE: job 목록 + 색 (Jenkins 호출 없음)

    Note over FE: 2단 — job에 호버
    FE->>BE: GET /jenkins/jobs/builds?jobName=...
    BE->>J: GET {jobPath}api/json?tree=builds[...]{0,5}
    J-->>BE: 최신순 5건 (번호·결과·시각·변경집합·SHA1)
    BE->>DB: 저장 행을 최신 결과로 갱신 (역행 가드)
    Note over BE: 진행 중인 빌드는 건너뛴다 — result가 없다
    BE-->>FE: 빌드 5건 (번호·결과·building·시각·commitAuthor)

    Note over FE: 3단 — 빌드 한 건 클릭
    FE->>BE: GET /jenkins/jobs/builds/{buildNumber}?jobName=...
    BE->>J: GET {jobPath}{number}/api/json?tree=...
    J-->>BE: 빌드 (원인·리비전·변경집합)
    opt 변경집합이 비어 있을 때만
        BE->>J: GET {jobPath}{number}/previousBuild/api/json?tree=...
        J-->>BE: 직전 빌드의 변경집합 (없으면 404)
    end
    BE-->>FE: 상세 (유발 원인·브랜치·커밋·소요시간·로그 URL)
```

job fullName을 URL 경로로 바꾸는 규칙은 [ADR-0015](../adr/0015-jenkins-job-path-encoding.md)
참조. `tree` 질의의 대괄호는 `%5B`/`%5D`, 범위 문법의 중괄호는 `%7B`/`%7D`로 인코딩한다 —
`URI.create`가 query에 날 대괄호를 허용하지 않는다(RFC 3986).

### 이력 조회가 저장 행을 갱신한다

웹훅이 유실되면(서버 다운, `retries=3` 소진) `jenkins_build_statuses`가 Jenkins보다 뒤처지고,
**1단은 🔴인데 2단은 `SUCCESS`인** 모순이 같은 화면에 보인다. 그래서 2단 조회가 이력에서 읽은
최신 결과로 저장 행을 맞춘다([ADR-0017](../adr/0017-jenkins-build-history-heals-stored-status.md)
결정 2). 역행 가드는 수신 흐름과 같은 것을 쓴다 — 저장된 번호보다 크지 않으면 아무것도 하지 않는다.

조회가 쓰기를 유발하는 대가를 받아들인 근거는 호버가 사용자 의도이고, 대상이 한 job이며,
갱신 재료가 이미 응답에 들어 있어 추가 왕복이 없다는 것이다.

### 변경집합이 빈 빌드를 직전 빌드로 보완한다

**빌드 절반은 `changeSets`가 비어 있다**(팀 Jenkins MR 빌드 10건 중 5건, 실측). 빈 이유는
"변경이 없었다"가 아니라 **"직전 빌드와 같은 커밋"**이다 — Jenkins의 `changeSets`는 직전 빌드
대비 변경집합이라, 같은 커밋을 두 번 빌드하면 번호가 큰 쪽이 빈다. 확인 가능한 3쌍 전부에서
빈 빌드와 직전 빌드의 `lastBuiltRevision.branch[].SHA1`이 같았다.

그래서 빈 빌드는 **`SHA1`이 같은 직전 빌드**의 변경집합을 쓴다. `SHA1`이 다르면 다른 커밋이므로
가져오지 않고 `null`이다. 목록은 최신순 배열의 다음 항목을 보므로 추가 왕복이 없다. 상세는
`{buildPath}previousBuild/`를 따로 부른다 — **`previousBuild`를 tree 필드로 요청할 수 없다**
(직전 빌드가 실재해도 JSON export에 그 키가 없다, 실측). 직전 빌드가 없으면 Jenkins가 404를
주는데 그것은 실패가 아니라 "없다"는 답이므로 `null`로 다룬다.

### 유발자를 줄 수 없다

Jenkins REST에 빌드 유발자가 없다 — `causes[]`·`actions[].parameters[]`·`EnvActionImpl` 세 곳
모두 확인했고 `env.gitlabUserName`은 빌드 실행 중에만 존재한다. 대신 **커밋 작성자**를
`commitAuthor`로 내보낸다. 이름을 `triggeredBy`로 두지 않은 이유가 이것이며 둘은 같은 값이 아니다
([ADR-0017](../adr/0017-jenkins-build-history-heals-stored-status.md) 결정 7).

### 이력·상세 예외

| 상황 | 응답 |
|---|---|
| `jobName` 누락 | 400 |
| 워크스페이스 멤버 아님 | 403 |
| Jenkins 연동 없음 (2·3단) | 404 |
| Jenkins에 job이 없음 | 404 |
| 빌드 번호가 없음 (Build Discarder가 지운 경우 포함) | 404 |
| Jenkins 호출 실패 (인증·연결·5xx) | 502 |

1단은 Jenkins를 호출하지 않으므로 502가 없고, **연동이 없어도 404가 아니라 빈 목록**이다.
연동을 해제하면 주입 기록도 함께 지워져 자연히 비고, 헤더 드롭다운은 페이지마다 열리므로
매번 404를 내는 것보다 낫다. 연동 여부는 `GET /jenkins/connection`이 답한다.

**Jenkins에서 직접 삭제한 job은 1단에 남는다.** 조회가 우리 DB 기록을 지우지 않기 때문이다 —
일시적인 404로 정상 기록을 되돌릴 수 없이 날리는 것을 피한다. 호버하면 2단이 404를 주고,
정리는 정상 경로인 `POST /jenkins/jobs/remove {all:true}`가 한다.

## 빌드 로그 AI 분석 흐름

실패한 빌드의 콘솔 로그를 AI 서비스에 보내 원인 분석을 받고, 3단 상세 카드에 보여준다.
**자동으로 일어나지 않는다** — 사용자가 버튼을 누르고, 보낼 본문을 확인해야 시작된다
([ADR-0018](../adr/0018-jenkins-build-log-ai-analysis.md)).

```
GET  /api/workspaces/{id}/jenkins/jobs/builds/{n}/log-snippet?jobName=   미리보기 (멤버 전원)
POST /api/workspaces/{id}/jenkins/jobs/builds/{n}/analysis?jobName=      전송 (멤버 전원)
POST /internal/jenkins-analysis/callbacks                                 결과 수신 (AI 서비스)
```

### 단계

```
① 미리보기   GET .../log-snippet
               consoleText 전문 조회 → 전송할 본문 확정 → 화면에 그대로 표시
               아무것도 전송하지 않는다. 작업도 만들지 않는다
                 ↓ 사용자가 "확인했습니다 · 전송"
② 요청       POST .../analysis
               실패·불안정 빌드인지 검사 (아니면 400)
               같은 빌드에 미완료·완료 작업이 있으면 그것을 그대로 돌려준다 (버튼 연타 방어)
               ↓
③ 저장       AiReviewJob.create(UUID, "JENKINS_FAILURE_ANALYSIS", workspaceId, target)
               → PENDING_DELIVERY. target 에 로그를 넣지 않는다
               ↓
④ 전송       POST {ai}/internal/ai/jobs   (target + logSnippet)
               202 면 SUBMITTED, 실패면 FAILED(DISPATCH_FAILED). 재시도하지 않는다
               ↓  (AI worker 가 점유 → LLM → 결과 저장)
⑤ 수신       POST /internal/jenkins-analysis/callbacks
               isSettled 로 중복 수신을 흘린다 (AI 가 최대 5회 재시도한다)
               saveResult → RESULT_RECEIVED / SKIPPED / FAILED
               RESULT_RECEIVED 면 markCompleted(null) → COMPLETED → SSE 발행
               ↓
⑥ 노출       jenkins.analysis.completed (SSE) → 프런트가 3단 상세를 다시 읽는다
               GET .../builds/{n} 의 aiAnalysis
```

### 전송할 본문은 전문이다

`GET {buildPath}consoleText`를 받아 **가공하지 않고 그대로** 보낸다. `[Pipeline]` 골격 줄도
남는다 — AI 서비스가 전문을 받아 자기들이 처리한다.

상한이 두 개 있고 막는 것이 다르다.

| 상한 | 값 | 무엇을 막나 |
|---|---|---|
| 읽기 | 1 MiB | `consoleText`에 `Content-Length`가 없어(chunked) 받아보기 전에 크기를 모른다. 우리 서버의 메모리·시간 |
| 전송 | 128 KiB | LLM 프롬프트 크기 |

**전송 상한을 넘을 때만** 좁힌다. 그때는 에러 앵커(원인 문구)를 뒤에서부터 찾아 앞 40줄 + 뒤 20줄을
잘라내고, 앵커도 못 찾으면 꼬리 60줄로 떨어진다. 어느 방식인지가 응답의 `mode`로 나온다.

| `mode` | 뜻 | 화면 |
|---|---|---|
| `FULL` | 콘솔 로그 전문 (정상) | 안전 표시 |
| `ANCHORED` | 전문이 상한을 넘어 에러 지점 기준으로 좁혔다 | 주의 표시 |
| `TAIL` | 상한을 넘었고 에러 지점도 못 찾아 꼬리만 잘랐다. **원인이 안 담겼을 수 있다** | 경고 표시 |
| `EMPTY` | 보낼 로그가 없다 | 요청 자체가 400 |

### 동의가 안전판이다

**우리는 로그에서 실명·비밀값을 지우지 않는다.** 지운다고 선언하면 지워지지 않은 것에 대한 책임이
우리에게 오는데, 그것을 검증할 수 없다. 대신 **전송될 본문을 그대로 보여주고 동의를 받는다** —
미리보기와 실제 전송이 같은 규칙으로 같은 본문을 만든다. 화면은 이 본문을 가공 없이 보여줘야 한다.

### 같은 빌드를 다시 분석하지 않는다

빌드 로그는 불변이므로 재분석할 이유가 없다. 상태로 갈린다.

| 기존 작업 상태 | 재요청 결과 |
|---|---|
| `PENDING_DELIVERY` · `SUBMITTED` | 진행 중인 그 작업을 돌려준다 |
| `RESULT_RECEIVED` · `COMPLETED` | 이미 있는 결과를 돌려준다 |
| `FAILED` · `SKIPPED` | **새 작업을 만든다** (실패한 분석은 다시 시도할 수 있어야 한다) |

유니크 제약을 걸지 않고 조회로 막는다 — `ai_review_jobs`는 MR 리뷰와 공유하는 표다.

### 진행 상태를 상세 응답에 담는다

`aiAnalysis`는 `{jobId, status, markdown, data, skipReason, errorCode, requestedAt}`이다.
**아무도 분석을 요청하지 않은 빌드에서는 필드 자체가 `null`이다** — "안 눌렀다"와 "분석 중"을
같은 값으로 표현하지 않는다. 새로고침하면 SSE 이력이 없으므로 이 필드가 화면 복원의 유일한 근거다.

`data`의 키는 **AI가 준 snake_case 그대로**다(`summary`·`failing_file`·`root_cause`·`suggested_fix`).
가공하지 않는다.

### AI 분석 예외

| 상황 | 응답 |
|---|---|
| `jobName` 누락 | 400 |
| 워크스페이스 멤버 아님 | 403 |
| 실패·불안정 빌드가 아님 (성공·진행 중 포함) | 400 |
| 분석할 콘솔 로그가 비어 있음 | 400 |
| Jenkins 연동 없음 | 404 |
| job·빌드 번호가 없음 | 404 |
| Jenkins 호출 실패 | 502 |
| AI 서비스에 전달 실패 | 200 + `aiAnalysis.status=FAILED`, `errorCode=DISPATCH_FAILED` |

전달 실패를 4xx/5xx로 올리지 않는 이유는 **작업 기록이 남아야** 사용자가 다시 시도할 수 있고
추적이 되기 때문이다. 상태로 알린다.

### 콜백 경로는 두 곳에 등록해야 열린다

`/internal/jenkins-analysis/callbacks`는 MR 리뷰(`/internal/ai-review/callbacks`)와 경로가 다르다 —
AI 서비스가 `job_type`으로 갈라 보낸다. **두 곳에 등록해야 한다.**

| 파일 | 역할 | 빠뜨리면 |
|---|---|---|
| `InternalApiKeyFilter` | `X-Internal-Api-Key` 검증 (`CALLBACK_PATH` 정규식) | 키 검증 없이 통과한다 (인증 구멍) |
| `SecurityConfig` | JWT 필터 통과 (`permitAll`) | 올바른 키에도 401 |

두 등록은 S15P11A502-192가 넣었다. 새 내부 경로를 추가할 때 같은 두 곳을 함께 봐야 한다.

헤더 이름은 **양방향 모두 `X-Internal-Api-Key`이고 값만 다르다** — Spring→AI는
`INTERNAL_API_KEY`, AI→Spring은 `app.internal-api-key`(`INTERNAL_AI_API_KEY`)다.

### GitLab 연동이 없으면 분석이 시작되지 않는다

AI worker는 **job type과 무관하게** 작업을 점유한 직후 GitLab PAT를 받아간다
(`POST /internal/ai-review/jobs/{jobId}/gitlab-credential`). Jenkins 분석 executor는 그 PAT를 쓰지
않지만 호출은 일어난다. 워크스페이스에 GitLab 연동이 없으면 그 호출이 409가 되고, worker가
3회 재시도한 뒤 `FAILED`(`errorCode=UNKNOWN`)로 끝난다. **분석은 시작조차 하지 않는다.**

AI 파트에 job type별로 건너뛰도록 요청했다([decisions-later.md](../decisions-later.md) 참조).

## 컴포넌트

```
integration/jenkins/
├── controller/JenkinsJobController.java              — job 목록 / inject / remove
├── service/JenkinsJobInjectionService.java           — 상태 대조 + 기록 관리
├── domain/JenkinsJobInjection.java                   — 주입 기록
├── client/JenkinsClient.java                         — syncCredentialAndListJobs / injectJobs / removeJobs
└── resources/scripts/jenkins-job-notification.groovy — LIST / SYNC / ADD / REMOVE
```

```
integration/jenkins/
├── controller/JenkinsConnectionController.java — POST .../jenkins/webhook/{secret} (permitAll)
├── service/JenkinsWebhookService.java          — 경로 토큰 검증 + 파싱 + 상태 저장 + 이벤트 발행
├── dto/JenkinsBuildPayload.java                — 우리가 쓰는 필드만 매핑
├── domain/JenkinsBuildStatus.java              — job별 최근 빌드 결과
├── service/JenkinsBuildStatusCleaner.java      — 워크스페이스 삭제 시 상태 행 정리
└── exception/JenkinsWebhookExceptionHandler.java — 401 응답·로그에서 경로 토큰 마스킹
```

수신은 아직 별도 패키지로 분리하지 않았다. 연동 컨트롤러가 수신 엔드포인트를 함께 들고 있고,
`JenkinsWebhookService`는 `JenkinsConnectionRepository`와 `OAuthTokenCipher`만 의존한다.

```
integration/jenkins/
├── controller/JenkinsBuildController.java      — 파라미터 조회 / 수동 빌드
├── service/JenkinsBuildTriggerService.java     — 정의 조회 → 검증 → 엔드포인트 분기
├── client/JenkinsJobPath.java                  — fullName → URL 경로 (ADR-0015)
├── client/JenkinsJobParameters.java            — Jenkins 파라미터 정의 응답 매핑
├── client/JenkinsClient.java                   — fetchJobParameters / triggerBuild(WithParameters)
├── dto/JenkinsBuildRequest.java                — jobName + 파라미터 맵
└── dto/JenkinsJobParametersResponse.java       — 화면용 파라미터 종류로 변환
```

수동 빌드는 우리 DB를 읽기만 한다(연동 정보). 저장하는 것이 없어 도메인·리포지토리가 없다.

```
integration/jenkins/
├── controller/JenkinsBuildHistoryController.java — job 상태 목록 / 이력 / 상세
├── service/JenkinsBuildHistoryService.java       — 조회 + 저장 행 자기 치유
├── client/JenkinsBuild.java                      — 빌드 조회 응답 매핑 + 변경집합 판정
├── client/JenkinsClient.java                     — fetchRecentBuilds / fetchBuild
├── dto/JenkinsJobStatusResponse.java             — 주입 기록 + 최근 결과 3색
├── dto/JenkinsBuildHistoryResponse.java          — 최근 5건 (호버용, 가볍다)
└── dto/JenkinsBuildDetailResponse.java           — 상세 (원인·브랜치·커밋·로그 URL)
```

이력·상세는 새 테이블을 만들지 않는다. 읽는 것은 주입 기록과 빌드 상태 두 테이블이고,
쓰는 것은 빌드 상태 한 행뿐이다.

> **변경집합 키가 job 종류마다 다르다**: Pipeline(`WorkflowRun`)은 `changeSets`(배열),
> Freestyle·Matrix·Maven(`AbstractBuild`)은 **`changeSet`(단수 객체)** 를 쓴다(실측). 한쪽만
> 읽으면 반대쪽 job의 커밋 정보가 통째로 빈다. `tree`에 둘 다 요청하고 합쳐서 본다 — 대상에 없는
> 키는 Jenkins가 조용히 생략한다.
>
> **`author.fullName`은 committer다**: git 플러그인이 기본적으로 작성자가 아니라 committer를
> 담는다(실측). 푸시에서는 둘이 같아 드러나지 않는다.
>
> **Jackson 3 주의**: 빌드 응답 record의 숫자·boolean을 원시 타입으로 받으면 안 된다. `tree`
> 질의가 요청하지 않은 필드는 오지 않고, Jackson 3는 `long`에 `null`을 넣을 수 없다며 예외를
> 던진다(Jackson 2는 `0`으로 채웠다). 이력 질의는 `duration`·`url`을, `previousBuild`는
> `building`·`timestamp`를 요청하지 않으므로 정상 응답에서 조회가 500이 된다.

## 수신 예외

| 상황 | 응답 |
|---|---|
| 연동 없음 / 토큰 불일치 / 토큰 누락 | 401 — 사유를 구분하지 않는다. 발신자에게 힌트를 주지 않기 위함이며 원인은 로그에만 남긴다. 응답 `path`와 로그에서 경로의 토큰을 `***`로 가린다 |
| payload 파싱 실패 | 200 (무시하고 경고 로그) |
| 본문 없음 / 빈 본문 | 200 (무시하고 경고 로그) |
| `phase=FINALIZED`지만 필수값 누락 | 200 (무시하고 경고 로그) |
| 처리하지 않는 phase / 역행한 빌드 번호 | 200 (무시) |
| 정상 수신 | 200 (publish 성공 여부와 무관 — SSE는 best-effort) |

> 거부 사유는 백엔드 로그로만 구분된다.
> `Jenkins webhook received for unknown workspace {}` / `Jenkins webhook rejected for workspace {}: {사유}`

**왜 파싱 실패가 400이 아닌가**: 주입하는 엔드포인트가 `retries=3`이라 4xx를 주면 같은
페이로드가 세 번 더 온다. 재시도해도 결과가 같은 실패는 알릴 이유가 없다
([ADR-0014](../adr/0014-jenkins-build-status-storage.md) 결정 6).

**필수값**은 job을 식별하고 딥링크를 만들기 위한 최소 집합이다 — 최상위 `url`,
`build.number`, `build.status`, `build.url`. 하나라도 없으면 저장도 발행도 하지 않는다.

**401 응답의 경로 마스킹**: 수신 URL은 마지막 세그먼트가 검증 토큰이므로(ADR-0010 결정 1)
경로를 그대로 남기면 로그와 응답 본문에 토큰이 실린다. 이 컨트롤러 전용
`JenkinsWebhookExceptionHandler`가 `/webhook/` 뒤를 가린다. 토큰이 없는 연동 등록·조회·해제
경로는 그대로 남는다.

## 미해결 / 이후 과제

- **AI 분석이 GitLab 연동에 묶여 있다**: AI worker가 job type과 무관하게 GitLab PAT를 요구해
  미연동 워크스페이스에서는 분석이 시작되지 않는다. AI 파트에 요청했다
  ([decisions-later.md](../decisions-later.md) 참조).
- **AI 서비스 DB의 로그 보관 기간**: `ai_job.target`에 로그가 무기한 남는다. MR 리뷰도 같은 표를
  쓴다 ([decisions-later.md](../decisions-later.md) 참조).
- **빌드 유발자**: Jenkins REST가 유발자를 주지 않아 커밋 작성자(`commitAuthor`)로 대체했다.
  "누가 이 빌드를 돌렸나"는 아직 답할 수 없다
  ([decisions-later.md](../decisions-later.md) 참조).
- **프론트 SSE 클라이언트**: 백엔드 발행은 동작하지만 브라우저에서 구독하는 코드가 없다.
  네이티브 `EventSource`는 헤더를 실을 수 없어 쓸 수 없다
  ([decisions-later.md](../decisions-later.md) 참조).
- **job 추가 시 재주입 필요**: 자동 감지·자동 주입은 하지 않는다
  ([ADR-0011](../adr/0011-jenkins-webhook-injection-state.md) 결정 4).
- **Jenkins 잡 ↔ GitLab 프로젝트 연결**: 현재는 URL에 workspaceId만 박아넣지만, "이 빌드가
  어느 MR/커밋에 대한 것인지"를 알려면 payload에 GitLab projectId/SHA를 포함시키는 매핑이
  필요할 수 있다.

## 관련 문서

- [sse-notification.md](sse-notification.md) — SSE 알림 전체 흐름과 `cicd.build` 명세
- [ADR-0009](../adr/0009-sse-notification-architecture.md) — 알림 아키텍처 결정 근거
- [ADR-0010](../adr/0010-jenkins-webhook-url-path-token.md) — 수신 검증과 주입 계약
- [ADR-0011](../adr/0011-jenkins-webhook-injection-state.md) — 주입 상태 판단과 실측 근거
- [ADR-0017](../adr/0017-jenkins-build-history-heals-stored-status.md) — 이력 조회가 저장 행을 갱신하는 근거
- [ADR-0018](../adr/0018-jenkins-build-log-ai-analysis.md) — 로그 AI 분석의 동의·전문 전송·미보관 근거
- [gitlab-integration.md](gitlab-integration.md) — GitLab Commit Status / 웹훅 수신 대비
