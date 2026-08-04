# ADR-0010: Jenkins 빌드 이벤트 수신은 URL 경로 토큰과 Jenkins Credential로 검증한다

- 상태: 제안
- 결정일: 2026-07-30
- 관련: [ADR-0007](0007-gitlab-project-access-token-for-dashboard.md) (워크스페이스 단위 토큰), 이슈 S15P11A502-148

## 문맥

Jenkins 연동 초기 구현은 발신자 검증을 **`Authorization: Bearer {webhook_secret}` 헤더**로
설계했다. `JenkinsConnectionService`가 32바이트 랜덤 secret을 만들어 Jenkins Credentials API로
등록하고, `JenkinsWebhookService`가 헤더의 Bearer 토큰을 DB 값과 `MessageDigest.isEqual`로
비교한다.

그런데 이 설계는 **"Notification 플러그인이 임의의 Authorization 헤더를 보낼 수 있다"는
검증되지 않은 전제** 위에 있었다. 2026-07-30 실측(Jenkins 2.541.3, notification 1.18,
로컬 Docker 컨테이너)에서 세 가지가 확인됐다.

### ① 플러그인에 헤더를 넣을 자리가 없다

`HudsonNotificationProperty/config.jelly`가 노출하는 job 설정 필드 전체는 다음뿐이다.

| 필드 | 값 |
| --- | --- |
| `format` | JSON \| XML |
| `protocol` | HTTP \| TCP \| UDP |
| `event` | all / queued / started / completed / finalized / failed / failedAndFirstSuccess / manual |
| `urlInfo` | **Plain Text(`publicUrl`) \| Credentials Store(`secretUrl`)** |
| `timeout` · `retries` · `loglines` · `buildNotes` · `branch` | — |

실제 수신 요청의 헤더도 이를 뒷받침한다. 캡처 9건 전부 동일했고 `Authorization`이 없다.

```
Content-Type: application/json;charset=UTF-8
User-Agent: Java/17.0.18
Host / Accept / Connection / Content-Length
```

즉 헤더 방식은 트레이드오프가 아니라 **제약**이다.

### ② secret을 사용자에게 전달할 방법이 없었다

`JenkinsConnectionResponse`에는 secret 필드가 없고(의도된 설계) 다른 노출 경로도 없다.
헤더 방식이 가능했더라도 사용자는 job 설정에 넣을 값을 얻을 수 없어 연동을 완료하지 못한다.

### ③ Credential로 URL 전체를 넘기는 모드가 있다

`urlInfo`가 `PUBLIC`(평문 URL)과 `SECRET`(Credential 참조) 두 모드를 지원한다.
`SECRET` 모드는 Credential 값을 URL로 읽으므로, 토큰을 URL에 실어 Credential에 넣으면
사용자는 드롭다운에서 고르기만 하면 된다.

### 그 밖의 실측 사실

- **빌드 1회에 알림이 4번 온다** — `QUEUED` → `STARTED` → `COMPLETED` → `FINALIZED`.
  `status`는 `COMPLETED`부터 채워지고 `QUEUED`·`STARTED`에서는 없다.
- **`full_url`이 `http://localhost:8088/...`** 로 온다. Jenkins가 자기 설정값을 그대로 넣기
  때문이며 우리 사용자 입장에서는 열 수 없는 주소다.
- **`log`에 실명·ANSI escape·Jenkins 콘솔 노트가 섞여 있다.** 실측 로그에 `[8m`,
  `ha:////4GL2p3Q3bV2...`(base64 gzip 메타데이터), 빌드를 실행한 사람의 실명이 포함됐다.
- `createCredentials`는 **이미 존재하는 ID면 아무것도 하지 않고 302를 반환한다.** 같은 요청을
  두 번 보낸 뒤 `credentials.xml`의 암호문이 바이트 단위로 동일했다(Jenkins는 랜덤 IV를 쓰므로
  재암호화되었다면 값이 달라진다).
- API 토큰으로 인증한 POST는 CSRF crumb 없이 통과한다(`/scriptText` 200, `createCredentials` 302).

