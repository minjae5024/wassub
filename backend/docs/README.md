# 문서 인덱스

문서 구조와 작성 규칙은 [`conventions/documentation.md`](conventions/documentation.md)를 참고한다.


| 문서 | 목적 |
| --- | --- |
| [../AGENTS.md](../AGENTS.md) | AI 코딩 진입점, 라우팅 표, 문서 맵 |
| [project-overview.md](project-overview.md) | 기획 배경, 제품 방향, 최종 MVP 목표 |
| [architecture/overview.md](architecture/overview.md) | 패키지/계층 구조, 인증 구조, 의존성, 인프라 제약 |
| [usage.md](usage.md) | 로컬 실행 절차, 종료·초기화, 자주 겪는 문제 |
| [decisions-later.md](decisions-later.md) | 미결정 사항 (백로그 + 보류/조율) |
| [CONTEXT.md](CONTEXT.md) | 도메인 용어집 (이 프로젝트에서 쓰는 용어와 `_Avoid_`) |
| [erd.md](erd.md) | 스키마 다이어그램, 컬럼 상세, Redis 키 |
| [flows/service-authentication.md](flows/service-authentication.md) | 회원가입·로그인·재발급·로그아웃, 보호 엔드포인트 검증 |
| [flows/gitlab-integration.md](flows/gitlab-integration.md) | GitLab OAuth 연동, 외부 토큰 갱신 |
| [flows/notion-integration.md](flows/notion-integration.md) | Notion OAuth 연동, Attempt 쿠키, 401 재시도 |
| [flows/notice-analysis.md](flows/notice-analysis.md) | Mattermost 공지 webhook 수신 → PENDING 저장 → ai 서버 분석 위탁(비동기) → 결과 반영 |


## 규칙 (conventions/)

| 문서 | 목적 |
| --- | --- |
| [conventions/code.md](conventions/code.md) | 백엔드 코딩 컨벤션 (DTO, JPA, Lombok, 예외, 로깅, 응답, 테스트) |
| [conventions/api.md](conventions/api.md) | 엔드포인트 경로 규칙, 에러 식별, Swagger 작성 |
| [conventions/git.md](conventions/git.md) | 브랜치 전략/네이밍, 커밋 메시지, Merge 전략 |
| [conventions/documentation.md](conventions/documentation.md) | 각 문서의 역할·경계·트리거 |
| [templates/](templates/) | ADR/flow/context/decisions-later 작성 형식 |

## 의사결정 기록 (ADR)

중요한 기술 의사결정은 `adr/` 디렉터리에 기록한다. 각 ADR은 맥락·결정·이유·결과를 구분해 작성한다.

| ADR                                                | 제목 | 상태 |
|----------------------------------------------------| --- | --- |
| [0001](adr/0001-authentication-and-oauth-state.md) | JWT 인증 + Spring Security 세션 유지 (MVP) 및 Redis/쿠키 마이그레이션 | 제안 |
| [0002](adr/0002-refresh-token-redis-storage.md) | Refresh Token Redis 저장 | 제안 |
| [0003](adr/0003-notion-oauth-cookie-based-flow.md) | Notion OAuth를 Spring Security 밖에서 직접 구현 (암호화 쿠키 기반) | 제안 |
| [0004](adr/0004-notion-token-refresh-on-401.md) | 만료 시각 대신 401 기반 Notion 토큰 갱신 | 제안 |

## 추가 문서

내용이 생겼을 때만 문서를 추가한다 (지연 생성 — [`../AGENTS.md`](../AGENTS.md) 참조).
