# Commit Convention

## Commit Prefix

| Prefix | 의미 |
| --- | --- |
| `feat` | 새로운 기능 |
| `fix` | 버그 수정 |
| `refactor` | 기능 변경 없는 코드 개선 |
| `docs` | 문서 수정 |
| `test` | 테스트 추가 또는 수정 |
| `chore` | 설정, 의존성, 기타 유지보수 |

## Commit Message Format

```
<type>: [<JIRA-KEY>] <변경 내용>
```

### 예시

```
feat: [S15P11A502-23] OAuth 로그인 구현
fix: [S15P11A502-81] 토큰 만료 처리 오류 수정
docs: [S15P11A502-17] 실행 방법 문서 추가
```

## 규칙

- 하나의 커밋은 하나의 목적만 가진다.
- 의미 없는 메시지(`수정`, `test`, `WIP`)는 사용하지 않는다.
- PR 병합 전 불필요한 커밋은 정리한다.

## 관련 문서

- [git-strategy.md](git-strategy.md): 브랜치와 Merge 전략
- [pull-request.md](pull-request.md): PR 단위와 병합 조건
