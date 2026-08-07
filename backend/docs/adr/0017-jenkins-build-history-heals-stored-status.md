# ADR-0017: 빌드 이력 조회가 저장된 최근 빌드 상태를 갱신한다

- 상태: 제안
- 결정일: 2026-08-05
- 관련: [ADR-0014](0014-jenkins-build-status-storage.md) (빌드 상태 저장), [ADR-0015](0015-jenkins-job-path-encoding.md) (경로 인코딩), [ADR-0016](0016-jenkins-manual-build.md) (수동 빌드), 이슈 S15P11A502-188

## 문맥

[ADR-0014](0014-jenkins-build-status-storage.md) 결정 2는 job당 **최근 1건**만 저장하고 이력은
남기지 않기로 했다. "대시보드가 무엇을 보여줄지 확정된 뒤" 판단하기로 미룬 것이다.

그 화면이 확정됐다. 헤더 드롭다운이 3단이다.

| 단 | 무엇을 보여주나 | 출처 |
|---|---|---|
| 1단 | 주입된 job 목록 + 최근 성공·실패 | 우리 DB 두 테이블 |
| 2단 | job에 호버 → 최근 5건 (번호·사람·시간·결과) | Jenkins REST |
| 3단 | 한 건 클릭 → 상세 카드 | Jenkins REST |

**1단이 `jenkins_build_statuses`의 소비자로 확정된 것이 이 ADR을 필요하게 만들었다.**
`decisions-later.md`에 "빌드 상태가 낡았을 때의 갱신 정책"이 P2로 남아 있었는데, 그때는
저장 행을 읽는 화면이 없어 어긋남이 드러날 곳도 없었다. 이제는 다르다.

웹훅이 유실되면(서버 다운, 주입 엔드포인트의 `retries=3` 소진) 저장 행이 Jenkins보다 뒤처진다.
그러면 **같은 화면 안에서 모순이 보인다** — 드롭다운은 🔴인데 그 job에 호버하면 최근 빌드가
`SUCCESS`로 나온다.

### 실측 — 이력은 REST 왕복 1회로 끝난다

2026-08-04~05, Jenkins 2.541.3 / gitlab-plugin / git plugin. 팀의 실제 Jenkins에서 쟀다.

```
GET {jobPath}api/json?tree=builds%5Bnumber,result,timestamp,...%5D%7B0,5%7D
→ 200, 4.2KB, 5건
```

`builds[...]{0,N}` 범위 문법이 동작하고, 5건의 번호·결과·시각·변경집합이 한 번에 온다.
즉 이력 조회는 **추가 왕복 없이** 저장 행을 맞출 재료를 이미 손에 쥔다.

### 실측 — Jenkins REST는 유발자를 주지 않는다

세 곳을 확인했고 전부 없었다.

| 확인한 곳 | 결과 |
|---|---|
| `causes[]` | `GitLabWebHookCause`에 사용자 필드가 없다. `shortDescription`에도 없다 |
| `actions[].parameters[]` | `gitlabMergeRequestLastCommit` 하나뿐 |
| `EnvActionImpl.environment` | Pipeline이 `env.X=`로 직접 넣은 값만 담긴다 |

`infra/notifier.groovy`가 쓰는 `env.gitlabUserName`은 **빌드 실행 중에만** 존재한다.

### 실측 — 빌드 절반은 변경집합이 비어 있다

MR 빌드 10건 중 5건의 `changeSets`가 빈 배열이었다. 빈 빌드와 **직전 빌드**의
`BuildData.lastBuiltRevision.branch[].SHA1`을 대조하니 확인 가능한 3쌍 전부 같았다.

| 빈 빌드 | 그 빌드의 `SHA1` | 직전 빌드 | 직전의 `SHA1` | |
|---|---|---|---|---|
| 187 | `9197c605…` | 186 | `9197c605…` | 같음 |
| 184 | `8110b2c6…` | 183 | `8110b2c6…` | 같음 |
| 182 | `ed4eb37a…` | 181 | `ed4eb37a…` | 같음 |

