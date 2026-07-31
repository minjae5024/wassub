# 005. GitLab Views Dashboard Integration

## Status

Accepted

## Context

GitLab 위젯은 개인 MR과 팀 MR 흐름을 실제 Views API로 표시한다. 팀 전체 MR
개별 목록 API는 없고, 팀 endpoint는 집계와 오래된 MR 최대 5건만 제공한다.
승인과 파이프라인 데이터도 아직 제공하지 않는다.

## Decision

- 서비스 layout의 활성 워크스페이스 Provider가 첫 non-readonly 워크스페이스를
  선택한다.
- compact와 상세 개인 MR은 Views my-work 응답을 사용한다.
- 작성자가 현재 GitLab 사용자이면 "내가 등록", 아니면 "내 리뷰"로 분류한다.
- 상세 필터의 전체는 팀 전체가 아니라 "내 차례 전체"다.
- 팀 영역은 Views merge-requests의 집계와 오래된 MR 요약만 표시한다.
- 개인 MR은 생성 후 24시간이 지나면 강조한다.
- `IN_PROGRESS`는 "확인 중"으로 표시한다.
- 제목에서 첫 Jira 키를 추출하고 추가 키는 `+N`으로 표시한다.
- 승인 UI는 제거한다.
- 운영 파이프라인은 "API 연결 예정"으로 표시하고 mock은 preview에서만 쓴다.
- activity, 팀원, repository 상세 섹션은 표시하지 않는다.
- repository의 프로젝트 URL은 상단 GitLab 이동 버튼에만 사용한다.
- 401 갱신 실패와 409 OAuth 오류는 재로그인을 안내한다.

## Rationale

- 존재하지 않는 팀 전체 목록을 추측하지 않는다.
- 서버가 계산한 개인 범위와 reason을 보존한다.
- mock 파이프라인을 실제 CI 결과로 오인하지 않게 한다.
- 워크스페이스 선택을 중앙화해 이후 다중 워크스페이스에 대응한다.

## Alternatives Considered

- 오래된 MR 요약을 팀 전체 목록으로 사용: 최대 5건이며 상세 필드가 부족하다.
- `updatedAt`으로 24시간 경과를 판정: 생성 후 경과와 의미가 달라 제외했다.
- 운영 화면에 파이프라인 mock 유지: 실제 결과로 오인될 수 있어 제외했다.

## Agent Guidance

- API 응답은 `src/features/gitlab/api/gitlab-views-api.ts`에서 검증한다.
- enum이나 응답 계약이 바뀌면 parser와 화면 mapper를 함께 갱신한다.
- 팀 전체 MR 상세 목록은 backend 계약이 추가되기 전까지 만들지 않는다.
- activity와 repository 상세 UI를 다시 추가하려면 제품 범위를 먼저 확정한다.