## 결정

1. **발신자 검증은 URL 경로 토큰으로 한다.** 수신 경로를
   `/api/workspaces/{workspaceId}/jenkins/webhook/{webhookSecret}`로 바꾸고, 경로 변수의 토큰을
   DB 값과 `MessageDigest.isEqual`로 비교한다. `Authorization` 헤더는 쓰지 않는다.
   Jira 웹훅과 같은 방식이다.
2. **Credential에는 secret이 아니라 수신 URL 전체를 담는다.** `ssafy-dashboard-{workspaceId}`
   Secret Text Credential의 값이 `{publicBaseUrl}/api/workspaces/{id}/jenkins/webhook/{secret}`이다.
3. **job에는 `urlType=SECRET`으로 Credential ID를 참조하게 심는다.** 토큰이 job 설정과 화면에
   드러나지 않으며, 사용자는 secret 값을 알 필요가 없다.
4. **`FINALIZED` 단계만 처리한다.** 나머지 phase는 수신 즉시 200으로 버린다.
5. **Jenkins 상태 변경은 Script Console(Groovy)로 한다.** 폼 API(`createCredentials`)는
   쓰지 않는다 — 성공과 무시를 같은 302로 응답해 실패를 감지할 수 없다.
6. **스크립트를 두 개로 분리한다.** 연동 시점 1회성 작업과 이후 반복되는 작업의 수명이 다르다.

   | 스크립트 | 시점 | 책임 |
   | --- | --- | --- |
   | 연동 setup | `connect` 1회 | 플러그인 설치 확인·설치, Credential upsert |
   | job 주입 | 연동 후 사용자가 필요할 때마다 | 선택한 job에 Notification 엔드포인트 주입·제거 |

7. **주입 대상 job은 사용자가 고른다.** 전체 자동 주입도, 이름 패턴 필터도 하지 않는다.
   job 목록 조회 API와 주입 API를 별도로 열고, 연동 이후에도 언제든 다시 호출할 수 있게 한다.
8. **주입은 우리 엔드포인트만 교체한다.** Credential ID로 우리 것을 식별해 있으면 갱신,
   없으면 추가한다. job에 이미 있는 다른 엔드포인트는 건드리지 않는다.
9. **`webhook_secret`을 암호화해 저장한다.** 기존 `OAuthTokenCipher`를 재사용한다.
10. **딥링크는 저장된 `jenkins_url`과 페이로드의 상대 경로 `build.url`을 조립해 만든다.**
    `full_url`은 신뢰하지 않는다.
11. **이 ADR은 수신·검증·주입 계약만 정한다.** 빌드 결과 영속화 스키마는 대시보드 요구사항이
   정해진 뒤 별도 ADR로 다룬다. 알림 전송 자체는 저장 없이 가능하다.

## 검토한 대안들

### Authorization 헤더 유지

- 장점: 토큰이 URL에 남지 않아 액세스 로그·리퍼러 노출이 없다. 이미 구현돼 있다.
- 단점: **플러그인이 헤더를 보낼 수 없다.** 설정 필드가 존재하지 않으며 실제 요청에도 없다.
- 기각 사유: 기술적으로 불가능하다. 유지하면 연동이 영구히 동작하지 않는다.

### URL을 평문(`PUBLIC`) 모드로 두기

- 장점: Credential 등록 단계가 사라진다. 구현이 가장 적다.
- 단점: 토큰이 job 설정 화면과 `config.xml`에 평문으로 남는다. Jenkins job 설정을 볼 수 있는
  사람 전원이 워크스페이스의 웹훅 토큰을 획득한다. 실측 로그에서 확인된 것처럼 콘솔에
  `Notifying endpoint with url '...'`로 URL이 출력되므로 **빌드 로그에도 토큰이 남는다.**
- 기각 사유: 토큰이 빌드 로그로 새는 것은 받아들일 수 없다. `SECRET` 모드는 같은 비용으로 이를
  막는다.

### 폴링으로 전환 (웹훅 포기)

