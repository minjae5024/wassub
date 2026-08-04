# Jira 연동 후속 작업

이 문서는 Jira 대시보드의 임시 경계를 교체할 때 놓치기 쉬운 사항을
기록한다. 현재 결정은
`docs/decisions/004-jira-my-work-transitions-and-dependencies.md`와
`docs/decisions/006-workspace-sse-and-shared-jira-dashboard-state.md`를 따른다.

## 인증 및 연동

- Jira 연동 버튼은 인증된 `GET /api/jira/oauth/authorize` 요청으로
  `authorizeUrl`을 받은 뒤 `window.location.assign()`으로 이동한다.
- access token 만료 시 공용 HTTP 클라이언트가 재발급 후 원 요청을 한 번만
  재시도한다. feature 저장소에서 access token을 옵션으로 고정하지 않는다.
- 404가 미연동인지 리소스 부재인지 연결 상태 응답을 기준으로 구분한다.
- `my-work`가 현재 사용자를 판정하는 기준은 백엔드와 Jira 계정의 고유 ID로
  유지하고 표시 이름 비교를 사용하지 않는다.

## 설정 페이지와 보드

- `getSelectedJiraBoardId()`는 브라우저 설정 저장소의 선택값을 조회한다.
- 선택한 보드가 사라지거나 권한이 변경되면 저장값을 제거하고 목록을 다시
  조회한다. 한 개면 검증 후 자동 선택하고 여러 개면 선택 다이얼로그를
  표시한다.
- 현재는 사용자 ID 없는 브라우저 공통 키를 사용한다. 다른 계정의 값은
  403/404 복구 흐름으로 제거한다.
- 보드 목록 캐시는 메모리에만 유지한다. 계정별 서버 저장이 필요해지면 별도
  설정 계약을 추가한다.

## 내 작업과 상태 변경

- 로컬 백엔드 브랜치에 `my-work`, `detail`, `transition` 계약을 반영하고
  배포 환경에서 통합 검증한다.
- transition 직후 재조회와 30초 폴링 응답이 역전되지 않도록 요청 세대 번호
  도입 필요성을 검토한다.
- 선행 작업은 Jira에서 관리하고 프런트는 상세 API 결과만 읽는다.

## 데이터 확장

- `priority`, `assigneeDisplayName`, `dueDate`의 nullable 계약을 백엔드 OpenAPI와
  일치시키고 실제 응답으로 검증한다.
- 상세 헤더의 Jira 이동 버튼을 선택 이슈 딥링크로 바꾸려면 상세 선택 상태를
  헤더 액션과 공유한다.
- 스토리 포인트를 다시 도입할 때는 전체 및 완료 포인트를 백엔드 계약에
  추가하고, 이슈 개수와 다른 단위임을 화면에 명시한다.

## 실시간 갱신

- SSE는 fetch 기반 클라이언트로 WASSUB access token을 Bearer 헤더에 실어
  직접 연결한다. 과거에 검토한 1회용 SSE 티켓 방식은 사용하지 않는다.
- 이벤트는 변경 신호로만 사용하고 실제 데이터는 REST API를 다시 조회한다.
- 이벤트 ID와 replay가 없으므로 30초 폴링과 탭 복귀 조회를 최종 정합성
  안전망으로 유지한다.
- 여러 탭은 각각 SSE 연결을 생성한다. `BroadcastChannel`, 대표 탭 선출과
  ID 기반 중복 제거는 현재 지원하지 않는다.
- 403·404 발생 시 자동 재연결은 중단하지만 전용 워크스페이스 복구 UI는
  아직 제공하지 않는다.
- `jira.board.updated`는 보드의 `my-work`, `due-issues`만 갱신한다. 이슈 상세
  실시간 갱신은 미래 `jira.issue.updated` 계약이 필요하다.
- 현재는 단일 워크스페이스·단일 백엔드 인스턴스를 운영 전제로 사용한다.
