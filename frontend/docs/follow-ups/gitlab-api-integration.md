# GitLab Views API 연동 현황

## 화면과 데이터 소스

```text
GET /api/workspaces/{workspaceId}/gitlab/views/my-work
GET /api/workspaces/{workspaceId}/gitlab/views/merge-requests
GET /api/workspaces/{workspaceId}/gitlab/views/merge-requests/{iid}?sha={sha}
GET /api/workspaces/{workspaceId}/gitlab/views/repository
```

- compact: `my-work`로 내가 등록한 MR과 내 리뷰 MR 표시
- 상세 `전체`: `merge-requests.items`의 전체 활성 MR 표시
- 상세 `내가 등록`, `내 리뷰`: `my-work` 사용
- 선택 상세: `iid`와 목록에서 받은 `sha`로 리뷰 코멘트와 CI 상태 조회
- 상단 이동: `repository.project.webUrl` 사용

모든 요청은 활성 워크스페이스 Provider의 동일한 workspace ID를 사용한다.

## 표시 규칙

- 팀 MR은 백엔드가 제공한 `createdAt` 오름차순을 유지한다.
- draft는 목록에서 제외하고 `draftCount`를 안내한다.
- 생성 후 24시간 이상 열린 MR은 `createdAt` 기준으로 강조한다.
- 제목의 첫 Jira 키를 표시하고 추가 키는 `+N`으로 표시한다.
- CI는 선택한 MR 상세에서만 조회한다.
- `sha`가 없으면 상세 API를 호출하지 않고 안내한다.
- 생성 시각이 없으면 24시간 강조를 적용하지 않고 `확인 불가`로 표시한다.
- 작성자, CI 설명 또는 Jenkins 링크가 없으면 해당 필드만 fallback으로 표시하며
  목록 전체를 오류 처리하지 않는다.
- 빈 CI 배열은 `빌드 대기 / 정보 없음`이다.
- CI 대표 상태는 실패, 진행 중, 취소, 성공, 건너뜀, 정보 없음 순으로 정한다.
- 실패 허용 작업은 대표 실패에서 제외한다.
- 코멘트는 일반 텍스트와 줄바꿈만 보존한다.

## 오류 처리

- 400: SHA 누락 또는 프론트 요청 오류
- 401: Refresh Token 갱신 후 재시도, 실패하면 재로그인
- 403: 워크스페이스 권한 없음
- 404: 워크스페이스, MR 또는 SHA 없음
- 409: GitLab 인증 오류, 재로그인
- 429: 잠시 후 재시도
- 502/503: GitLab 또는 인프라 오류

## 남은 제약

- 승인 목록과 승인 완료 여부가 없어 승인 기반 배지는 표시하지 않는다.
- 목록 API에 CI 요약이 없어 선택하지 않은 MR의 CI 상태는 표시하지 않는다.
- draft MR의 개별 정보는 목록 응답에 없다.
- Jenkins 로그 본문은 제공하지 않으므로 실패 상세는 Jenkins 링크에서 확인한다.