- 장점: Jenkins에 아무것도 심지 않는다. job 설정 주입·플러그인 설치가 모두 불필요하다.
- 단점: 워크스페이스 수에 비례해 주기적 호출이 늘고, 빌드 종료와 인지 사이에 지연이 생긴다.
  빌드 로그를 별도 호출로 받아와야 한다.
- 기각 사유: 웹훅 경로가 실측으로 성립함이 확인됐다. 지연과 부하를 감수할 이유가 없다.
  단 job 주입이 막히는 환경을 위한 대비책으로는 유효하므로 후속 결정에 남긴다.

### 연동과 job 주입을 하나의 스크립트로 묶기

- 장점: 스크립트가 하나뿐이고 연동 한 번으로 알림까지 바로 동작한다. 사용자가 job을 고르는
  화면이 필요 없다.
- 단점: 두 작업의 수명이 다르다. job은 연동 이후에도 추가·삭제되므로 주입은 반복 호출이
  필요한데, 연동에 묶으면 job이 하나 늘 때마다 재연동해야 한다. 그리고 재연동할 때마다
  **엔드포인트가 중복 추가된다** — 플러그인의 `endpoints`는 repeatable 목록이라 빌드 1회에
  알림이 여러 번 간다. job 주입 실패가 연동 전체를 롤백시키는 문제도 있다.
- 기각 사유: 반복 호출이 필요한 작업을 1회성 작업에 묶으면 재연동이 유일한 재실행 수단이 되고,
  그 재연동이 중복 알림을 만든다.

### 주입 대상 job을 전체 자동 또는 이름 패턴으로 결정

- 장점: 사용자가 고르지 않아도 되고 job 목록 조회 API가 필요 없다.
- 단점: 전체 자동은 무관한 job(실험용, 다른 팀 소유)의 빌드까지 알림을 보낸다. 이름 패턴은
  우리가 규약을 강제하는 셈이어서, 사용자의 기존 job 이름이 패턴과 다르면 아무것도 걸리지 않고
  왜 안 되는지도 알기 어렵다.
- 기각 사유: 어느 job을 감시할지는 팀이 아는 것이고 우리가 추측할 근거가 없다. 사용자가 고르게
  하면 판단을 사용자에게 남기면서 API도 단순해진다.

### 폼 API(`createCredentials`)로 Credential 관리 유지

- 장점: 이미 구현돼 있고 신규 생성은 정상 동작한다.
- 단점: **기존 ID를 갱신하지 못하면서 302를 반환한다.** 재연동으로 secret이 바뀌면 Jenkins는
  옛 URL을 유지하고 서버는 새 토큰을 기다려 모든 알림이 401로 거부된다. 코드가 실패를 감지할
  수 없다.
- 기각 사유: 조용히 깨지는 경로다. Groovy는 예외와 반환값을 주므로 오류 처리가 정직해진다.

## 이유

- **헤더가 불가능하고 평문 URL은 로그에 새므로 남는 선택은 하나다.** `SECRET` 모드 Credential에
  토큰을 실은 URL을 넣는 방식이 유일하게 "사용자가 토큰을 몰라도 되고 로그에도 남지 않는" 조건을
  만족한다.
- **URL 경로 토큰은 팀 내 선례가 있다.** Jira 웹훅이 같은 이유(서명 헤더가 없다)로 경로 토큰을
  쓰고 `SecurityConfig`도 그 형태로 열려 있다. 새 방식을 도입하는 것이 아니라 기존 방식에
  맞추는 것이다.
- **`FINALIZED`만 처리해야 알림이 1회가 된다.** 실측에서 빌드 1회에 4개가 왔다. `COMPLETED`와
  `FINALIZED`는 둘 다 최종 `status`를 갖지만 `FINALIZED`의 로그에만 `Finished: {status}`까지
  포함되고 빌드 후처리가 끝난 상태다.
- **Script Console로 모으면 실패가 드러난다.** 폼 API는 성공과 무시를 같은 302로 응답한다.
  Groovy는 예외를 던지고 값을 반환하므로 Credential 갱신 실패를 잡을 수 있다. API 토큰이 CSRF를
  면제받는 것도 실측으로 확인됐다.
