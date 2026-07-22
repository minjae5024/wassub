# 문서화 규칙

## 저장 위치

모든 프로젝트 문서는 `docs/` 디렉터리 안에 Markdown 파일로 관리한다.

```
docs/
├── README.md
├── project-overview.md
├── project-context.md
├── git-strategy.md
├── commit-convention.md
├── pull-request.md
├── code-conventions.md
├── documentation.md
├── ARCHITECTURE.md
├── RUNBOOK.md
├── API.md
├── ERD.md
├── TROUBLESHOOTING.md
└── adr/
    ├── 0001-authentication-and-oauth-state.md
    └── 0002-refresh-token-redis-storage.md
```

## 문서별 역할

| 문서 | 역할 |
| --- | --- |
| `README.md` | 문서 인덱스 |
| `project-overview.md` | 기획 배경, 제약 조건, 핵심 기능 |
| `project-context.md` | 문제 정의, 제품 방향, 초기 모듈 경계, 보안 원칙 |
| `git-strategy.md` | 브랜치 전략, Merge 전략, 브랜치 네이밍 |
| `commit-convention.md` | 커밋 prefix와 메시지 포맷 |
| `pull-request.md` | PR 생성 기준, 제목, 템플릿, Merge 조건 |
| `code-conventions.md` | 백엔드 코딩 컨벤션 |
| `documentation.md` | 문서화 규칙 (이 문서) |
| `ARCHITECTURE.md` | 시스템 구조와 모듈 구성 |
| `RUNBOOK.md` | 개발 환경 설정, 실행·배포 방법 |
| `API.md` | API 명세 또는 Swagger/OpenAPI 링크 |
| `ERD.md` | ERD 및 테이블 설명 |
| `TROUBLESHOOTING.md` | 문제 원인, 해결 과정, 재발 방지 |
| `adr/` | 중요한 기술 의사결정과 근거 |

## ADR 작성 규칙

`adr/` 디렉터리의 파일은 `NNNN-kebab-case-title.md` 형식으로 번호를 매긴다. 각 ADR은 아래 항목을 포함한다.

- **상태**: 승인 / 제안 / 폐기 / 대체
- **결정일**
- **문맥(Context)**: 결정을 내리게 된 배경
- **결정(Decision)**: 무엇을 결정했는지
- **이유/Rationale**: 왜 이 결정을 했는지
- **결과(Consequences)**: 결정으로 인한 영향과 제약
- **후속 결정**: 이후 별도 ADR로 확정할 사항

## 작성 원칙

## 인증·DB 변경 문서화 규칙

회원가입, 로그인, 토큰, CORS, 사용자 스키마처럼 인증과 데이터 저장에 영향을 주는 변경은 코드와 관련 문서를 함께 갱신한다.

### 회원가입 API

- `API.md`: endpoint, 요청 필드, 검증 규칙, 성공 응답, 오류 상태 코드를 기록한다.
- `ARCHITECTURE.md`: Controller → Service → Repository → PasswordEncoder → JWT/Redis 흐름을 기록한다.
- `ERD.md`: `users` 컬럼, 제약조건, 저장하지 않는 검증 전용 필드를 기록한다.
- 프론트에 아직 구현되지 않은 검증 규칙은 현재 프론트 동작이 아니라 백엔드 계약으로 구분한다.

### 비밀번호와 테스트 계정

- 평문 비밀번호와 BCrypt 해시를 문서 본문이나 로그에 함께 기록하지 않는다.
- 테스트 계정 정보는 로컬 전용 계정임을 표시하고 운영 계정과 혼동하지 않도록 한다.
- BCrypt cost factor가 변경되면 `PasswordEncoderConfig`, 테스트 계정 seed 해시, 관련 문서를 함께 검토한다.
- 해시 문자열 비교가 아니라 `PasswordEncoder.matches(rawPassword, encodedPassword)`로 검증한다.

### SQL 실행 위치

- `src/main/resources/schema.sql`의 실행 여부는 `spring.sql.init.mode` 설정으로 판단한다.
- 현재 설정은 `spring.sql.init.mode=never`이므로 해당 파일을 Spring Boot가 자동 실행하지 않는다.
- 로컬 Docker PostgreSQL의 최초 스키마 초기화는 `backend/db/init/01-schema.sql`, 테스트 계정 삽입은 `backend/db/init/02-test-user.sql`이 담당한다.
- PostgreSQL init SQL은 빈 데이터 볼륨에서 최초 1회만 실행되므로 기존 볼륨 적용 방법을 문서에 명시한다.

### 환경변수와 Compose

- 실제 값은 `backend/.env` 또는 배포 환경 Secret으로 관리하고 Git에 커밋하지 않는다.
- `backend/.example.env`에는 환경변수 키와 로컬 예시만 기록한다.
- CORS origin, DB 연결 정보, JWT secret의 환경변수 이름이 `application.yml`과 `backend/compose.yml`에서 일치하는지 확인한다.
- `infra/docker-compose.infra.yml`을 수정하지 않는 작업에서는 backend compose가 로컬 실행용임을 명시한다.

### 문서 갱신 검증

문서 변경 후 다음을 확인한다.

```powershell
rtk rg -n "회원가입|signup|BCrypt|CORS_ALLOWED_ORIGINS|db/init" docs
rtk git diff --check
```

API·스키마·환경설정 변경이 포함된 경우에는 backend 테스트와 빌드도 실행한다.

## 일반 작성 원칙

- 결정·근거·결과를 구분해 읽는 사람이 맥락을 이해할 수 있게 한다.
- 제안 단계의 내용은 상태를 `제안`으로 표시하고, 확정되면 `승인`으로 갱신한다.
- 문서 간 중복을 피하고, 관련 문서는 링크로 연결한다.
- 코드 변경이 문서에 영향을 주면 PR과 함께 문서를 갱신한다.
