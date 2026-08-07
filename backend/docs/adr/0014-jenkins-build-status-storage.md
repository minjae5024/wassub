# ADR-0014: Jenkins 빌드 상태는 job full name을 키로 최근 1건만 별도 테이블에 저장한다

- 상태: 제안
- 결정일: 2026-08-03
- 관련: [ADR-0009](0009-sse-notification-architecture.md) (알림 아키텍처), [ADR-0010](0010-jenkins-webhook-url-path-token.md) (수신·검증 계약), 이슈 S15P11A502-173

## 문맥

[ADR-0010](0010-jenkins-webhook-url-path-token.md)은 웹훅 수신·검증까지만 정했다. 수신한
빌드 결과를 어떻게 다룰지는 `decisions-later.md`에 "대시보드가 무엇을 보여줄지 확정된 뒤
테이블을 설계한다"로 미뤄져 있었고, `JenkinsWebhookService`는 페이로드를 로깅만 하고 버렸다.

한편 SSE 인프라(`notification/sse`)는 Jira 쪽에서 이미 구현돼 있다. 남은 일은 Jenkins
이벤트를 그 버스에 얹는 것이다.

### 실측 — 폴더 안의 job은 `name`으로 식별할 수 없다

2026-08-03, 로컬 Jenkins 2.541.3 / notification plugin 1.18. 폴더 안에 job을 만들고
빌드했을 때 도착한 페이로드다.

```json
{"name":"sixmen-probe-job","display_name":"sixmen-probe-job",
 "url":"job/sixmen-probe-folder/job/sixmen-probe-job/",
 "build":{"full_url":"http://localhost:8088/job/sixmen-probe-folder/job/sixmen-probe-job/1/",
          "number":1,"phase":"FINALIZED","status":"SUCCESS",
          "url":"job/sixmen-probe-folder/job/sixmen-probe-job/1/","log":"", ...}}
```

같은 시점 Jenkins가 아는 값:

| | 값 |
| --- | --- |
| `job.getName()` | `sixmen-probe-job` |
| `job.getFullName()` | `sixmen-probe-folder/sixmen-probe-job` |
| `job.getUrl()` | `job/sixmen-probe-folder/job/sixmen-probe-job/` |

**페이로드의 `name`은 폴더 경로가 빠진 leaf 이름이다.** 최상위 `url`만이 폴더 경로를 갖고
있고, 그 값은 `job.getUrl()`과 같다.

`full_url`이 `http://localhost:8088/...`로 오는 것도 재확인됐다(ADR-0010 결정 10).

## 결정

### 1. job 식별 키는 페이로드 `url`에서 되돌린 full name을 쓴다

`job/my-folder/job/be-ci/` → `my-folder/be-ci`. `job/` 접두사를 벗기고 `/job/`으로 쪼갠 뒤
**세그먼트마다 퍼센트 디코딩**해 `/`로 합친다. Jenkins job 이름에는 `/`가 들어갈 수 없고 폴더
중첩만 `/job/`으로 표현되므로 이 역변환은 일대일이며 결과는 `Job.getFullName()`과 같다.

`name`을 키로 쓰면 폴더가 다른 동명 job 두 개가 한 행으로 충돌한다.

**세그먼트를 디코딩해야 하는 이유** — 멀티브랜치 브랜치 job은 이름 자체에 인코딩이 들어간다.
2026-08-04 실측이다.

| | 브랜치 `feature/foo` | 브랜치 `plus+br` |
| --- | --- | --- |
| `Job.getName()` | `feature%2Ffoo` | `plus+br` |
| `Job.getFullName()` | `probe-mb/feature%2Ffoo` | `probe-mb/plus+br` |
| `Job.getUrl()` · 페이로드 `url` | `job/probe-mb/job/feature%252Ffoo/` | `job/probe-mb/job/plus+br/` |
| 페이로드 `display_name` | `feature/foo` | `plus+br` |

경로에는 `%2F`가 다시 인코딩돼 `%252F`로 실린다. 디코딩하지 않으면 키가
`probe-mb/feature%252Ffoo`가 되어 주입 기록의 `job_full_name`과 어긋나고 조인이 깨진다.

디코딩에 `URLDecoder`를 그대로 쓰면 안 된다 — **Jenkins는 `+`를 인코딩하지 않는데**
`URLDecoder`는 `+`를 공백으로 바꾼다. `plus+br`이 `plus br`이 된다. `+`를 먼저 `%2B`로 바꿔
리터럴로 남긴다.

