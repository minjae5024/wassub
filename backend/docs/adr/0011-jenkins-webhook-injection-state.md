# ADR-0011: 웹훅 주입 여부는 DB 기록과 Jenkins 실제 상태를 대조해 판단한다

- 상태: 제안
- 결정일: 2026-07-31
- 관련: [ADR-0010](0010-jenkins-webhook-url-path-token.md) (수신·검증·주입 계약), 이슈 S15P11A502-162

## 문맥

ADR-0010이 주입 계약을 정하고 `jenkins-job-notification.groovy`(LIST / SYNC / ADD / REMOVE)까지
만들었지만, **Java에서 그 스크립트를 호출하는 코드가 없었다.** `JenkinsClient`는 `setup()`만
노출하고 job 스크립트 경로 상수조차 없었으며, 컨트롤러에도 job 목록·주입 엔드포인트가 없었다.
연동은 되지만 알림은 영원히 오지 않는 상태였다.

주입을 실제로 구현하려면 ADR-0010이 답하지 않은 두 가지를 정해야 했다.

**① 같은 job에 반복 주입되는 것을 무엇으로 막는가.** 요구사항은 "주입된 웹훅은 DB에 저장해
추가 주입을 제한한다"였다. 그런데 Jenkins job 설정은 **우리 DB 밖에서 바뀔 수 있다** — 사용자가
Jenkins 화면에서 엔드포인트를 직접 지울 수 있고, job 자체를 삭제할 수도 있다. DB를 진실로
취급하면 이 경우를 다룰 수 없다.

**② 어떤 아이템에 주입할 수 있는가.** `HudsonNotificationProperty`는 `JobProperty<Job>`이므로
`Job`이 아닌 아이템(Folder, Multibranch, Organization Folder)에는 붙일 수 없다. 더 큰 위험은
**주입한 property가 빌드 때 지워질 가능성**이었다. 우리 Jenkinsfile 5개가 전부 Declarative
Pipeline이고, Declarative는 빌드마다 job property를 동기화한다. 지워진다면 ADR-0010 결정 3의
per-job 주입 노선 자체가 성립하지 않는다.

## 결정

1. **주입 여부는 DB 기록과 Jenkins 실제 상태를 함께 보고 판단한다.** 주입 기록을
   `jenkins_job_injections`에 남겨 중복 주입을 막되, **기록만으로 차단하지 않는다.** 주입·제거
   요청은 항상 `LIST`를 먼저 호출해 대조한다.

   | DB 기록 | Jenkins 실제 | 처리 | outcome |
   |---|---|---|---|
   | 있음 | 있음 | 건너뜀 | `ALREADY_INJECTED` |
   | 있음 | 없음 | 재주입 | `REINJECTED` |
   | 없음 | 있음 | Jenkins는 그대로, 기록만 복구 | `RECORD_RESTORED` |
   | 없음 | 없음 | 주입 | `INJECTED` |

2. **`jenkins_job_injections`에 주입 상태 컬럼을 두지 않는다.** 레코드의 존재가 곧 "주입했다"는
   뜻이다. 실패는 응답으로 알리고 기록하지 않으며, 제거하면 레코드를 지운다.

3. **아이템 종류는 Java enum이 아니라 문자열로 저장한다.** 스크립트가 우리가 아는 종류만 이름을
   주고 나머지는 `OTHER`로 모은다.

4. **전건 주입을 허용한다** (ADR-0010 결정 7 보강). 결정 7이 금지한 것은 *자동* 주입과 *이름 패턴*
   필터 — 우리가 사용자 대신 대상을 추측하는 것이었다. 사용자가 명시적으로 지정하는 벌크 작업은
   해당하지 않는다. `{"all": true}`와 `{"jobNames": [...]}`는 함께 쓸 수 없다(둘 다 주면 400).
   **자동 감지·자동 주입은 여전히 하지 않는다.**

5. **부분 실패는 전체를 되돌리지 않는다** (ADR-0010 결정 8 보강). Groovy가 job마다 예외를 잡아
   `outcome: failed`로 표시하고 나머지를 계속 처리한다. **실패한 job은 DB에 기록하지 않는다.**
   주입 호출이 예외 없이 끝났는데 엔드포인트가 확인되지 않는 경우도 실패로 처리한다.

6. **`Job`이 아닌 컨테이너 아이템은 목록에서 숨기지 않고 `containers[]`로 구분해 반환한다.**

## 실측 — Declarative가 주입을 덮어쓰지 않는다

문맥 ②의 위험을 확인했다. Jenkins 2.541.3 / notification 1.18, 일회용 job에 주입한 뒤 빌드 1회.

| 대상 | 결과 |
|---|---|
| Freestyle | 유지 |
| Scripted Pipeline (`node { }`) | 유지 |
| Declarative (`options` 없음 — 우리 Jenkinsfile 5개와 같은 형태) | 유지 |
| Declarative (`options` 선언) | 유지 |
| Jenkinsfile이 `properties([...])`를 직접 호출 | 유지 |

