# 006. 워크스페이스 SSE와 Jira 대시보드 공유 상태

## Status

Accepted

## Context

Jira 위젯은 30초 폴링으로 `my-work`와 `due-issues`를 갱신한다. 변경 직후에는
최대 30초 동안 오래된 화면이 보이고, 축약 위젯과 상세 모달이 각각
`useJiraDashboard()`를 실행해 초기 조회와 폴링도 중복됐다.

백엔드는 인증된 장수명 엔드포인트
`GET /api/workspaces/{workspaceId}/sse/events`와
`jira.board.updated` 이벤트를 제공한다. 이벤트는 최신 화면 데이터를 싣지 않고
워크스페이스, 보드와 변경 원인만 전달한다. 프런트가 현재 화면에 필요한 REST
API를 다시 조회해야 한다.

SSE 엔드포인트는 WASSUB access token을 `Authorization: Bearer` 헤더로
요구한다. 브라우저 네이티브 `EventSource`는 이 헤더를 설정할 수 없다.
백엔드는 단일 인스턴스의 인메모리 emitter registry를 사용하며 이벤트 ID,
`Last-Event-ID`와 replay 저장소는 제공하지 않는다.

## Decision

### 연결과 이벤트 배포

- 대시보드에만 `WorkspaceSseProvider`를 마운트한다.
- 활성 워크스페이스당 fetch 기반 SSE 연결 하나를 생성한다.
- `@microsoft/fetch-event-source`를 사용하고 네이티브 `EventSource`와 직접
  `ReadableStream` 파싱은 사용하지 않는다.
- Provider는 이벤트 타입별 구독 함수를 제공한다. 이벤트는 지속 화면 상태로
  저장하지 않고 등록된 구독자에게 즉시 전달한다.
- 공용 Provider는 Jira `boardId`의 의미나 갱신할 REST API를 알지 않는다.
- `connected`, 하트비트와 구독자가 없는 미래 이벤트 타입은 무시한다.
- 공통 envelope의 `type`, `workspaceId`, `occurredAt`, `data`와 Jira payload의
  `boardId`, `action`을 직접 작성한 타입 가드로 검증한다.

### Jira 보드 상태 공유

- `JiraDashboardProvider`가 `useJiraDashboard()`를 한 번만 실행한다.
- 축약 위젯과 일반 상세 모달은 같은 보드 데이터, 보드 선택 상태, 폴링,
  transition과 갱신 함수를 Context로 공유한다.
- Context hook을 Provider 밖에서 사용하면 개발 오류를 발생시킨다.
- 상세 모달을 닫아도 보드 데이터는 Provider에 유지한다. 다시 열 때 보드 API를
  추가 호출하지 않는다.
- 선택 이슈 키와 `GET /issues/{issueKey}/detail` 결과는 상세 컴포넌트 로컬
  상태로 유지하고 모달을 닫으면 초기화한다.
- `jira.board.updated`는 `my-work`와 `due-issues`만 갱신하며 이슈 상세는
  갱신하지 않는다. 이슈 상세 실시간 갱신은 미래 `jira.issue.updated` 계약의
  범위다.

### 갱신 조정과 최종 정합성

- 이벤트의 `workspaceId`와 현재 워크스페이스, `data.boardId`와 현재 선택 보드가
  모두 일치할 때만 Jira 갱신을 예약한다.
- 같은 보드의 연속 SSE 이벤트는 250ms 동안 병합한다.
- SSE, 30초 폴링과 탭 활성화 갱신은 같은 `refresh()` 진입점을 사용한다.
- 조회 또는 transition이 진행 중이면 요청을 추가 실행하지 않고
  `pendingRefresh` boolean을 설정한다.
- 진행 중 작업 완료 후 pending을 지우고 후속 조회를 한 번만 실행한다. 후속
  조회 중 실제 새 신호가 온 경우에만 다시 pending을 설정한다.
- transition 중 도착한 SSE 이벤트는 pending으로 합치고 transition 응답 카드를
  반영해 잠금을 해제한 뒤 비동기 조회한다. transition 성공 경로에서 같은
  보드를 별도로 동기 재조회하지 않는다.
- 탭이 다시 활성화되면 SSE 라이브러리의 재연결과 별개로 Jira 보드를 한 번
  조회한다. replay가 없는 비활성 구간의 누락을 즉시 보완한다.
- SSE 연결 성공 여부와 무관하게 기존 30초 폴링을 상시 유지한다.

### 인증, 재연결과 오류

- REST와 SSE는 동일한 access-token 갱신 함수를 공유한다. 동시 401은 하나의
  refresh 요청으로 합친다.
- SSE 401은 토큰을 한 번 갱신하고 최신 access token으로 재연결한다. 갱신 후
  다시 401이거나 갱신에 실패하면 인증을 초기화하고 로그인으로 이동한다.