full name을 고른 이유는 주입 기록(`jenkins_job_injections.job_full_name`, ADR-0011)이 쓰는
키와 같아서다. "주입한 job 목록"과 "각 job의 최근 빌드 결과"를 한 화면에 붙일 때 조인된다.

### 2. job별 최근 1건만 저장한다 — 이력은 남기지 않는다

빌드마다 같은 행을 덮어쓴다. 최근 5~10개 이력은 필요해지면 Jenkins API로 조회한다(별도 티켓).

### 3. 주입 기록과 별도 테이블(`jenkins_build_statuses`)에 둔다

`jenkins_job_injections`가 이미 `(workspace_id, job_full_name)` 유니크라 컬럼 추가가 쉬워
보이지만 두 값은 성격이 다르다.

| | 의미 | 수명 |
| --- | --- | --- |
| `jenkins_job_injections` | "우리가 심었다" — **우리 의도** | 주입/해제 |
| `jenkins_build_statuses` | "이렇게 끝났다" — **외부에서 관측된 사실** | 빌드마다 갱신 |

섞으면 "주입은 해제했지만 마지막 빌드 결과는 남아 있는" 상태를 표현할 수 없다.

### 4. 빌드 번호가 저장값보다 크지 않으면 무시한다

근접해 끝난 빌드 42·43이 역순으로 도착하면 최신 상태가 과거로 덮인다. `<=`로 막는다.
같은 값도 무시하므로 주입 엔드포인트의 `retries=3` 재전송이 자연히 멱등이 된다.

### 5. `status`는 Jenkins가 보낸 대문자를 그대로 저장·전달한다

`hudson.model.Result`의 값은 **다섯 개**다 — `SUCCESS` | `FAILURE` | `UNSTABLE` |
`NOT_BUILT` | `ABORTED` (2026-08-04 실측). 그중 `SUCCESS`·`FAILURE`·`UNSTABLE`·`ABORTED`는
실제 빌드로 확인했고 `NOT_BUILT`는 합성 payload로 확인했다. `UNSTABLE`은 JUnit 리포트가
실패를 잡고 셸은 성공한 빌드, `ABORTED`는 실행 중 취소한 빌드다. 취소된 빌드에도
`phase=FINALIZED`가 도착한다. 최장 값이 9자라 `varchar(32)`는 여유가 있다.

값 집합을 알았어도 enum으로 매핑하지 않는다 — 플러그인이 이 넷만 보낸다는 보장이 없고, 모르는
값이 오면 enum은 수신 자체를 깨뜨린다. 소문자로 옮기면 Jenkins가 쓰는 이름과 어긋나 대조가
어려워지기도 한다. 문자열로 통과시킨다.

### 6. 토큰 검증 이후의 실패는 200으로 응답한다

파싱 실패, 처리하지 않는 phase, 역행한 빌드 번호는 조용히 넘긴다. 주입하는 엔드포인트가
`retries=3`이라 4xx를 주면 같은 페이로드가 세 번 더 온다 — 재시도해도 결과가 같은 실패를
알릴 이유가 없다. 토큰 불일치만 401로 거부한다(ADR-0010 결정 1).

### 7. `logUrl`은 SSE 메시지에 싣고 저장하지는 않는다

`jenkins_url` + 페이로드의 `build.url` + `console`로 조립한다(ADR-0010 결정 10).
저장하지 않는 이유는 `jenkins_url`과 job full name, 빌드 번호로 언제든 다시 만들 수 있어서다.

로그 **본문**은 싣지도 저장하지도 않는다(ADR-0009 결정 9).

**이력을 Jenkins API로 조회할 때도 같은 규칙이 적용된다.** API의 `builds[].url`은 상대경로가
아닌 절대 URL이고, 그 호스트는 웹훅 `full_url`과 <b>같은 설정값에서 온다</b>(2026-08-03 실측:
`Host` 헤더를 바꿔도 값이 변하지 않았다). 그대로 쓰면 이 결정을 우회하는 셈이므로 **scheme과
호스트를 떼고 저장된 `jenkins_url`로 다시 붙여야 한다.**

