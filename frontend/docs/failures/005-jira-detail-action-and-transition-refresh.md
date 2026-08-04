# 005. Jira 상세 중복 이동 버튼과 transition 중복 갱신

## Summary

Jira 상세 헤더에 실제 링크와 더미 이동 버튼이 함께 표시되고, 카드 상태 변경이
후속 보드 재조회를 동기 대기해 카드 조작이 버벅였다.

## Root Cause

- Jira 렌더러는 실제 링크를 `detailActions`에 등록했지만 공통 모달은
  `detailNavigation`이 없을 때 더미 버튼도 항상 렌더링했다.
- transition 성공 후 응답 카드를 반영하고도 `loadBoard()`를 동기 대기했다.
  같은 Jira 변경으로 들어온 SSE도 transition 중 `pendingRefresh`를 설정해
  완료 직후 보드를 다시 조회하므로 동일 변경에 대한 전체 상태 교체가
  중복됐다.

## Impact

- 사용자는 어떤 Jira 이동 버튼이 실제 링크인지 구분하기 어려웠다.
- 카드가 낙관적으로 이동한 뒤 transition 응답, 명시적 보드 재조회와 SSE
  재조회로 반복 렌더링됐다.
- `transitioningIssueKey`가 보드 API 응답까지 유지되어 추가 드래그가 필요 이상
  오래 비활성화됐다.

## Fix

- 실제 Jira 링크를 `detailNavigation` 슬롯에 배치해 공통 더미 대신 하나만
  렌더링한다.
- transition 성공 응답 카드를 반영한 뒤 즉시 성공 처리하고 동기
  `loadBoard()`를 제거한다.
- transition 중 도착한 SSE는 기존 `pendingRefresh`가 비동기로 한 번 처리한다.
  이벤트가 유실되면 기존 30초 폴링이 최종 정합성을 복구한다.

## Regression Check

- Jira 상세 헤더에 `Jira로 이동` 링크가 하나만 렌더링되는지 확인한다.
- 카드 드롭 시 transition 응답 전에는 추가 이동이 잠기고 응답 후 즉시
  해제되는지 확인한다.
- 한 번의 transition에서 프런트가 동기 `my-work`를 추가 호출하지 않고 SSE가
  수신된 경우에만 후속 보드 조회가 발생하는지 네트워크 패널로 확인한다.