뒤 두 경우는 Jenkins가 빌드 중 `BuildDiscarderProperty`를 **실제로 써넣었는데도** 우리 property가
남았다. Declarative의 property 동기화도 `properties()` 스텝도 모르는 property를 걷어내지 않는다.

Multibranch 컨테이너는 `Job`이 아님을 확인했다(`mbIsJob=false`). **하위 브랜치 job의 재인덱싱
생존은 측정하지 못했다** — 로컬 경로를 SCM remote로 쓴 Multibranch가 브랜치 탐색에서 실패했다.

## 실측 — 주입한 엔드포인트가 실제로 도달한다 (2026-08-03)

위 실측은 job 설정이 살아남는지만 봤다. 존재하지 않는 Credential ID를 써서 HTTP 요청이 나가지
않았기 때문이다. 설정 유지와 실제 전달 사이에는 Credential 해석·네트워크·경로 토큰 검증이
남아 있어 별도로 확인했다.

probe job 5종에 `POST /jenkins/jobs/inject`로 주입한 뒤 각각 빌드 1회. 백엔드는 로컬
(`host.docker.internal:8080`), Jenkins는 Docker 컨테이너(`localhost:8088`).

| 확인 항목 | 결과 |
|---|---|
| 웹훅 도달 | **5/5 도달** — 5종 전부 |
| 빌드당 알림 횟수 | **1회** — `phase`가 전부 `FINALIZED` |
| 경로 토큰 검증 | 통과 (거부 로그 없음) |
| 컨테이너 → 호스트 네트워크 | `host.docker.internal`로 성립 |
| 빌드 실패 전달 | `"status":"FAILURE"`로 도달 — 성공·실패 양쪽 확인 |

관측된 payload(발췌):

```json
{"name":"probe-freestyle","url":"job/probe-freestyle/",
 "build":{"full_url":"http://localhost:8088/job/probe-freestyle/1/","number":1,
          "queue_id":103,"phase":"FINALIZED","status":"SUCCESS",
          "url":"job/probe-freestyle/1/","log":"","notes":"","artifacts":{}}}
```

- **`full_url`이 `localhost:8088`로 온다.** [ADR-0010](0010-jenkins-webhook-url-path-token.md) 결정 10의
  전제가 재확인됐다 — 이 주소는 사용자가 열 수 없다. 딥링크는 저장된 `jenkins_url`과 상대 경로
  `build.url`(`"job/probe-freestyle/1/"`)로 조립해야 한다.
- **`log`가 빈 문자열이다.** 주입 시 `loglines=0`으로 고정하기 때문이다. ADR-0010이 우려한
  실명·ANSI escape 노출은 현재 주입 설정에서는 발생하지 않는다.
- **`phase`가 `FINALIZED`뿐이다.** 주입하는 엔드포인트의 `event`가 `finalized`로 고정돼 있어
  ADR-0010 결정 4가 의도한 대로 알림이 1회로 줄었다. 중복 주입도 없음이 함께 확인된다.
- `queue_id`가 함께 온다 — 중복 수신 제거 키로 쓸 수 있다.

`JenkinsWebhookService`는 아직 payload를 로깅만 하고 파싱·저장하지 않는다(딥링크 조립 포함).
이 ADR의 범위는 주입과 도달까지이며, 저장 스키마는 ADR-0010 결정 11에 따라 별도로 다룬다.

### 배포 환경 경로 검증 (dev)

위 실측은 모두 로컬(`host.docker.internal`, 평문 HTTP)이다. 배포 환경은 HTTPS와 리버스 프록시를
거치므로 경로가 다르다. 배포된 Jenkins 컨테이너에서 dev 수신 엔드포인트를 직접 호출해 확인했다.

```
docker exec jenkins curl -X POST https://wassub.example.com:8000/api/workspaces/1/jenkins/webhook/dummy
→ 401
백엔드 로그: WARN JenkinsWebhookService : Jenkins webhook received for unknown workspace 1
```

