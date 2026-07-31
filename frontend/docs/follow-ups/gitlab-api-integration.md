# GitLab Views API 연동 현황

## 현재 화면

- compact: 내가 등록한 MR, 내 리뷰가 필요한 MR
- 상세: 내 차례 전체, 내가 등록, 내 리뷰
- 팀 흐름: 열린 MR 집계와 오래된 MR 최대 5건
- 상단 이동: 연동 프로젝트의 GitLab URL

활동, 팀원, repository와 설정 점검은 상세 화면에서 제외했다.

## 데이터 소스

```text
GET /api/workspaces/{workspaceId}/gitlab/views/my-work
GET /api/workspaces/{workspaceId}/gitlab/views/merge-requests
GET /api/workspaces/{workspaceId}/gitlab/views/repository
```

- my-work는 개인 MR 목록에 사용한다.
- merge-requests는 팀 집계와 오래된 MR 요약에 사용한다.
- repository는 프로젝트 이동 URL에만 사용한다.

모든 요청은 활성 워크스페이스 Provider의 동일한 workspace ID를 사용한다.

## 표시 규칙

- 현재 사용자 ID와 작성자 ID가 같으면 작성 MR이다.
- 작성 MR은 리뷰 목록에 중복 표시하지 않는다.
- 생성 후 24시간 이상 열린 개인 MR을 강조한다.
- reason의 `IN_PROGRESS`는 "확인 중"으로 표시한다.
- 제목의 첫 Jira 키를 표시하고 추가 키는 `+N`으로 표시한다.
- 승인 정보는 표시하지 않는다.
- 운영 파이프라인은 "API 연결 예정"으로 표시한다.
- 파이프라인 mock은 컴포넌트 preview에서만 사용한다.

## 오류 처리

- 401: Refresh Token 갱신 후 재시도, 실패하면 재로그인
- 403: 워크스페이스 권한 없음
- 404: Views API 경로 또는 리소스 없음
- 409: GitLab OAuth 인증 만료, 재로그인
- 429: 잠시 후 재시도
- 502/503: GitLab 또는 인프라 오류

## 확인 필요

현재 로컬 backend 브랜치에는 Views controller가 없다. 로컬 실행 시 Views API가
포함된 backend 브랜치를 사용하지 않으면 404가 발생한다.
