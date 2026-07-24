# 문서 인덱스

이 디렉터리는 프로젝트의 모든 문서를 Markdown으로 관리한다. 문서 구조와 작성 규칙은 [`documentation.md`](documentation.md)를 참고한다.

## 시작하기

## 현재 인증·로컬 인프라 상태

- `POST /auth/signup`은 이름·이메일·비밀번호·비밀번호 확인·약관 동의를 검증한 뒤 BCrypt 비밀번호와 `USER` 권한으로 사용자를 저장하고 AT·RT를 즉시 발급한다.
- 로컬 PostgreSQL과 Redis는 `backend/compose.yml`로 실행한다. 새 PostgreSQL 볼륨에서는 `db/init/01-schema.sql`과 `db/init/02-test-user.sql`이 순서대로 실행된다.
- CORS 허용 origin은 `CORS_ALLOWED_ORIGINS` 환경변수로 관리한다.
- 실행 절차는 [RUNBOOK.md](../RUNBOOK.md), API 계약은 [API.md](API.md), 테이블 구조는 [ERD.md](ERD.md)를 기준으로 한다.

| 문서 | 목적 |
| --- | --- |
| [project-overview.md](project-overview.md) | 기획 배경, 제약 조건, 4대 핵심 기능 |
| [project-context.md](project-context.md) | 문제 정의, 제품 방향, 초기 모듈 경계, 보안 원칙 |
| [code-conventions.md](code-conventions.md) | 백엔드 코딩 컨벤션 (DTO, Lombok, 예외, 로깅, 인증) |
| [ARCHITECTURE.md](ARCHITECTURE.md) | 시스템 구조와 모듈 구성 |
| [API.md](API.md) | API 명세 (Swagger 링크 포함) |
| [ERD.md](ERD.md) | ERD 및 테이블 설명 |
| [notion-oauth-postman-guide.md](notion/notion-oauth-postman-guide.md) | Docker부터 JWT·Notion OAuth·연결 진단까지 수행하는 Postman 실행 가이드 |

## 협업 규칙

| 문서 | 목적 |
| --- | --- |
| [git-strategy.md](git-strategy.md) | 브랜치 전략, Merge 전략, 브랜치 네이밍 규칙 |
| [commit-convention.md](commit-convention.md) | 커밋 prefix, 메시지 포맷 |
| [pull-request.md](pull-request.md) | PR 생성 기준, 제목, 템플릿, Merge 조건 |
| [documentation.md](documentation.md) | 문서 디렉터리 구조와 작성 규칙 |

## 의사결정 기록 (ADR)

중요한 기술 의사결정은 `adr/` 디렉터리에 기록한다. 각 ADR은 맥락·결정·이유·결과를 구분해 작성한다.

| ADR                                                | 제목 | 상태 |
|----------------------------------------------------| --- | --- |
| [0001](adr/0001-authentication-and-oauth-state.md) | JWT 인증 + Spring Security 세션 유지 (MVP) 및 Redis/쿠키 마이그레이션 | 제안 |
| [0002](adr/0002-refresh-token-redis-storage.md) | Refresh Token Redis 저장 | 제안 |

## 추가 문서

요구사항 확정에 따라 아래 문서를 추가한다.

- `../RUNBOOK.md`: 개발 환경 설정, 실행·배포 방법
- `TROUBLESHOOTING.md`: 문제 원인, 해결 과정, 재발 방지
