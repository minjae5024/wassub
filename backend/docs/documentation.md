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

- 결정·근거·결과를 구분해 읽는 사람이 맥락을 이해할 수 있게 한다.
- 제안 단계의 내용은 상태를 `제안`으로 표시하고, 확정되면 `승인`으로 갱신한다.
- 문서 간 중복을 피하고, 관련 문서는 링크로 연결한다.
- 코드 변경이 문서에 영향을 주면 PR과 함께 문서를 갱신한다.