- **`webhook_secret` 암호화는 팀 관례를 따르는 것이다.** GitLab은 같은 성격의 값을
  `WorkspaceToolConnection.encryptedGitlabWebhookSecret`으로 암호화해 저장한다. Jenkins만
  평문일 이유가 없다. 비교 직전 복호화 한 번이면 되므로 비용도 작다.
- **저장 스키마를 지금 정하지 않는 것은 의도적이다.** 대시보드가 무엇을 보여줄지 정해지지 않은
  상태에서 테이블을 만들면 쓰이지 않는 컬럼이 남는다. 알림은 저장 없이 가능하므로 이 티켓의
  목표를 막지 않는다.

## 결과

- **수신 경로가 한 세그먼트 깊어진다.** `SecurityConfig`의 `JENKINS_WEBHOOK_PATH`를
  `/api/workspaces/*/jenkins/webhook/*`로 바꿔야 한다. 와일드카드가 두 개가 되므로
  `/connection` 등 다른 하위 경로가 함께 열리지 않는지 확인이 필요하다.
- **토큰이 액세스 로그에 남는다.** URL에 실리므로 리버스 프록시·서버 액세스 로그에 기록된다.
  Jira 웹훅이 이미 감수하는 것과 같은 노출이며, 유출 시 대응은 재연동(secret 재발급)이다.
- **`JenkinsWebhookService`의 Bearer 검증 코드와 관련 테스트 6개가 폐기된다.** 거부 사유를
  구분해 로그에 남기는 방식은 경로 토큰에도 그대로 적용한다.
- **`build.log`를 그대로 저장하거나 전송할 수 없다.** 실명이 포함되고 ANSI escape와
  `ha:////` 콘솔 노트가 섞여 있다. 정제 없이 Mattermost로 보내면 읽을 수 없는 문자가 노출되고,
  AI에 넘기면 실명이 외부로 나간다.
- **`loglines`를 크게 잡으면 페이로드가 커진다.** 실측에서 20줄 로그가 1.1KB였다. `-1`(전체)로
  두면 상한이 없으므로 요청 본문 크기 제한과 저장 정책이 필요하다.
- **플러그인 설치 경로는 여전히 미검증이다.** 실측 환경에 notification 1.18이 이미 설치돼 있어
  `installNotificationPlugin` 분기가 실행되지 않았다. 깨끗한 Jenkins에서 확인해야 한다.
- **job 목록 조회 API와 주입·해제 API가 새로 필요하다.** 사용자가 고르는 방식을 택했으므로
  화면이 job 목록을 받아야 한다. 현재 코드에는 목록 조회조차 없다.
- **연동만 하고 job을 고르지 않으면 알림이 오지 않는다.** 연동 성공이 알림 동작을 보장하지
  않으므로, 연동 상태 응답에 "주입된 job 수"를 함께 주지 않으면 사용자가 원인을 알 수 없다.
- **job이 새로 생기면 사용자가 다시 주입해야 한다.** 자동 감지·자동 주입은 하지 않는다.
- **Groovy 일원화로 admin 권한 의존이 유지된다.** Script Console 접근은 Jenkins 관리자
  권한이므로 연동에 admin API 토큰이 계속 필요하다. 권한이 낮은 토큰으로는 연동할 수 없다.

## 후속 결정

- 빌드 결과 영속화 스키마 — 대시보드 요구사항 확정 후 별도 ADR
- 로그 정제·상한 정책과 AI 전달 시 실명 처리
- job 주입이 불가능한 환경을 위한 폴링 대비책
- **주입 상태를 무엇으로 판단하고 어디에 저장할지** → [ADR-0011](0011-jenkins-webhook-injection-state.md)
  에서 결정했다. 결정 7(대상 선택 방식)과 8(엔드포인트 교체)의 범위도 그 ADR이 보강한다.
- 그 밖의 미결 항목은 [`decisions-later.md`](../decisions-later.md)에 있다
