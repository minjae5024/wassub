# Jira 연동 후속 작업

이 문서는 Jira 대시보드의 임시 경계를 교체할 때 놓치기 쉬운 사항을
기록한다. 현재 결정은 `docs/decisions/003-jira-dashboard-api-integration.md`를
따른다.

## 인증 및 연동

- Jira 연동 버튼은 인증된 `GET /api/jira/oauth/authorize` 요청으로
  `authorizeUrl`을 받은 뒤 `window.location.assign()`으로 이동한다.
- access token 만료 시 공용 HTTP 클라이언트가 재발급 후 원 요청을 한 번만
  재시도한다. feature 저장소에서 access token을 옵션으로 고정하지 않는다.
- 404가 미연동인지 리소스 부재인지 연결 상태 응답을 기준으로 구분한다.
- 현재 사용자 담당 이슈를 지원하려면 `assignedToCurrentUser` 또는 비교 가능한
  Jira 사용자 고유 ID가 필요하다. 이름 비교는 사용하지 않는다.

## 설정 페이지와 보드

- `getSelectedJiraBoardId()`는 브라우저 설정 저장소의 선택값을 조회한다.
- 선택한 보드가 사라지거나 권한이 변경되면 접근 가능한 첫 번째 보드를
  대체 보드로 저장한다.
- 보드 선택값의 사용자별 저장 위치와 초기 기본값을 결정한다.

## 선행 작업 백엔드 전환

- `JiraDependencyRepository`의 로컬 구현을 API 구현으로 교체한다.
- 조회, 등록, 삭제 API와 관계 ID, 등록자, 등록 시각 계약이 필요하다.
- 로컬에 남은 관계를 서버로 이전할지 폐기할지 정책을 정한다.
- 여러 사용자의 동시 수정과 삭제된 Jira 이슈의 관계 정합성을 처리한다.
- `required`, `blocking`, `reference` 의미를 백엔드와 동일하게 유지한다.

## 데이터 확장

- 모든 이슈의 원문 상태가 필요하면 `statusName: string | null`을 상세 API에
  추가한다.
- 마감일이 없는 이슈까지 상세 화면에 표시하려면
  `dueDate: string | null`이 필요하다.
- 스토리 포인트를 다시 도입할 때는 전체 및 완료 포인트를 백엔드 계약에
  추가하고, 이슈 개수와 다른 단위임을 화면에 명시한다.

## 실시간 갱신

- 현재 30초 폴링을 SSE로 대체하더라도 폴링은 장애 시 폴백으로 유지한다.
- SSE 티켓은 1회용이므로 연결이 끊기면 새 티켓을 발급하고 지수 백오프한다.
- 이벤트는 변경 신호로만 사용하고 실제 데이터는 REST API를 다시 조회한다.
