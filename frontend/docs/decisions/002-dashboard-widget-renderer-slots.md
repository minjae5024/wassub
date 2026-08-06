# 002. Dashboard Widget Renderer Slots

## Status

Accepted

## Context

서비스별 대시보드 작업이
`src/features/dashboard/components/DashboardWidgets.tsx`의 같은 조건부 렌더링
구간을 각각 수정하면서 Jira와 GitLab처럼 서로 다른 기능 브랜치 사이에도
충돌이 발생했다. 작은 위젯 카드, 상세 화면, 상세 화면 액션을 서비스별로
확장하면서 공통 드래그 및 모달 구조는 유지할 수 있는 경계가 필요하다.

## Decision

대시보드 위젯은 다음 렌더러 슬롯을 사용한다.

- `compact`: 대시보드의 작은 위젯 카드 본문
- `detail`: 위젯을 확장했을 때 표시하는 상세 본문
- `issuePreview`: 축약 위젯의 항목을 직접 선택했을 때 전체 상세 대신 표시하는
  항목 전용 팝업 본문
- `detailActions`: 상세 화면 하단의 서비스별 액션
- `detailNavigation`: 상세 화면 상단의 서비스별 외부 이동 링크
- `expandable`: `false`이면 카드의 확장 클릭·키보드 트리거를 제거한다. 내부 링크나 버튼을 직접 조작하는 위젯에 사용한다.
- `detailModal`: 서비스 상세 화면이 공통 모달의 패널 크기, 헤더 여백,
  본문 overflow와 여백을 선언한다.

`detailModal`은 서비스 ID를 공통 모달에서 직접 비교하는 조건문을 대신한다.
설정하지 않은 위젯은 기존 전체 크기 패널과 본문 스크롤 기본값을 사용한다.
설정한 위젯만 다음 세 영역을 독립적으로 조정한다.

- `panelClassName`: 최대 너비와 viewport 기준 높이
- `headerClassName`: 상세 헤더의 padding
- `bodyClassName`: 상세 본문의 padding 및 overflow 소유권

본문 콘텐츠의 실제 내부 스크롤 구조는 각 서비스의 `detail` 렌더러가
책임진다. 공통 모달은 서비스가 선언한 외부 제약만 적용한다.

중앙 레지스트리는 모든 `DashboardWidgetId`를 한 번만 선언한다. 각 서비스는
`src/features/<service>/dashboard-widget-renderer.ts`에서 자기 슬롯만 구성한다.
등록하지 않은 슬롯은 대시보드 feature의 기본 렌더러를 사용한다.

`compact`가 `onOpenIssue(issueKey)`를 호출하면 공통 대시보드는 해당 서비스의
`issuePreview` 등록 여부를 확인한다. 슬롯이 있으면 위젯 전체 상세를 열지 않고
작은 공통 팝업 안에 preview만 렌더링한다. 슬롯이 없으면 기존처럼 일반 상세
화면으로 진입한다. 공통 팝업은 backdrop, body scroll 잠금, 닫기 버튼과 Escape
처리만 소유하고 실제 데이터 조회와 항목 UI는 서비스 feature가 책임진다.

외부 서비스의 실제 이동 주소가 API 응답으로 결정되는 경우에는
`detailNavigation` 슬롯에서 조회·로딩·오류 상태를 처리한다. 공통 대시보드
컴포넌트에는 서비스별 URL이나 조건문을 추가하지 않는다.

## Rationale

- 공통 위젯 레이아웃과 서비스별 콘텐츠의 책임을 분리한다.
- 서비스 브랜치가
  `src/features/dashboard/components/DashboardWidgets.tsx`의 동일한 JSX를 수정하지
  않게 한다.
- 서비스별 변경을 각 feature 폴더 안에 유지한다.
- 미구현 서비스는 기본 콘텐츠를 사용해 점진적으로 통합할 수 있다.
- Jira처럼 고정 높이 모달 안에서 여러 내부 영역이 각각 스크롤되는 화면과,
  Notion처럼 본문 전체 스크롤이 필요한 화면을 공통 컴포넌트의 서비스별
  조건문 없이 함께 지원한다.
- 축약 위젯의 항목 미리보기가 필요한 서비스를 ID 조건문 없이 추가할 수 있다.

## Alternatives Considered

- `src/features/dashboard/components/DashboardWidgets.tsx`의 중첩 조건문: 서비스
  추가 시 같은 구간을 계속 수정하므로 병렬 작업 충돌이 반복된다.
- 중앙 레지스트리에 서비스 컴포넌트를 직접 추가: 공통 JSX 충돌은 줄지만
  서비스 브랜치들이 하나의 등록 파일을 다시 공유하게 된다.
- `src/features/dashboard/components/DashboardWidgets.tsx`에서 `widget.id`로
  크기와 overflow를 분기: 빠르지만
  서비스가 늘 때 공통 컴포넌트 조건문과 병렬 브랜치 충돌이 다시 증가해
  제외했다.

## Agent Guidance

서비스별 위젯 화면을 추가할 때
`src/features/dashboard/components/DashboardWidgets.tsx`나 중앙 레지스트리의
서비스 목록을 수정하지 않는다. 서비스의
`src/features/<service>/dashboard-widget-renderer.ts`에서 필요한 슬롯을 연결하고,
실제 UI와 데이터 변환은 해당 feature 내부에 둔다.

서비스 상세 모달의 크기나 스크롤 소유권이 기본값과 다르면
`src/features/<service>/dashboard-widget-renderer.ts`의 `detailModal`에
선언한다. 공통 모달에
서비스 ID 조건문을 추가하지 않는다. `bodyClassName`을 `overflow-hidden`으로
설정한 서비스는 상세 렌더러 최상위부터 모든 중간 flex/grid 자식에
`min-h-0`을 전달하고 실제 스크롤 영역을 명시해야 한다.

축약 위젯 항목을 전체 상세와 분리하려면 `issuePreview`를 등록하고 `compact`에서
`onOpenIssue`를 호출한다. preview 컴포넌트는 전달받은 `initialIssueKey`로 필요한
상세 데이터만 조회해야 하며 목록 API를 다시 호출하지 않는다.
