# 문서 인덱스

| 문서 | 목적 |
| --- | --- |
| [../AGENTS.md](../AGENTS.md) | AI 코딩 진입점, 라우팅 표, 문서 맵 |
| [architecture/overview.md](architecture/overview.md) | 폴더 구조, 컴포넌트 경계, backend와의 경계, 새 기능 배치 규칙 |
| [usage.md](usage.md) | 로컬 실행 절차, 환경변수, 실행 확인, 자주 겪는 문제 |
| [decisions-later.md](decisions-later.md) | 미결정 사항 (백로그) |
| [flows/notice-analysis.md](flows/notice-analysis.md) | backend로부터 분석 위탁 수신 → GMS 호출 → PATCH 콜백까지 공지 분석 시퀀스 |
| [mattermost-webhook-confirmed-decisions.md](mattermost-webhook-confirmed-decisions.md) | Mattermost webhook 통합 리팩토링 — 확정된 설계 전체 (2026-07-30 구현 완료, 현재 동작은 ADR-0002/flows 우선) |
| [mattermost-webhook-pending-decisions.md](mattermost-webhook-pending-decisions.md) | 위 리팩토링의 미정 사항 (현재는 모두 확정되어 비어 있음) |
| [notice-analysis-implementation-log.md](notice-analysis-implementation-log.md) | 공지 분석 기능 구현 세션 기록(트러블슈팅 등). 방향성은 위 확정 문서가 우선한다 |

## 규칙 (conventions/)

| 문서 | 목적 |
| --- | --- |
| [conventions/code.md](conventions/code.md) | pydantic 스키마, GMS 클라이언트 구조, 로깅, httpx 호출, 테스트 컨벤션 |

## 의사결정 기록 (ADR)

중요한 기술 의사결정은 `adr/` 디렉터리에 기록한다. 각 ADR은 맥락·결정·이유·결과를 구분해 작성한다.

| ADR | 제목 | 상태 |
|---|---|---|
| [0001](adr/0001-standalone-python-service.md) | AI 어시스트를 backend에 내장하지 않고 독립 Python/FastAPI 서비스로 분리 | 승인 (결정 3은 0002로 대체) |
| [0002](adr/0002-backend-receives-mattermost-webhook.md) | Mattermost Outgoing Webhook을 ai 서버가 아니라 backend가 단일 수신 | 승인 |

## 추가 문서

내용이 생겼을 때만 문서를 추가한다 (지연 생성 — [`../AGENTS.md`](../AGENTS.md) 참조).
