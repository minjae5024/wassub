# Pull Request 규칙

## PR 생성 기준

- Jira 이슈 하나당 PR 하나를 원칙으로 한다.
- 기능 범위가 크면 Jira Task와 PR을 나눈다.
- 리뷰가 가능한 상태가 되면 PR을 생성하고 이슈를 `IN REVIEW`로 변경한다.

## PR 제목

```
[S15P11A502-23] OAuth 로그인 구현
```

## PR Template

```markdown
## 관련 Issue
- Closes S15P11A502-23

## 작업 내용
- 구현한 기능 또는 수정한 문제를 작성합니다.

## 주요 변경 사항
- 변경된 API, DB, 화면, 설정 등을 작성합니다.

## 테스트
- [ ] 단위 테스트 통과
- [ ] 빌드 통과
- [ ] 린트 통과
- [ ] 수동 테스트 완료

## 스크린샷 / 요청·응답 예시
<!-- 필요 시 첨부 -->

## 기타
<!-- 후속 작업, 주의사항, 추가 설명 -->
```

## Merge 조건

아래 조건을 모두 만족해야 병합한다.

- 담당 파트장의 리뷰 및 승인 완료
- CI 성공
- Conflict 없음
- 최소 단위 테스트 통과
- 필요 문서 갱신 완료

> 병합은 [git-strategy.md](git-strategy.md)의 Merge Commit 방식을 따른다.

## 관련 문서

- [git-strategy.md](git-strategy.md): 브랜치와 Merge 전략
- [commit-convention.md](commit-convention.md): 커밋 메시지 규칙
