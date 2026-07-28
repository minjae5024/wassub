# 003. Jira·GitLab 위젯 조건부 렌더링 병합 충돌

## Summary

Jira 위젯 브랜치와 GitLab 위젯 브랜치가
`src/features/dashboard/components/DashboardWidgets.tsx`의 동일한 기본 콘텐츠
렌더링 구간을 각각 서비스 전용
조건문으로 교체하면서 Git 병합 충돌이 발생했다.

충돌 자체는 Jira 조건을 먼저 검사하고 GitLab 조건을 그다음 검사하는 하나의
조건문으로 합치면 해소할 수 있었다. 그러나 이 방식은 새 서비스가 추가될
때마다 같은 공용 JSX를 다시 수정해야 하므로 충돌이 반복될 수 있었다. 최종적으로
공통 레이아웃과 서비스별 콘텐츠를 렌더러 슬롯으로 분리해 구조적인 원인까지
해결했다.

관련 작업은 다음과 같다.

- Jira: `S15P11A502-27`
- GitLab: `S15P11A502-32`
- 렌더러 분리 커밋: `224859e`
- 구조 결정: [002. Dashboard Widget Renderer Slots](../decisions/002-dashboard-widget-renderer-slots.md)

## Symptoms

두 기능 브랜치는 같은 기본 코드에서 출발했다.

```tsx
return <DefaultWidget />;
```

Jira 브랜치는 같은 위치를 Jira 우선 조건으로 변경했다.

```tsx
return widget.id === "jira" ? (
  <JiraDashboard />
) : (
  <DefaultWidget />
);
```

GitLab 브랜치는 같은 위치를 GitLab 우선 조건으로 변경했다.

```tsx
return widget.id === "gitlab" ? (
  <GitLabDashboard />
) : (
  <DefaultWidget />
);
```

한 브랜치를 다른 브랜치 또는 `develop`에 병합하면 Git은 다음 두 변경 중 어느
것을 유지해야 하는지 판단할 수 없었다.

```text
[현재 브랜치]
Jira 조건 → 기본 콘텐츠
[구분선]
GitLab 조건 → 기본 콘텐츠
[병합 브랜치: feature/S15P11A502-32-gitlab-dashboard-components]
```

이 문제는 두 브랜치가 같은 파일을 수정했다는 사실만으로 발생한 것이 아니다.
두 변경이 **동일한 기존 JSX를 삭제하고 서로 다른 조건문으로 대체**했기 때문에
발생했다. 같은 파일이라도 서로 떨어진 구간을 수정했다면 Git이 자동으로 병합할
수 있다.

## Root Cause

### 직접 원인

Jira와 GitLab 구현이 모두
`src/features/dashboard/components/DashboardWidgets.tsx`의 공통 렌더링 분기를
소유했다. 각 브랜치의 관점에서는 자기 서비스 조건과 기본 fallback만 있으면
정상 동작했지만, 병합 관점에서는 두 브랜치가 같은 줄에 대해 서로 다른 최종
상태를 주장했다.

### 구조적 원인

공통 위젯 레이아웃과 서비스별 콘텐츠 선택 책임이 한 컴포넌트에 섞여 있었다.
서비스가 추가될 때마다 다음 중첩 조건문의 중앙 부분을 수정해야 하는 구조였다.

```tsx
widget.id === "jira" ? (
  <JiraDashboard />
) : widget.id === "gitlab" ? (
  <GitLabDashboard />
) : (
  <DefaultWidget />
)
```

이 구조에서는 조건의 작성 순서도 중요하다.

- 구체적인 서비스 조건은 기본 fallback보다 먼저 평가해야 한다.
- Jira 조건의 `else`에서 곧바로 기본 콘텐츠를 반환하면 GitLab 조건에는
  도달하지 못한다.
- 충돌 해결 중 한쪽 조건만 남기면 다른 서비스는 빌드에 성공하더라도 기본
  콘텐츠로 표시될 수 있다.
- 현재처럼 `widget.id`가 서로 배타적인 정확한 값 비교라면 Jira와 GitLab
  조건끼리의 순서는 기능 결과에 영향을 주지 않는다. 중요한 것은 모든 서비스
  조건이 fallback보다 앞에 있고, 각 조건이 보존되는 것이다.

즉, 문제의 핵심은 단순히 “조건문의 순서를 잘못 작성했다”가 아니라 병렬
브랜치가 하나의 공통 조건문을 함께 확장하도록 설계된 것이었다.

## Impact

- Jira 또는 GitLab 브랜치를 병합할 때 수동 충돌 해결이 필요했다.
- 충돌을 한쪽 코드만 선택해 해결하면 반대쪽 위젯 컴포넌트가 표시되지 않았다.
- 조건의 괄호나 fallback 위치를 잘못 합치면 JSX 문법 오류가 발생할 수 있었다.
- 문법과 타입이 정상이어도 특정 서비스가 기본 위젯으로 조용히 대체되는 기능
  회귀가 발생할 수 있었다.
- Notion, Mattermost 등 후속 서비스를 같은 방식으로 추가하면 동일한 공용
  구간의 충돌이 반복될 가능성이 있었다.

서비스별 데이터나 컴포넌트 자체가 손상된 문제는 아니었다. 충돌 범위는 공통
대시보드에서 어느 서비스 컴포넌트를 선택해 렌더링하는지 결정하는 경계였다.

## Diagnosis

다음 순서로 원인을 확인했다.

1. 충돌 마커 양쪽이 모두
   `src/features/dashboard/components/DashboardWidgets.tsx`의 같은 JSX를 기준으로
   하는지 확인한다.