**빈 변경집합은 "변경이 없었다"가 아니라 "직전 빌드와 같은 커밋"이다.** Jenkins의
`changeSets`가 직전 빌드 대비 변경집합이라, 같은 커밋을 두 번 빌드하면 번호가 큰 쪽이 빈다.

### 실측 — `previousBuild`는 tree로 받을 수 없다

2026-08-05, 로컬 Jenkins 2.541.3. **직전 빌드가 실재해도 JSON export에 그 키가 나오지 않는다.**

| 요청 | 결과 |
| --- | --- |
| `{jobPath}15/api/json?tree=number,previousBuild[number]` | `{"number":15}` — `previousBuild` 없음 |
| `{jobPath}15/api/json?depth=1` | `previousBuild` 키 자체가 없음 |
| `{jobPath}15/previousBuild/api/json?tree=number` | **200, `{"number":14}`** |

`param-probe`는 1~15번 빌드가 모두 남아 있는 상태였다. 즉 값이 없는 것이 아니라 **필드로
노출되지 않는 것**이며, Jenkins가 `previousBuild/`를 URL 세그먼트로는 해석해준다.
첫 빌드에서는 404를 준다 — "없다"는 답이지 실패가 아니다.

### 실측 — tree 질의에서 확인한 세 가지

- **`_class`는 요청하지 않아도 모든 계층에 실려 온다.** job·빌드·`actions[]` 전부 그렇다.
  그래서 원인 판정을 FQCN으로 할 수 있다.
- **대상 객체에 없는 필드를 요청해도 400이 아니라 조용히 생략된다.** job 엔드포인트에
  빌드 필드(`changeSets`)를 요청하니 `_class`만 돌아왔다.
- **대괄호 개수가 맞지 않으면 500이다** — `IllegalArgumentException: expected RBRACE`.
  tree 문법 오류는 4xx가 아니라 5xx로 나온다.

### 실측 — 변경집합 키 이름이 job 종류에 따라 다르다

2026-08-05, 로컬 Jenkins. 같은 `tree`로 두 종류의 job을 조회했다.

| job 종류 | 응답 키 | 형태 |
| --- | --- | --- |
| Freestyle · Matrix · Maven (`AbstractBuild`) | **`changeSet`** | 단수 객체 |
| Pipeline (`WorkflowRun`) | **`changeSets`** | 배열 |

**한쪽만 읽으면 반대쪽 job의 커밋 정보가 통째로 빈다.** 팀 Jenkins는 전부 Pipeline이라
`changeSets`만 관측됐는데, SaaS라 사용자의 job 종류를 통제할 수 없다.

`GitChangeSet`이 `timestamp`를 준다는 것도 이때 확인했다(`1785901241000`). 다만 **같은 초에
만든 커밋들은 값이 같아** 그때는 배열 순서가 순서를 정한다.

### 실측 — `author.fullName`은 커밋 작성자가 아니라 committer다

같은 커밋을 git과 Jenkins에서 각각 봤다.

```
git   : 725b23b | author=minjae5024 | committer=developersmminwoo
Jenkins: changeSet.items[].author.fullName = "developersmminwoo"
```

git 플러그인은 기본적으로 committer를 준다(`AuthorInChangelog` 옵션을 켠 job만 작성자를 쓴다).
푸시에서는 둘이 같아 팀 Jenkins에서는 구분되지 않았다. 기획 용어가 **"커밋한 사람"**이므로
committer가 오는 것이 요구와 어긋나지는 않는다.

### 실측 — 브랜치 이름 형태가 두 가지다

| 상황 | `lastBuiltRevision.branch[].name` |
| --- | --- |
| GitLab 웹훅 빌드(팀 Jenkins) | `origin/develop` |
| branch specifier(`*/main`)로 지정한 job | `refs/remotes/origin/main` |

접두사를 하나만 벗기면 다른 쪽이 화면에 그대로 노출된다.

