# 008. Jenkins 헤더 드롭다운과 빌드 상세

## Status

Accepted

## Context

Jenkins 연동은 백엔드가 이미 완료돼 있고(엔드포인트 13개), 화면은 3단으로 나뉜다 —
헤더 드롭다운의 job 목록, 호버 시 최근 빌드 5건, 빌드 상세와 AI 로그 분석. 설정 탭에는 연동
등록과 웹훅 주입 관리가 들어간다.

계약에서 화면 설계를 제약하는 사실들:

- `GET /jenkins/jobs/statuses`는 Jenkins를 호출하지 않고 우리 DB의 저장 상태만 읽는다. 그 저장
  상태는 Jenkins 웹훅이 도착해야 채워진다.
- 나머지 조회(`builds`, `parameters`, `jobs`)는 Jenkins를 실제로 호출한다. `GET /jenkins/jobs`는
  Script Console을 쓴다.
- 상세 응답의 대부분 필드가 `null`일 수 있다. `aiAnalysis`의 `data`는 AI가 준 snake_case를
  가공하지 않고 넘기며 백엔드도 모양을 보장하지 않는다.
- SSE는 식별자만 싣고 본문을 싣지 않는다. 이벤트 ID와 replay가 없다.

## Decision

### 배치와 진입점

- Jenkins 기능은 `src/features/jenkins/`에 둔다. 헤더에는 `JenkinsMenu` 하나만 끼우고
  `ServiceHeader.tsx` 변경은 import와 마운트 두 줄로 제한한다.
- 설정 화면은 `/settings/integrations`에 카드 하나(`JenkinsIntegrationSettings`)를 추가한다.
  기존 Jira·Notion 카드와 같은 형태이며 공용 컴포넌트로 추출하지 않는다.

### 조회 시점과 비용

- 1단은 드롭다운을 **처음 열 때** 부른다. 헤더는 모든 페이지에 마운트되므로 열지 않는 사용자에게
  요청을 보내지 않는다.
- 드롭다운을 열면 주입된 job 전체의 빌드 이력을 함께 받아 **실제 최신 빌드로 색을 정한다.**
  저장 상태만 쓰면 갓 연동한 워크스페이스가 전부 회색이고, job을 눌러야 색이 생긴다
  (이력 조회가 `healLatestBuildStatus`로 저장 상태를 갱신하기 때문). 저장 상태는 이력이 도착하기
  전과 Jenkins가 502인 동안의 fallback으로 남긴다.
- 파라미터는 항목이 열릴 때 받는다. 그 시점에야 PASSWORD 유무를 알 수 있다.
- 설정 탭의 전체 job 목록은 화면을 열 때만 부르고 자동 폴링하지 않는다.

### 진행 중 빌드 갱신

- `cicd.build`를 구독해 그 job의 이력을 다시 받는다.
- **동시에 진행 중인 빌드가 있는 동안만 5초 폴링한다.** 웹훅이 도달하지 못하는 경우가 실재한다 —
  인바운드 포트 차단(스토리보드가 경고하는 케이스), 알림 플러그인 재시도 소진, 재인덱싱으로
  브랜치 job의 주입 소실, 그리고 replay 없는 SSE의 연결 단절. 폴링은 드롭다운이 열려 있고 진행
  중인 빌드가 있을 때만 돈다.
- 빌드 요청 직후에는 고정 지연 재조회를 보조로 둔다. Jenkins가 큐에 넣으므로 즉시 조회는
  방금 만든 빌드를 못 본다.

### 표시 규칙

- job 이름은 표시용으로 한 번 퍼센트 디코딩하고, **요청에는 서버가 준 원본을 쓴다.** 디코딩값을
  되돌려 보내면 404다.
- 서버 enum은 좁은 union으로 받지 않고 `string`으로 두고 표시 계층에서 fallback과 함께 매핑한다.
  `TriggerType`·`ParameterType`에 이미 `OTHER`가 있고 `AiReviewJobStatus`에는 값 추가가 예정돼 있다.
- AI 분석 버튼은 `result ∈ {FAILURE, UNSTABLE}`일 때만 노출한다. 드롭다운의 빨간색은 `ABORTED`도
  포함하므로 범위가 다르다.
- 실행할 수 없는 액션은 **숨기지 않고 비활성화하고 이유를 붙인다** — OWNER 전용 액션과 PASSWORD
  파라미터 job의 빌드 버튼 모두. 숨기면 고장과 구분되지 않는다.
- 연동 해제는 확인 모달을 거친다. 주입 기록까지 함께 삭제되고 복구에 API 토큰 재입력이 필요하다.

### AI 전송 동의

- 경고 문구와 **전송될 로그 전문**을 함께 보여준다. 전문은 기본 접힘이고 동의 버튼은 펼치지 않아도
  활성이다. 펼치면 에러로 보이는 줄로 자동 스크롤하고 그 줄을 강조한다.
- 에러 줄 탐색은 뒤에서부터 하며 `Finished: FAILURE`처럼 모든 실패 빌드에 붙는 상투적인 줄은
  기준에서 제외한다.
- `mode`가 `TAIL`이면 원인이 안 담겼을 수 있다는 경고를 함께 띄운다.

### 팝오버 배치

- 최근 빌드 팝오버는 **스크롤 컨테이너 밖에** 두고 열린 행의 `offsetTop`으로 정렬한다. 목록
  `<ul>`이 `max-height` + `overflow-y-auto`라 그 안의 absolute 요소는 가로로 잘린다.
  `overflow-x: visible`은 CSS 규칙상 `auto`로 강제 변환되어 이를 막을 수 없다.
- 우측 배치는 `lg`(1024) 이상에서만 한다. 그보다 좁으면 화면 밖으로 나가므로 목록 아래로 흘린다.

## Consequences

- 드롭다운을 열 때마다 주입된 job 수만큼 Jenkins 호출이 발생한다. `statuses`가 주입된 job만
  주므로 대상은 한정되지만, job이 크게 늘면 `statuses`가 Jenkins 실제 상태를 주도록 백엔드에서
  한 번에 처리하는 편이 낫다.
- 진행 중 빌드가 있으면 5초마다 그 job을 재조회한다. 대기 상태에서는 요청이 없다.
- 웹훅이 도달하지 않는 환경에서도 완료 상태가 갱신된다. 다만 최대 5초 지연된다.
- 저장 상태를 fallback으로 남기므로 Jenkins가 죽어도 마지막으로 알던 색이 유지된다. 404(job 삭제)만
  회색으로 바꾸고 502는 색을 바꾸지 않는다.

## Agent Guidance

- `statuses`가 준 job 이름을 디코딩해서 API에 넣지 않는다.
- 서버 enum을 union 타입으로 좁히지 않는다. 새 값 하나에 응답 전체가 실패한다.
- `aiAnalysis.data`의 키를 camelCase로 바꾸지 않고, 4개 키가 모두 있다고 가정하지 않는다.
  `COMPLETED`인데 `failing_file`이 `null`인 응답이 실제로 온다.
- 실행 불가 액션을 숨기지 않는다. 비활성 + 이유를 유지한다.
- 스크롤 컨테이너 안에 absolute 팝오버를 두지 않는다.
- 진행 중 빌드 폴링을 SSE가 있다는 이유로 제거하지 않는다.
- 위치가 중요한 UI는 DOM 텍스트가 아니라 `getBoundingClientRect`와 `elementFromPoint`로 확인한다.
  텍스트만 보면 잘려서 안 보이는 요소를 통과시킨다.