- 403과 404는 재시도해도 복구되지 않는 워크스페이스 오류로 보고 자동 재연결을
  중단한다. 전용 안내 UI는 이번 범위에서 추가하지 않는다.
- 429, 네트워크 오류와 5xx는 최대 30초의 지수 백오프로 재연결한다.
- 일반 SSE 단절은 Jira 위젯 오류로 표시하지 않는다. REST 실패만 기존 Jira
  오류 상태를 변경한다.
- 연결 상태는 `idle`, `connecting`, `connected`, `recovering`, `stopped`로
  업무 이벤트와 분리해 Provider 내부에서 관리한다.
- access token, refresh token과 Authorization 헤더는 개발 환경을 포함해
  로그에 기록하지 않는다.

### 현재 운영 전제와 제외 범위

- 워크스페이스와 백엔드는 각각 하나라고 상정한다. 워크스페이스 전환과 서버
  증설 대응은 이번 범위에서 구현하지 않는다.
- 여러 브라우저 탭은 각각 연결하고 각 탭 내부의 debounce만 적용한다.
- 이벤트 ID, replay, `BroadcastChannel`과 탭 대표 연결 선출은 고려하지 않는다.
- 보드 변경·로그아웃별 debounce timer 정밀 정리는 이번 범위에서 제외한다.
- 403·404 전용 복구 화면과 GitLab·Jenkins 이벤트 화면 처리는 제외한다.

## Rationale

- SSE를 무효화 신호로만 사용하면 REST 응답을 화면 데이터의 source of truth로
  유지하면서 변경 지연을 줄일 수 있다.
- 워크스페이스 연결을 공용 계층에 두면 향후 다른 도구 이벤트를 동일 채널에
  추가해도 Jira가 전송 계층을 소유하지 않는다.
- Jira 상태를 한 번만 생성하면 SSE 연결뿐 아니라 보드 REST 조회와 30초
  폴링의 중복도 제거된다.
- boolean pending과 debounce는 이벤트 발생 횟수를 그대로 API 호출 횟수로
  바꾸지 않으면서 최신 상태로 수렴시킨다.
- replay 없는 단일 인스턴스 SSE는 전달 보장이 아니므로 폴링과 탭 복귀 조회가
  최종 정합성 안전망으로 필요하다.

## Alternatives Considered

- 네이티브 `EventSource`: Bearer 헤더를 보낼 수 없어 제외했다.
- Jira 훅마다 SSE 연결: 축약·상세에서 연결과 REST 호출이 중복되어 제외했다.
- SSE payload로 화면 직접 갱신: payload가 전체 보드 계약이 아니며 화면별
  필터와 캐시 정합성을 프런트가 재구현해야 해 제외했다.
- SSE 성공 시 폴링 중단: 연결 중 유실을 복구할 replay가 없어 제외했다.
- 이벤트마다 즉시 REST 조회: 웹훅과 SWR 이벤트가 몰릴 때 불필요한 호출이
  증가해 debounce와 pending 병합을 선택했다.
- 이벤트 ID 기반 중복 제거: 백엔드가 ID를 발행하지 않고 이번 범위에서 ID를
  도입하지 않기로 해 제외했다.
- 탭 간 SSE 공유: 대표 탭 선출과 탭 생명주기 복잡도가 현재 이점보다 커
  제외했다.

## Consequences And Follow-ups

- 403·404가 발생하면 SSE는 중단되지만 별도 워크스페이스 복구 UI는 없다.
- 이벤트 replay가 없으므로 백그라운드 탭과 네트워크 단절 중 변경은 탭 복귀
  조회 또는 30초 폴링으로 복구한다.
- 현재 debounce timer는 보드 변경·로그아웃마다 별도 정리하지 않는다. 실행
  시점의 현재 보드와 abort된 요청 경계가 잘못된 화면 적용을 막는다.
- 이슈 상세 실시간 갱신이 필요하면 `jira.issue.updated` 스키마와 별도 갱신
  정책을 먼저 확정한다.

## Agent Guidance

- 위젯 컴포넌트에서 `useJiraDashboard()`를 직접 다시 실행하지 않는다.
- 서비스 설정 화면에 SSE Provider를 올리지 않는다.
- `jira.board.updated`로 이슈 상세 API를 호출하지 않는다.
- SSE 성공을 이유로 30초 폴링을 제거하지 않는다.
- 공용 SSE 계층에 Jira REST 호출이나 보드 선택 로직을 넣지 않는다.
- 토큰이나 Authorization 헤더를 진단 로그에 추가하지 않는다.
- 이벤트 ID나 replay가 있는 것처럼 중복 제거 또는 전달 보장을 가정하지 않는다.
