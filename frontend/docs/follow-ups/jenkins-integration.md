# Jenkins 연동 후속 작업

이 문서는 Jenkins 화면을 이어 작업할 때 놓치기 쉬운 사항과 아직 검증하지 못한 항목을 기록한다.
현재 결정은 `docs/decisions/008-jenkins-header-dropdown-and-build-detail.md`와
`docs/decisions/006-workspace-sse-and-shared-jira-dashboard-state.md`를 따른다.

## 검증하지 못한 항목

- **키보드 Tab 이동으로 팝오버 열림.** `onFocus`가 함수로 배선된 것과 `focusin` 합성 이벤트로
  동작하는 것은 확인했다. 실제 Tab 키 이동은 확인하지 못했다 — 자동화 브라우저에서
  `document.hasFocus()`가 false라 focus 이벤트가 발생하지 않는다.
- **`연동하기`와 `연동 끊기`의 실제 실행.** Jenkins Admin API 토큰 입력이 필요해 폼 렌더·검증·
  비활성 조건과 확인 모달 내용까지만 확인했다.
- **운영 환경의 웹훅 수신.** 로컬은 `JENKINS_WEBHOOK_PUBLIC_BASE_URL`이
  `host.docker.internal`이라 외부 Jenkins가 도달할 수 없다. 운영 백엔드 로그에
  `Jenkins webhook rejected`가 없는지로 확인해야 한다.
- **진행 중 → 완료 전환.** 5초를 넘는 빌드가 필요하다. 테스트 Jenkins의 job은 1초 안에 끝나고,
  연결된 실사용 job은 실제 배포 파이프라인이라 트리거하지 않았다.
- **시각적 레이아웃과 색감.** DOM 클래스와 좌표로만 확인했다. 스크린샷은 확보하지 못했다.

## 비용과 확장

- 드롭다운을 열 때 주입된 job 수만큼 `builds` 조회가 나간다. job이 수십 개로 늘면
  `GET /jenkins/jobs/statuses`가 Jenkins 실제 상태를 주도록 백엔드에서 한 번에 처리하는 편이 낫다.
  그러면 화면은 다시 1회 호출로 돌아갈 수 있다.
- 빌드 이력은 서버가 5건으로 고정한다. 더 필요하면 백엔드 계약을 먼저 바꿔야 한다.
- 진행 중 빌드 폴링 간격은 5초 고정이다. 긴 빌드가 많은 팀에서 부담이 되면 간격을 늘리거나
  경과 시간에 따라 늘리는 방식을 검토한다.

## 계약에서 조심할 것

- job 이름은 표시용으로만 디코딩한다. 요청에는 서버가 준 원본을 넣는다.
- 서버 enum을 union으로 좁히지 않는다. `AiReviewJobStatus`는 `SUPERSEDED`·`CANCELLED` 추가가
  예정돼 있다.
- `aiAnalysis.data`는 snake_case이며 키가 빠질 수 있다. `COMPLETED`인데 `failing_file`이 `null`인
  응답을 실측했다.
- AI 분석은 `FAILURE`·`UNSTABLE`만 서버가 허용한다. 드롭다운의 빨간색(`ABORTED` 포함)과 범위가
  다르므로 같은 판정을 재사용하지 않는다.
- `inject`/`remove` 본문은 `all`과 `jobNames` 중 하나만 보낸다. 둘 다 주면 400이다.
- 응답은 job별 outcome이다. 일괄 처리 중 일부만 실패할 수 있으므로 결과 패널을 갱신으로 지우지
  않는다.

## 보안 — 별도 티켓으로 분리 (이번 범위는 고지까지)

연동 폼에 위험을 **고지**하는 것까지만 이번 티켓에서 했다. 아래는 구조 변경이 필요해 다음 티켓으로
넘긴다. 세 항목 모두 코드로 확인한 사실이다.

- **Script Console 실행 권한 위탁.** `jenkins-setup.groovy`·`jenkins-job-notification.groovy`가
  `JenkinsClient:562`의 `/scriptText`로 실행된다. Jenkins 컨트롤러 JVM에서 임의 Groovy를 돌리는
  것이므로 사실상 그 서버에 대한 원격 코드 실행이다. `jenkins-setup.groovy:43~50`이
  `updateCenter`로 플러그인까지 설치하므로 Overall/Administer가 필요하다. "대시보드를 붙이려고
  CI 서버 최고 권한을 SaaS에 넘긴다"가 되며, 보안 심사에서는 인바운드 포트보다 이쪽이 먼저 걸린다.
- **관리자 자격증명이 우리 DB에 모인다.** `JenkinsConnection.encryptedApiKey`는 암호화되지만
  복호화 키(`OAuthTokenProperties.encryptionKey`)가 같은 서버에 있다. 서버 한 대가 뚫리면 연동한
  모든 팀의 Jenkins가 동시에 노출된다 — 단일 침해 지점이 팀 수만큼 증폭된다.
- **우리 서버가 SSRF 게이트웨이가 된다.** `JenkinsConnectionService`의 URL 검증은 주석에서
  스스로 인정하듯(`:193` "완전한 SSRF 방어가 아니다") 사설망을 허용해야 해서 메타데이터 주소만
  막는다. self-hosted Jenkins를 지원하는 이상 완전히 피하기는 어렵다.

검토할 방향: 권한을 낮춘 별도 경로(플러그인 설치를 사용자가 직접 하고 우리는 job 설정만 건드리기),
자격증명 미보관(사용자 Jenkins에 우리 콜백만 등록하고 토큰은 즉시 폐기), 아웃바운드 요청의
네트워크 격리.

원칙 근거: ADR-0018은 AI 로그 전송에 대해 "전송될 본문을 그대로 보여주고 동의를 받는다"를 세웠다.
그보다 강한 권한을 받는 연동에 같은 원칙이 적용되지 않고 있었다.

## 알려진 환경 이슈

- **Jenkins 쪽 고아 엔드포인트.** 연동 해제는 Jenkins의 알림 엔드포인트를 지우지 않는다. 워크스페이스가
  바뀌면 이전 credentialId를 가리키는 엔드포인트가 남아 계속 401을 유발한다. 우리 API는 자기
  credentialId만 다루므로 정리는 Jenkins UI에서 해야 한다.
- **Jenkins UI 확인 위치.** job → Configure → `Job Notifications` → `Notification Endpoints`.
  URL은 `Credentials Store` 방식이라 화면에 노출되지 않고 credential ID만 보인다.
