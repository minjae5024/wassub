# ADR-0012: Jenkins Credential ID에 실행 환경을 포함한다

- 상태: 제안
- 결정일: 2026-08-03
- 관련: [ADR-0010](0010-jenkins-webhook-url-path-token.md) 결정 2·3 (Credential에 수신 URL을 담는다), 이슈 S15P11A502-162

## 문맥

`JenkinsConnectionService.connect()`는 워크스페이스마다 Jenkins에 Secret Text Credential을 만들고
그 안에 토큰이 포함된 수신 URL 전체를 담는다(ADR-0010 결정 2). ID는 다음과 같이 만들었다.

```java
String credentialId = "ssafy-dashboard-" + workspaceId;   // → ssafy-dashboard-1
```

이 규칙은 **"하나의 Jenkins에는 하나의 WASSUB 인스턴스만 연결된다"** 를 전제한다. 우리 환경은 그
전제를 만족하지 않는다.

- `docker-compose.dev.yml`과 `docker-compose.prod.yml`이 **같은 Postgres의 다른 스키마**를 쓴다
  (`ssafydb_dev` / `ssafydb_prod`). 워크스페이스 ID 시퀀스가 독립이므로 **양쪽에 1번 워크스페이스가
  존재한다.**
- nginx가 443(prod)과 8000(dev) 양쪽에서 같은 `jenkins:8080`으로 라우팅한다. **Jenkins는 하나다.**

그래서 dev의 워크스페이스 1과 prod의 워크스페이스 1이 **같은 Credential `ssafy-dashboard-1`을 놓고
서로 덮어쓴다.** 나중에 연동한 쪽이 이긴다.

더 나쁜 것은 주입 로직이 Credential ID로 "우리 엔드포인트"를 식별한다는 점이다
(`jenkins-job-notification.groovy`의 `isOurs`). 같은 job에 대해 dev와 prod가 **엔드포인트 한 자리를
두고 서로 밀어낸다.** 한 번에 한 환경만 웹훅을 받을 수 있고, 밀려난 쪽은 아무 오류 없이 조용히
알림이 끊긴다.

개발 서버와 배포 서버는 상시로 함께 존재하고 그 위에서 테스트가 반복되므로, 이는 한 번 겪고 마는
사고가 아니라 구조적 조건이다.

## 결정

1. **Credential ID에 실행 환경을 포함한다.** 형식은 `ssafy-dashboard-{환경}-{workspaceId}`다.

   ```
   local : ssafy-dashboard-local-1
   dev   : ssafy-dashboard-dev-1
   prod  : ssafy-dashboard-prod-1
   ```

2. **환경 식별자는 `spring.profiles.active`에서 가져온다.** 새 환경변수를 만들지 않는다.
   dev·prod compose가 이미 `SPRING_PROFILES_ACTIVE`를 주입하고 있다. 값이 없으면 `local`로
   떨어지고, 여러 프로파일이 활성이면 첫 번째만 쓴다. Credential ID로 안전한 문자만 남긴다.

3. **기존 연동은 자기 레코드에 저장된 ID를 계속 쓴다.** ID 생성은 `connect()` 시점에만 일어나고
   목록·주입·제거는 모두 `JenkinsConnection.jenkinsCredentialId`를 읽는다. 따라서 배포 즉시
   깨지는 연동은 없으며, 새 형식은 재연동한 워크스페이스부터 적용된다.

## 검토한 대안들

### 환경 이름을 새 환경변수로 받기 (`APP_ENV` 등)

- 장점: 프로파일과 무관하게 원하는 이름을 붙일 수 있다.
- 단점: 세 곳(`.example.env`·compose·`application.yml`)에서 어긋날 수 있는 설정이 하나 더 는다.
  `conventions/environment.md`가 경고하는 실패 유형("로컬은 기본값으로 동작하고 배포에서 터진다")을
  스스로 하나 더 만드는 셈이다.
- 기각 사유: 같은 정보를 이미 `SPRING_PROFILES_ACTIVE`가 들고 있다.

### 수신 base URL을 해시해 붙이기

- 장점: 환경 식별자로 가장 정확하다. base URL이 곧 WASSUB 인스턴스의 정체성이므로, 같은 URL이면
  같은 인스턴스인 것이 정의상 참이다. 프로파일 이름이 겹쳐도 안전하다.
- 단점: ID가 `ssafy-dashboard-a3f9c1d2-1`처럼 불투명해진다. 사용자가 Jenkins Credential 목록에서
  어느 것이 무엇인지 알 수 없고, 장애 대응 때 사람이 읽고 판단하기 어렵다.
- 기각 사유: 읽을 수 있음이 더 값지다. 아래 "결과"에 남는 한계는 감수한다.

### 고치지 않고 dev/prod가 Jenkins를 공유하지 않도록 운영으로 회피

- 장점: 코드 변경이 없다.
- 단점: Jenkins 인스턴스를 하나 더 운영해야 한다. 그리고 회피가 유지된다는 보장이 없다 — 누군가
  prod를 연동하는 순간 dev가 조용히 죽는데, 그 인과를 추적하기 어렵다.
- 기각 사유: 조용히 깨지는 경로를 운영 규율로 막는 것은 신뢰할 수 없다.

## 이유

- **ID 체계를 바꾸는 가장 싼 시점은 사용자가 생기기 전이다.** 현재 실제 연동이 사실상 없어 재연동
  비용이 0에 가깝다. 미룰수록 비싸지고, 그사이 조용히 알림이 끊기는 사고를 겪게 된다.
- **이미 있는 설정을 쓰면 어긋날 곳이 늘지 않는다.** `SPRING_PROFILES_ACTIVE`는 배포 파이프라인이
  이미 관리하는 값이고, 이 결정 때문에 새로 관리할 것이 생기지 않는다.
- **읽을 수 있는 ID가 장애 대응을 돕는다.** Jenkins Credential 목록에서 `ssafy-dashboard-dev-1`을
  보면 어느 환경 것인지 즉시 안다. 해시는 그 판단에 조회를 한 번 더 요구한다.

## 결과

- **기존 연동은 재연동해야 새 ID를 쓴다.** 재연동 전까지 dev·prod 충돌은 그대로 남는다.
- **재연동하면 옛 Credential이 Jenkins에 고아로 남는다.** 연동 해제가 Jenkins Credential을 지우지
  않는 기존 성질과 같은 유형이며, 사용자가 직접 정리해야 한다.
- **프로파일 이름이 같은 두 WASSUB 인스턴스가 같은 Jenkins를 쓰면 여전히 충돌한다.** 예를 들어 서로
  다른 서버의 두 `prod`가 한 Jenkins를 공유하는 경우다. 현재 구조에서는 발생하지 않으며, 발생하면
  base URL 기반 식별자로 옮겨야 한다.
- **Credential ID가 API 응답(`jenkinsCredentialId`)에 그대로 노출되므로 프론트가 이 값을 파싱해
  워크스페이스 ID를 뽑고 있다면 깨진다.** 현재 그런 코드는 없다.

## 후속 결정

- 수신 base URL이 바뀌었을 때 기존 Credential을 갱신하는 경로 — 현재는 재연동뿐이고 낡았다는
  사실을 알 방법도 없다. [`decisions-later.md`](../decisions-later.md) 참조