### 실측 — 빌드 `url`은 요청 경로의 인코딩을 그대로 되돌려준다

같은 빌드를 두 방식으로 요청했을 때 `url` 값이 갈렸다.

| 요청 경로 | 응답 `url` |
| --- | --- |
| `job/fold%20er~%7B%7D/...` | `http://localhost:8088/job/fold%20er~%7B%7D/...` |
| `job/fold%20er%7E%7B%7D/...` | `http://localhost:8088/job/fold%20er%7E%7B%7D/...` |

둘 다 열린다(200). 우리는 [ADR-0015](0015-jenkins-job-path-encoding.md)의 규칙으로 경로를
만들므로 `%7E` 형태를 받는다.

**중요한 것은 `url`에 인코딩된 세그먼트가 실려 온다는 점이다.** `java.net.URI`의
`getPath()`는 이것을 디코딩한다 — 그 결과로 만든 링크는 공백·중괄호가 날것으로 남아
**요청조차 만들어지지 않는다**(curl `HTTP=000`). 멀티브랜치의 이중 인코딩도 한 겹 벗겨져
`feature%252Ffoo`가 `feature%2Ffoo`가 된다.

### 실측 — 커밋 해시 후보가 둘이고 값이 다르다

```
빌드 188 — changeSets[].items[].commitId = 5f45a600…   lastBuiltRevision.SHA1 = 906e63dd…
빌드 186 — changeSets[].items[].commitId = ea3235e1…   lastBuiltRevision.SHA1 = 9197c605…
빌드 183 — changeSets[].items[].commitId = 0a8b67c3…   lastBuiltRevision.SHA1 = 8110b2c6…
```

`lastBuiltRevision`은 MR 빌드에서 Jenkins가 만든 **머지 커밋**으로 보인다.

## 결정

1. **드롭다운 1단은 우리 DB만 읽는다.** `jenkins_job_injections`를 기준으로
   `jenkins_build_statuses`를 조인한다. Jenkins를 호출하지 않는다.

2. **이력 조회(2단)가 저장 행을 최신 결과로 갱신한다.** 조회가 쓰기를 유발하는 설계를 받아들인다.
   역행 가드는 [ADR-0014](0014-jenkins-build-status-storage.md) 결정 4를 그대로 쓴다 —
   저장된 번호보다 크지 않으면 아무것도 하지 않는다.

3. **결과가 확정된 가장 최신 빌드만 쓴다.** 진행 중인 빌드는 `result`가 없어 저장할 값이 없다.

4. **조회는 우리 DB 기록을 지우지 않는다.** Jenkins가 404를 주면 그대로 전달하고
   ([ADR-0016](0016-jenkins-manual-build.md)의 `jobNotFound` 재사용) 주입 기록은 손대지 않는다.

5. **커밋 해시·메시지·작성자는 변경집합에서 온다.** job 종류에 따라 키가 갈리므로
   **`changeSets`(Pipeline)와 `changeSet`(Freestyle)을 둘 다 요청하고 합쳐서 본다.** 변경집합이 빈 빌드는
   **`SHA1`이 같은 직전 빌드**의 변경집합을 쓴다. `SHA1`이 다르면 `null`이다.
   커밋이 여럿이면 `timestamp`가 가장 큰 하나만 쓴다.

   직전 빌드를 얻는 방법은 화면에 따라 다르다. **이력 목록은 최신순 배열의 다음 항목**을 보므로
   추가 왕복이 없다. **상세는 `{buildPath}previousBuild/`를 따로 부른다** — `previousBuild`를
   tree 필드로 받을 수 없기 때문이다. 변경집합이 비지 않은 빌드에서는 그 왕복이 일어나지 않는다.

6. **로그 URL은 `url`의 경로를 디코딩하지 않고 떼어 붙인다.** `URI#getRawPath()`를 쓴다.

7. **"커밋한 사람"은 `commitAuthor`로 부른다.** 유발자가 아니다 — Jenkins REST에 유발자가 없다.