| 구간 | 결과 |
|---|---|
| 컨테이너 내부 DNS·헤어핀(공인 IP 되짚기) | ✅ |
| TLS (Let's Encrypt, TLSv1.3) | ✅ — 로컬 실측에 없던 HTTPS 경로가 성립한다 |
| nginx `/api` 라우팅 | ✅ |
| `SecurityConfig`의 `permitAll` | ✅ |

**401이 Spring Security가 아니라 `JenkinsWebhookService`에서 나왔음이 로그로 확정됐다.** 밖에서는
두 401이 구분되지 않으므로 로그 확인이 필요했다. ADR-0010 결과 항목이 남긴 우려 — 와일드카드가
둘인 경로(`/api/workspaces/*/jenkins/webhook/*`)가 다른 하위 경로까지 열지 않는가 — 도 함께
해소된다. 워크스페이스 1에 Jenkins 연동이 없어 나온 정상 거부다.

배포 환경에서 실제 연동·주입·빌드까지의 왕복은 아직 돌리지 않았다.

## 검토한 대안들

### DB 기록만으로 차단 (요구사항 문구 그대로)

- 장점: 구현이 가장 단순하다. 주입 요청마다 `LIST` 호출이 없어 왕복이 1회 줄어든다.
- 단점: 사용자가 Jenkins에서 엔드포인트를 직접 지우면 **우리 API로는 영구히 복구할 수 없다.**
  DB가 "주입됨"이라 차단하는데 Jenkins는 알림을 보내지 않는다. 먼저 제거 API를 호출해 기록을
  지워야 재주입이 되는데, 사용자는 그 사실을 알 방법이 없다.
- 기각 사유: 조용히 깨지고 사용자가 원인을 알 수 없는 상태를 만든다. 호출 1회가 그보다 싸다.

### 전역 `RunListener`를 `init.groovy.d/`에 설치

- 장점: 모든 아이템 종류를 한 번에 커버한다. Multibranch 브랜치 job과 Declarative의 property
  덮어쓰기에 영향받지 않고, job이 새로 생겨도 자동으로 잡힌다. notification 플러그인이 필요 없다.
- 단점: 사용자 `JENKINS_HOME`에 파일을 심어야 하고 단건 주입이 어색해진다. Jenkins 재시작 없이
  즉시 적용하려면 런타임 등록까지 따로 해야 한다.
- 기각 사유: **이 장점은 per-job 주입이 깨질 때만 의미가 있다.** 실측에서 5개 경우 모두 유지됨이
  확인돼 전제가 사라졌다. 침습도와 단건 불가라는 비용을 감수할 이유가 없다.

### 주입 상태 컬럼(`INJECTED` / `REMOVED` / `FAILED`)을 두기

- 장점: 이력이 남아 "언제 실패했는지" 추적할 수 있다.
- 단점: 조회에 쓰이지 않는 `REMOVED`·`FAILED` 행이 쌓인다. 어느 상태를 "주입됨"으로 볼지 판단이
  코드 여러 곳에 흩어진다.
- 기각 사유: 실패는 응답으로 즉시 알리므로 DB에 남길 필요가 없다. 이력이 필요해지면 그때 넣는다.

## 이유

- **진실은 Jenkins의 job 설정이고 DB는 우리 의도의 기록이다.** 이 비대칭을 인정하지 않으면 어떤
  차단 전략도 사용자가 Jenkins를 직접 만진 순간 어긋난다. 대조는 그 비대칭을 코드에 명시하는
  가장 싼 방법이다 — 요청당 `LIST` 1회.
- **부분 실패를 감추지 않는 것이 이 기능의 핵심 요구다.** 전건 주입은 job이 여럿이므로 하나의
  실패가 전체를 되돌리면 사용자는 아무것도 못 한다. 반대로 실패를 성공으로 기록하면 "주입됨으로
  보이는데 알림이 안 오는" 최악의 상태가 된다. 그래서 job별 outcome을 돌려주고 실패는 기록하지
  않는다.
- **실측이 노선을 확정했다.** Declarative가 property를 지운다면 per-job 주입은 우리 팀 CI에서조차
  동작하지 않았을 것이다. 추측으로 전역 리스너를 택했다면 훨씬 침습적인 구조를 근거 없이 떠안았다.

## 결과

- **주입·제거 요청마다 Jenkins 호출이 1회 늘어난다** (`LIST` → `ADD`/`REMOVE`). Script Console
  호출이므로 admin 권한 의존은 ADR-0010과 동일하다.
- **`GET /jenkins/jobs` 응답이 `injected`와 `recorded`를 따로 노출한다.** 둘이 다르면 누군가
  Jenkins에서 직접 바꾼 것이며, 프론트가 이 차이를 사용자에게 설명해야 한다.
- **연동 해제 시 주입 기록도 삭제한다.** 남기면 재연동 후 "DB엔 주입됨, Jenkins엔 없음"으로
  시작한다. Jenkins 쪽 엔드포인트는 연동 해제로 지워지지 않으므로 사용자가 먼저
  `POST /jenkins/jobs/remove`를 호출하는 것이 정상 경로다.
- **job이 새로 생기면 사용자가 다시 주입해야 한다.** 자동 감지는 하지 않는다.
- **Multibranch 브랜치 job은 주입하되 `recomputed=true`로 표시한다.** 재인덱싱 생존이 미검증이며,
  소실되더라도 결정 1의 대조가 재주입 경로를 제공한다.
- **제거 API를 `DELETE`가 아닌 `POST`로 둔다.** 대상 목록을 본문으로 받아야 하는데 `DELETE` 본문은
  클라이언트·프록시 구현에 따라 유실될 수 있다.

## 후속 결정

- Multibranch 브랜치 job의 재인덱싱 생존 검증 → [`decisions-later.md`](../decisions-later.md)
- 연동 상태 응답(`GET /jenkins/connection`)에 주입된 job 수를 포함할지
  → [`decisions-later.md`](../decisions-later.md)
