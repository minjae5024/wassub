# Git 컨벤션

> 브랜치 전략, 네이밍, 커밋 메시지, Merge 전략.
> 이슈 트래커는 **Jira**를 단일 진실 원천으로 사용하며 Jira Key Prefix는 `S15P11A502`로 고정한다.

## 브랜치 전략

```
main
└── develop
    ├── feature/*
    ├── bugfix/*
    ├── hotfix/*
    ├── refactor/*
    ├── test/*
    ├── docs/*
    └── chore/*
```

| 브랜치 | 목적 | 커밋 prefix |
| --- | --- | --- |
| `main` | 배포 가능한 안정 버전 | — |
| `develop` | 개발 통합 브랜치 | — |
| `feature/*` | 신규 기능 개발 | `feat` |
| `bugfix/*` | 일반 버그 수정 | `fix` |
| `hotfix/*` | 운영 또는 `main` 기준 긴급 버그 수정 | `fix` |
| `refactor/*` | 구조 개선 (기능 변경 없음) | `refactor` |
| `test/*` | 테스트 추가/수정 | `test` |
| `docs/*` | 문서 변경 | `docs` |
| `chore/*` | 설정, 의존성, CI 등 유지보수 작업 | `chore` |

## 브랜치 네이밍

### 형식

```
<type>/S15P11A502-<ISSUE-NUMBER>-<short-description>
```

### 예시

```
feature/S15P11A502-23-oauth-login
```

### 규칙

- Prefix 필수 (`feature/`, `bugfix/` 등 상단 표 참조)
- Jira 이슈 키 (`S15P11A502-<ISSUE-NUMBER>`) 필수 포함
- 영문 소문자 및 하이픈(`-`)만 사용

## 커밋 메시지

### 형식

```
<type>: [S15P11A502-<ISSUE-NUMBER>] <변경 내용>
```

### 예시

```
feat: [S15P11A502-23] OAuth 로그인 구현
fix: [S15P11A502-81] 토큰 만료 처리 오류 수정
docs: [S15P11A502-17] 실행 방법 문서 추가
```

### 규칙

- 타입은 상단 브랜치 표의 "커밋 prefix" 열을 따른다.
- Jira Key Prefix는 `S15P11A502`로 고정.
- 1 커밋 1 단일 목적.
- 모호한 메시지 금지 (`수정`, `test`, `WIP` 등).

## Merge 전략

- MR 병합: **Merge Commit 방식** (변경 이력 보존)
- 일반 작업 → `develop` 병합, 배포/시연 → `develop`을 `main`에 병합
- MR 템플릿은 리포 루트 `.gitlab/merge_request_templates/default.md`를 사용한다.
  (GitLab은 리포 루트의 `.gitlab/`만 인식한다.)
