# 문서 인덱스

이 디렉터리는 프로젝트의 모든 문서를 Markdown으로 관리한다. 문서 구조와 작성 규칙은 [`documentation.md`](documentation.md)를 참고한다.

## 시작하기

| 문서 | 목적 |
| --- | --- |
| [project-overview.md](project-overview.md) | 기획 배경, 제약 조건, 4대 핵심 기능 |
| [project-context.md](project-context.md) | 문제 정의, 제품 방향, 초기 모듈 경계, 보안 원칙 |
| [code-conventions.md](code-conventions.md) | 백엔드 코딩 컨벤션 (DTO, Lombok, 예외, 로깅, 인증) |

## 협업 규칙

| 문서 | 목적 |
| --- | --- |
| [git-strategy.md](git-strategy.md) | 브랜치 전략, Merge 전략, 브랜치 네이밍 규칙 |
| [commit-convention.md](commit-convention.md) | 커밋 prefix, 메시지 포맷 |
| [pull-request.md](pull-request.md) | PR 생성 기준, 제목, 템플릿, Merge 조건 |
| [documentation.md](documentation.md) | 문서 디렉터리 구조와 작성 규칙 |

## 의사결정 기록 (ADR)

중요한 기술 의사결정은 `adr/` 디렉터리에 기록한다. 각 ADR은 맥락·결정·이유·결과를 구분해 작성한다.

| ADR | 제목 | 상태 |
| --- | --- | --- |
| [0001](adr/0001-initial-project-baseline.md) | 초기 프로젝트 기준 기술 스택 | 승인 |
| [0002](adr/0002-product-scope-and-integration-boundary.md) | 통합 워크스페이스 범위와 연동 경계 | 제안 |
| [0003](adr/0003-authentication-and-oauth-state.md) | JWT 무상태 인증과 Redis 기반 OAuth 상태 저장 | 제안 |

## 작성 예정

요구사항 확정에 따라 아래 문서를 추가한다.

- `ARCHITECTURE.md`: 시스템 구조와 모듈 구성
- `RUNBOOK.md`: 개발 환경 설정, 실행·배포 방법
- `API.md`: API 명세 또는 Swagger/OpenAPI 링크
- `ERD.md`: ERD 및 테이블 설명
- `TROUBLESHOOTING.md`: 문제 원인, 해결 과정, 재발 방지