8. **1단의 결과는 3색으로 좁혀 주고, 2·3단의 `result`는 Jenkins 문자열 그대로 준다.**
   1단은 `SUCCESS` / `FAILURE`(`FAILURE`·`UNSTABLE`·`ABORTED`) / `NONE`(행 없음·`NOT_BUILT`·모르는 값).

9. **AI 요약 필드를 응답에 넣지 않는다.** AI 파트가 미구현이라 항상 `null`이 된다
   ([ADR-0016](0016-jenkins-manual-build.md) 결정 5와 같은 기준).

   > **이 결정은 [ADR-0018](0018-jenkins-build-log-ai-analysis.md) 결정 9가 대체한다**(2026-08-05).
   > 전제였던 "AI 파트 미구현"이 해소되어 소비 지점이 생겼다. 다른 결정들은 그대로 유효하다.

## 검토한 대안들

### 갱신하지 않고 어긋남을 방치한다 (결정 2의 대안)

- 장점: 조회가 조회로만 남는다. 트랜잭션도 필요 없다.
- 단점: 다음 빌드의 웹훅이 올 때까지 1단의 색이 틀린 채 남는다. 웹훅 유실이 반복되면 계속 틀리다.
- 기각 사유: 어긋남이 **같은 화면에서 동시에 보인다.** 이 항목을 미뤄둘 수 있었던 유일한 근거가
  "저장 행을 읽는 소비자가 없다"였는데 그 전제가 무너졌다.

### 1단도 Jenkins REST에서 읽는다 (결정 1·2의 대안)

- 장점: 저장 행을 아예 쓰지 않으므로 낡을 일이 없다.
- 단점: 드롭다운을 열 때마다 주입된 job 수만큼 Jenkins를 왕복한다. 헤더 드롭다운은 페이지마다
  열린다. Jenkins가 죽으면 드롭다운이 열리지도 않는다.
- 기각 사유: [ADR-0014](0014-jenkins-build-status-storage.md)가 저장을 도입한 이유가 그 비용이다.

### 162의 `GET /jenkins/jobs`에 최근 결과를 얹는다 (결정 1의 대안)

- 장점: 호출이 한 번으로 끝난다. 새 엔드포인트가 없다.
- 단점: 그 API는 호출마다 Jenkins **Script Console에 Groovy를 POST한다**(`runJobScript("LIST")`).
  admin 권한 API 토큰이 필요하고 원격 왕복이며 Jenkins가 죽으면 502다. 주입 관리 화면이 쓰는
  남의 응답 DTO도 바꿔야 한다.
- 기각 사유: 자주 열리는 경로에 무거운 호출을 얹는 거래다. DB 두 테이블 조인은 밀리초다.

### 조회 중 404를 받으면 주입 기록을 지운다 (결정 4의 대안)

- 장점: Jenkins에서 삭제된 job이 드롭다운에서 저절로 사라진다.
- 단점: 일시적인 404(권한 변동, 이름 변경 중)로 정상 기록을 **되돌릴 수 없이** 날린다.
- 기각 사유: 정리 경로가 이미 있다 — 162의 `POST /jenkins/jobs/remove {all:true}`가 DB에만 남은
  고아를 지운다. 남는 문제는 "정리를 못 함"이 아니라 "정리가 늦어짐"이고, 그 사이에는 404가
  사용자에게 정직하게 보인다.

### `lastBuiltRevision.branch[].SHA1`을 커밋 해시로 쓴다 (결정 5의 대안)

- 장점: **항상 온다.** 변경집합이 비어도 값이 있다.
- 단점: MR 빌드에서는 Jenkins가 만든 머지 커밋이라 **사용자가 GitLab에서 본 적 없는 해시**다.
  커밋 메시지·작성자는 `changeSets`에서 오므로 셋이 서로 다른 커밋을 가리키게 된다.
