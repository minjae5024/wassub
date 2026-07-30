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
- `detailActions`: 상세 화면 하단의 서비스별 액션
- `detailNavigation`: 상세 화면 상단의 서비스별 외부 이동 링크
- `expandable`: `false`이면 카드의 확장 클릭·키보드 트리거를 제거한다. 내부 링크나 버튼을 직접 조작하는 위젯에 사용한다.

중앙 레지스트리는 모든 `DashboardWidgetId`를 한 번만 선언한다. 각 서비스는
`src/features/<service>/dashboard-widget-renderer.ts`에서 자기 슬롯만 구성한다.
등록하지 않은 슬롯은 대시보드 feature의 기본 렌더러를 사용한다.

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

## Alternatives Considered

- `src/features/dashboard/components/DashboardWidgets.tsx`의 중첩 조건문: 서비스
  추가 시 같은 구간을 계속 수정하므로 병렬 작업 충돌이 반복된다.
- 중앙 레지스트리에 서비스 컴포넌트를 직접 추가: 공통 JSX 충돌은 줄지만
  서비스 브랜치들이 하나의 등록 파일을 다시 공유하게 된다.

## Agent Guidance

서비스별 위젯 화면을 추가할 때
`src/features/dashboard/components/DashboardWidgets.tsx`나 중앙 레지스트리의
서비스 목록을 수정하지 않는다. 서비스의
`src/features/<service>/dashboard-widget-renderer.ts`에서 필요한 슬롯을 연결하고,
실제 UI와 데이터 변환은 해당 feature 내부에 둔다.