**저장된 빌드 번호에서 산술로 이전 빌드를 만들어내지 않는다.** 빌드 번호는 연속을 보장하지
않는다 — Build Discarder가 오래된 빌드를 지워 구멍이 생기고, `nextBuildNumber`는 API에 그대로
노출되는 <b>수동 변경 가능한 카운터</b>다. 없는 번호로 `logUrl`을 만들면 404 링크가 된다.
이력은 `builds[...]{0,N}`이 돌려준 배열만 쓴다(범위 문법은 실측으로 동작 확인).

## 검토한 대안들

### 페이로드의 `name`을 키로 쓰기

실측 전 기본안이었다. 폴더 안 job에서 깨지는 것이 확인돼 폐기했다. 팀의 현재 Jenkins가
폴더를 안 쓰더라도, 사용자가 폴더를 만드는 순간 두 job의 빌드 결과가 서로를 덮어쓰는
조용한 데이터 손상이 된다.

### `full_url`을 그대로 logUrl로 쓰기

Jenkins가 자기 설정값(`Jenkins URL`)을 넣기 때문에 `http://localhost:8088/...`로 온다.
사용자가 그 값을 제대로 설정했는지 우리가 알 수 없다. 우리가 연동 시 저장한
`jenkins_url`은 우리가 실제로 호출해 검증한 주소다.

### `logUrl`을 빼고 프론트가 조립하게 하기

`jobName`(full name)과 `buildNumber`를 보내면 프론트가 `jenkinsUrl` + `/`를 `/job/`으로
치환해 만들 수 있다. 중복이 없다는 장점이 있으나, Jenkins URL 규칙이라는 도구별 지식이
프론트로 새어나간다. [ADR-0009](0009-sse-notification-architecture.md) 결정 9가 이미
"`logUrl`만 싣는다"고 정해둔 것도 근거다. 백엔드는 이미 정확한 상대 경로를 손에 쥐고
있으므로 조립에 추측이 없다.

### 빌드 이력을 전부 저장하기

"최근 N개 빌드" 위젯이 확정되지 않았다. 확정 전에 테이블을 만들면 어떤 컬럼이 필요한지
모르는 채로 스키마를 굳히게 된다. Jenkins가 이력의 진실을 갖고 있으므로 필요해질 때
API로 조회하면 된다.

## 이유

**식별자를 페이로드가 준 그대로 쓰지 않은 이유**는 실측이 그 값을 신뢰할 수 없다고 말했기
때문이다. `name`은 폴더 안에서 leaf 이름만 오고 `full_url`은 Jenkins 자기 설정값을 담는다.
반면 최상위 `url`과 `build.url`은 우리가 호출해 검증한 주소와 조합하면 정확하다. **외부 도구가
주는 값 중 무엇이 사실이고 무엇이 그 도구의 설정인지 구분한 것**이 이 ADR의 핵심이다.

**저장을 최근 1건으로 묶은 이유**는 대시보드가 무엇을 보여줄지 확정되지 않았기 때문이다.
이력 테이블은 컬럼이 정해진 뒤에 만들어야 하고, 그때까지 Jenkins가 이력의 진실을 갖고 있다.
반대로 "최근 결과"는 화면에 반드시 필요하고 스키마가 자명하다.

**빌드 번호로 순서를 판정한 이유**는 그것이 Jenkins가 보내는 값 중 유일하게 단조 증가하는
식별자이기 때문이다. `timestamp`는 시계에 의존하고 `queue_id`는 job 사이에서만 유일하다.

## 결과

### 좋아지는 것

- 빌드 완료가 로그에만 남던 것이 화면까지 도달한다.
- 폴더 구조에서도 job이 정확히 구분된다.
- 재전송·역순 도착이 최신 상태를 훼손하지 않는다.
- `decisions-later.md`의 "Jenkins 빌드 결과 영속화 스키마"가 해소된다.

### 감수하는 것

- **이력이 없다.** "지난주에 몇 번 실패했나"는 이 테이블로 답할 수 없다.
- **주입을 해제해도 빌드 상태 행은 남는다.** 결정 3의 의도된 결과다.
- **job 이름이 바뀌면 새 행이 된다.** 옛 이름의 행은 남는다.
- **`status`가 열린 문자열이라 프론트가 모르는 값을 받을 수 있다.** 표시 규칙은 프론트가 정한다.

## 후속 결정

`decisions-later.md`의 Jenkins 항목 참조.
