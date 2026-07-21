# Git 전략

## 브랜치 전략

```
main
└── develop
    ├── feature/*
    ├── bugfix/*
    ├── hotfix/*
    ├── docs/*
    └── chore/*
```

| 브랜치 | 목적 |
| --- | --- |
| `main` | 배포 가능한 안정 버전 |
| `develop` | 개발 통합 브랜치 |
| `feature/*` | 신규 기능 개발 |
| `bugfix/*` | 일반 버그 수정 |
| `hotfix/*` | 운영 또는 `main` 기준 긴급 버그 수정 |
| `docs/*` | 문서 변경 |
| `chore/*` | 설정, 의존성, CI 등 유지보수 작업 |

## Merge 전략

- PR은 **Merge Commit 방식**으로 병합한다.
- 기능 단위의 브랜치와 변경 이력을 보존한다.
- 일반 작업은 `develop`으로 병합한다.
- 배포 또는 시연 시 `develop`을 `main`으로 병합한다.
- `hotfix`는 `main` 병합 후 동일 변경을 `develop`에도 반영한다.

## 브랜치 네이밍 규칙

### 형식

```
<type>/<JIRA-KEY>-<short-description>
```

### 예시

```
feature/S15P11A502-23-oauth-login
bugfix/S15P11A502-81-token-expiration
hotfix/S15P11A502-105-login-failure
docs/S15P11A502-17-readme
```

### 규칙

- 브랜치 Prefix를 사용한다.
- Jira 이슈 키를 반드시 포함한다.
- 기능명은 짧고 명확하게 작성한다.
- 영문 소문자와 하이픈(`-`)만 사용한다.

## 관련 문서

- [commit-convention.md](commit-convention.md): 커밋 메시지 규칙
- [pull-request.md](pull-request.md): PR 생성과 병합 조건
