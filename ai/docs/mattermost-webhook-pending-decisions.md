# Mattermost Outgoing Webhook 통합 리팩토링 — 미정 사항

> **문서 성격**: 이 문서는 구현 시작 전에 결정해야 했던 사항을 모은 것이다. 결정이 끝난 항목은
> 여기 남기지 않고 [`mattermost-webhook-confirmed-decisions.md`](mattermost-webhook-confirmed-decisions.md)로
> 옮긴다.

## 현재 상태

이 문서에 있던 모든 항목(ADR/flow 문서명/PUBLIC_PATHS·.env 정리/계층분리/실패 케이스 상태값,
비동기 트리거 방식, 봇·채널 필터링 대체 방식, backend↔ai 통신 규격, `BackgroundTasks` 구조,
요청 스키마, 인증 위치, pytest 재편, 의존성 정리, 이름 통일 체크리스트, 비동기 테스트 전략)은
결정이 끝나 `mattermost-webhook-confirmed-decisions.md`에 전부 반영되어 있다. 현재 미정 사항 없음.

그 확정 사항들은 2026-07-30에 실제 구현까지 완료됐다 — 코드 기준 현재 동작은
[ADR-0002](adr/0002-backend-receives-mattermost-webhook.md)와
[`flows/notice-analysis.md`](flows/notice-analysis.md)를 참조한다.

## 참고 문서 경로

- 확정 사항: `mattermost-webhook-confirmed-decisions.md`
- 구현 기록: `notice-analysis-implementation-log.md`