2. Jira 브랜치가 Jira 컴포넌트와 기본 fallback을, GitLab 브랜치가 GitLab
   컴포넌트와 같은 fallback을 추가했는지 비교한다.
3. 두 변경이 상호 배타적인 대안인지, 병합 후 모두 유지해야 하는 서비스
   분기인지 판단한다.
4. 조건을 합친 뒤 Jira, GitLab, 그 외 서비스가 각각 어느 분기로 들어가는지
   확인한다.

당시에는 두 서비스가 모두 대시보드에 표시되어야 했으므로 한쪽 변경을 선택하는
것이 아니라 두 조건을 보존하는 것이 올바른 충돌 해결이었다.

## Fix

### 1. 즉시 충돌 해결

두 서비스 조건을 fallback 앞에 순서대로 배치했다.

```tsx
return widget.id === "jira" ? (
  <JiraDashboard />
) : widget.id === "gitlab" ? (
  <GitLabDashboard />
) : (
  <DefaultWidget />
);
```

이 결과는 다음을 보장한다.

| `widget.id` | 렌더링 결과 |
| --- | --- |
| `jira` | `JiraDashboard` |
| `gitlab` | `GitLabDashboard` |
| 그 외 | `DefaultWidget` |

### 2. 구조적인 해결

중첩 조건문은 임시 해결에 불과하므로, 공통 컴포넌트가 서비스 ID를 직접
판별하지 않도록 렌더러 슬롯 구조로 변경했다.

공통 대시보드는 서비스에 관계없이 같은 인터페이스만 호출한다.

```tsx
<CompactWidgetContent widget={widget} />
```

각 서비스는 자기 feature의 렌더러에서 필요한 슬롯만 등록한다.

```tsx
export const jiraDashboardWidgetRenderer = {
  compact: JiraDashboardWidgetContent,
  detail: JiraDetailWidgetContent,
  detailActions: JiraDashboardWidgetActions,
} satisfies DashboardWidgetRenderer;
```

```tsx
export const gitLabDashboardWidgetRenderer = {
  compact: GitLabDashboardWidgetContent,
  detail: GitLabDetailWidgetContent,
} satisfies DashboardWidgetRenderer;
```

공통 경계는 등록된 `compact`, `detail`, `detailActions`를 선택하고, 등록되지
않은 슬롯에만 기본 렌더러를 사용한다. 따라서 Jira 작업자는
`src/features/jira/`, GitLab 작업자는 `src/features/gitlab/` 안에서 대부분의
변경을 완료할 수 있다.

## Why The Fix Works

조건문을 합친 즉시 해결은 Git이 알 수 없었던 제품 의도, 즉 Jira와 GitLab을
모두 유지해야 한다는 사실을 코드로 명시한다.

렌더러 슬롯을 통한 구조적 해결은 한 단계 더 나아가 다음 책임을 분리한다.

- `src/features/dashboard/components/DashboardWidgets.tsx`: 카드 배치, 확대 모달,
  공통 상호작용
- `src/features/dashboard/components/DashboardWidgetContent.tsx`: 슬롯 조회와 기본
  fallback
- `src/features/dashboard/dashboard-widget-renderers.ts`: 위젯 ID와 서비스
  렌더러의 타입 안전한 연결
- `src/features/<service>/dashboard-widget-renderer.ts`: 서비스별 슬롯 구성
- `src/features/<service>/components/`: 실제 서비스 UI

서비스별 브랜치가 더 이상 공통 JSX의 같은 조건문을 반복해서 수정하지 않으므로
동일한 형태의 병합 충돌 가능성이 줄어든다.

## Regression Check

### 기능 확인

- Jira 위젯에서 Jira 전용 compact 콘텐츠가 표시되는지 확인한다.
- GitLab 위젯에서 GitLab 전용 compact 콘텐츠가 표시되는지 확인한다.
- Jira와 GitLab 상세 화면이 각각 자기 `detail` 슬롯을 사용하는지 확인한다.
- `detailActions`가 없는 서비스에서도 상세 화면이 오류 없이 표시되는지
  확인한다.
- 렌더러가 없는 슬롯은 기본 콘텐츠로 대체되는지 확인한다.

### 구조 확인

- 서비스별 위젯 추가 시
  `src/features/dashboard/components/DashboardWidgets.tsx`에
  `widget.id === ...` 조건을 추가하지 않는다.
- 서비스별 UI와 데이터 변환은 `src/features/<service>/` 안에 둔다.
- 서비스의 `src/features/<service>/dashboard-widget-renderer.ts`에서 필요한 슬롯만
  등록한다.
- 중앙 레지스트리의 `Record<DashboardWidgetId, DashboardWidgetRenderer>`가
  모든 위젯 ID를 빠짐없이 연결하는지 타입 검사로 확인한다.

### 병합 전 확인

- 기능 브랜치를 최신 `develop`과 병합한 뒤 충돌 마커가 남지 않았는지
  `git diff --check`로 확인한다.
- Jira와 GitLab 위젯을 모두 직접 열어 한쪽 분기가 사라지지 않았는지 확인한다.
- 최종 PR 작성 직전에 `pnpm lint`, `pnpm typecheck`, `pnpm build`,
  `pnpm check:agent`를 실행한다.

현재 자동 테스트 도구가 도입되어 있지 않아 서비스별 분기 결과는 수동으로
확인한다. 테스트 도구가 도입되면 각 `DashboardWidgetId`가 기대한 렌더러와
fallback을 선택하는 회귀 테스트를 추가한다.
