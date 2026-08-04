# ADR-0015: job fullName → URL 경로 인코딩을 직접 구현한다

- 상태: 제안
- 결정일: 2026-08-04
- 관련: [ADR-0014](0014-jenkins-build-status-storage.md) 결정 1(역방향), [ADR-0011](0011-jenkins-webhook-injection-state.md) 결정 1, 이슈 S15P11A502-182

## 문맥

우리가 저장하고 주고받는 job 식별자는 `Job.getFullName()`이다 — 폴더 안이면 `my-folder/be-ci`
형태다. 목록 조회 API가 주는 `name`이 그것이고, 주입 기록 테이블의 키도 그것이다.

그런데 Jenkins REST를 호출하려면 URL 경로가 필요하고, 그 경로는 `job/my-folder/job/be-ci/`다.
**단순 `/` → `/job/` 치환은 틀렸다** — 세그먼트마다 인코딩이 따로 붙는다.

수동 빌드(S15P11A502-182)가 이 변환을 처음으로 필요로 했고, 빌드 이력·로그 조회도 같은 것을
쓴다. SaaS라 사용자 Jenkins의 job 구조를 통제할 수 없으므로 **폴더·멀티브랜치는 예외가 아니라
기본 가정**이다.

역방향(경로 → fullName)은 웹훅 수신 쪽이 이미 갖고 있다
([ADR-0014](0014-jenkins-build-status-storage.md) 결정 1). 정방향만 없었다.

## 결정

1. **`hudson.Util.rawEncode`의 규칙을 자바로 재구현한다.** 세그먼트를 UTF-8 바이트 단위로 돌면서
   유지 집합 밖의 바이트를 퍼센트 인코딩하고, 세그먼트 사이에 `job/`을 끼운다
   (`JenkinsJobPath.of`).

2. **유지 집합은 실측으로 확정한다.** 영숫자 + `! $ & ' ( ) * + , - . = @ _`. Jenkins Script
   Console에서 `0x20`~`0x7E` 전 구간을 `Jenkins.checkGoodName`과 `Util.rawEncode`에 통과시켜
   빈틈없이 얻은 집합이다.

3. **`java.net.URLEncoder`를 쓰지 않는다.** 세 군데가 어긋나며, 셋 다 실제 job 이름에서 발생한다.

   | 문자 | Jenkins | `URLEncoder` |
   |---|---|---|
   | `+` | `+` (유지) | `%2B` |
   | 공백 | `%20` | `+` |
   | `~` | `%7E` | `~` (유지) |

## 검토한 대안들

### Jenkins가 주는 `Job.getUrl()`을 그대로 쓴다

- 장점: 인코딩 규칙을 우리가 재구현하지 않아도 된다. 정의상 항상 정확하다.
- 단점: 빌드 1회마다 job 목록 조회 왕복이 하나 더 붙는다. 목록을 얻으려면 Script Console
  스크립트(`jenkins-job-notification.groovy`)를 고쳐 `url`을 함께 반환하게 해야 하는데,
  그 스크립트는 주입 기능이 소유하고 admin 권한을 요구한다.
- 기각 사유: 변환은 순수 함수이고 규칙이 실측으로 닫혀 있다. 매 호출마다 왕복과 admin 권한을
  더 요구할 이유가 없다.

### 단순 `/` → `/job/` 치환

- 장점: 한 줄이다.
- 단점: 인코딩이 통째로 빠진다. 공백·한글·멀티브랜치 브랜치 job에서 404가 난다.
- 기각 사유: 폴더·멀티브랜치가 기본 가정이므로 곧바로 깨진다.

## 이유

재구현의 위험은 "규칙을 잘못 안다"는 것 하나인데, 그 위험을 실측으로 닫았다.

- 유지 집합을 추론하지 않고 `0x20`~`0x7E`를 전수 측정했다.
- 재구현한 규칙을 Jenkins의 `Job.getUrl()`과 직접 대조했다. 3단 중첩 폴더에 공백·`~{}`·`+`·`"`·
  괄호·한글을 섞은 구조에서 **전부 일치**했다.

  ```
  fullName='fold er~{}/in+ner/잡 "이름" (한글)'
  url     ='job/fold%20er%7E%7B%7D/job/in+ner/job/%EC%9E%A1%20%22%EC%9D%B4%EB%A6%84%22%20(%ED%95%9C%EA%B8%80)/'
  ```

멀티브랜치의 이중 인코딩은 별도 처리 없이 따라온다. 브랜치 job의 fullName은 Jenkins가 이미 한 번
인코딩해 둔 것이라(`probe-mb/feature%2Ffoo`), 세그먼트를 다시 인코딩하면 `%`가 `%25`가 되어
`job/probe-mb/job/feature%252Ffoo/`가 된다 — Jenkins의 실제 URL과 같다.

한글 job 이름이 `checkGoodName`을 통과한다는 것도 이 과정에서 확인했다. SSAFY 팀이 한글 job을
만들 수 있으므로 UTF-8 바이트 단위 인코딩이 필요하다.

## 결과

- Jenkins가 인코딩 규칙을 바꾸면 우리 구현이 어긋난다. Jenkins 2.541.3 기준이며, `Util.rawEncode`는
  URL 하위호환 때문에 바뀌기 어려운 함수다.
- 이력·로그 조회 등 job을 REST로 호출하는 모든 후속 기능이 이 클래스를 공유한다.
- job 목록 조회를 거치지 않고 fullName만으로 Jenkins를 호출할 수 있다.