- 기각 사유: 화면에서 사람이 찾는 것은 자기가 푸시한 그 커밋이다. 결정 5의 보완으로 빈 경우가
  대부분 채워진다.

### 변경집합이 비면 그냥 `null`로 둔다 (결정 5의 대안)

- 장점: 코드가 가장 단순하다. 직전 빌드를 볼 필요가 없다.
- 단점: 빌드 절반이 그렇다. 5줄 목록에서 2~3줄의 사람 칸이 공백이 된다.
- 기각 사유: 빈 이유가 "직전 빌드와 같은 커밋"임을 실측으로 확인했으므로 가져오는 것이
  **추측이 아니라 정확하다.** 이력 목록은 5건을 한 번에 받으므로 추가 왕복이 없고, 상세는
  변경집합이 빈 빌드에서만 왕복이 한 번 늘어난다.

## 이유

핵심은 **저장 행의 소비자가 확정된 순간 갱신 정책이 미룰 수 없는 것이 됐다**는 것이다. 화면 하나가
같은 사실을 두 경로로 보여주게 됐고, 두 경로가 어긋나면 사용자는 어느 쪽도 믿지 못한다.

"조회가 쓰기를 유발한다"는 것이 이 결정의 대가다. 그 비용을 받아들일 수 있는 이유는 셋이다.

- **호버는 사용자 의도다.** 자동 폴링이 아니라 사람이 그 job을 궁금해할 때만 일어난다.
- **대상이 한 job이다.** 갱신은 최대 한 행이다.
- **재료가 이미 손에 있다.** 이력 응답에 최신 번호와 결과가 들어 있어 추가 왕복이 없다.

역행 가드를 우회하지 않은 이유는 **저장 행의 불변식을 두 경로가 다르게 다루면 안 되기** 때문이다.
이력에서 읽은 번호가 저장값보다 작을 일은 없지만, 가드는 "이 컬럼은 단조 증가한다"는 약속이고
그 약속을 지키는 쪽이 나중에 세 번째 경로가 생겨도 안전하다.

결정 7은 정직성의 문제다. 커밋 작성자를 `triggeredBy`라고 부르면 그 이름이 거짓이 된다. MR을
만든 사람과 커밋한 사람이 다를 수 있고, 우리가 트리거한 빌드는 공용 계정으로만 남는다.

## 결과

- 웹훅이 유실돼도 사용자가 그 job을 호버하면 1단의 색이 스스로 맞춰진다.
- 드롭다운이 **Jenkins 장애와 무관하게** 열린다. 색이 낡을 수는 있으나 화면은 뜬다.
- 이력 조회 경로에 트랜잭션이 붙는다. 그 트랜잭션 안에서 외부 HTTP를 호출하며,
  이는 `JenkinsJobInjectionService`·`JenkinsConnectionService`와 같은 트레이드오프다.
- **Jenkins에서 직접 삭제한 job이 주입을 해제할 때까지 드롭다운에 남는다.** 호버하면 404다.
- **커밋 정보는 빌드에 따라 없다.** 응답에서 `null`이 정상 값이다.
- **대시보드와 팀 Mattermost 알리미가 서로 다른 커밋 해시를 보여준다.** `infra/notifier.groovy`는
  `git rev-parse HEAD`(= 빌드된 리비전)를 쓴다. 결정 5의 의도된 차이다.
- 이력 목록은 `builds[...]{0,N}`이 돌려준 배열만 쓴다. 빌드 번호로 산술을 하지 않는다
  ([ADR-0014](0014-jenkins-build-status-storage.md) 결정 7).
- 로그 URL은 REST가 준 절대 URL의 **경로만** 떼어 저장된 `jenkins_url`에 붙인다(같은 결정 7).

## 후속 결정

`decisions-later.md`의 Jenkins 항목 참조 — 빌드 유발자 조회, 빌드 원인 클래스 미확인,
MR 소스 브랜치 접두사, 주입 해제 시 빌드 상태 행 처리, 사라진 job의 화면 표시 방식.
