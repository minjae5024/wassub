# 008. GitLab SSE 기반 화면 갱신

## Status

Accepted

## Context

GitLab webhook과 AI 리뷰 완료 이벤트는 워크스페이스 SSE 채널로 전달되지만 화면 전체 데이터를 포함하지 않는다. GitLab은 서로 다른 MR 변경을 같은 `action` 값으로 보낼 수 있고, `my-work` 응답에는 상세 조회에 필요한 SHA가 없다.

## Decision

- SSE는 화면 데이터가 아닌 REST 데이터 무효화 신호로 사용한다.
- `gitlab.merge_request` 수신 시 compact 화면은 `my-work`, 상세 화면은 `my-work`와 `merge-requests`를 다시 조회한다.
- 선택 MR 상세는 갱신된 `merge-requests`의 SHA가 바뀔 때만 새 SHA로 조회한다.
- `gitlab.note`와 `ai.review.completed`는 상세 화면의 `merge-requests`를 갱신하며, 선택 IID와 일치할 때 현재 SHA로 상세를 다시 조회한다.
- AI 리뷰 완료는 `my-work` 분류를 변경하지 않으므로 `my-work`를 갱신하지 않는다.
- 같은 워크스페이스에는 GitLab 프로젝트 하나만 연결하므로 `projectId`는 검증만 하고 필터에는 사용하지 않는다.
- 연속 이벤트는 250ms 동안 병합한다. 진행 중 목록 갱신에 새 요청이 들어오면 완료 후 한 번 더 조회한다.
- SSE가 연결된 적이 있다가 복구되면 목록을 한 번 갱신한다. 최초 연결은 화면의 초기 조회에 맡긴다.
- 백그라운드 갱신 중에는 기존 데이터를 유지한다. 실패하면 간단한 비차단 메시지를 표시하고 다음 갱신 성공 시 제거한다.
- compact 위젯과 상세 화면은 동시에 마운트되지 않으므로 각 화면이 필요한 리소스를 소유한다.

## Consequences

- `my-work` 항목의 SHA는 계속 `merge-requests` 항목을 IID로 결합해 얻는다.
- 이벤트 replay가 없으므로 연결 복구 시 REST 조회가 누락 구간을 보정한다.
- 향후 워크스페이스에 여러 GitLab 프로젝트를 연결하면 `projectId` 필터를 추가해야 한다.

## Agent Guidance

- GitLab SSE의 `action` 값으로 상세 갱신 여부를 분기하지 않는다.
- SSE payload를 기존 화면 데이터에 직접 병합하지 않는다.
- 백그라운드 갱신 실패 시 준비된 데이터를 제거하지 않는다.
