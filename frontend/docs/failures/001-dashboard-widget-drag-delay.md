# 001. 대시보드 위젯 드래그 지연

## Summary

위젯 확대 기능 추가 후 드래그하는 위젯이 포인터를 늦게 따라오는 문제가 발생했다.

## Root Cause

위젯의 hover 효과를 위해 추가한 `transition-transform`이 dnd-kit이 매 프레임 갱신하는 `transform`에도 적용되어 드래그 이동을 보간했다.

## Impact

대시보드에서 이동 핸들로 위젯 순서를 변경할 때 조작 반응이 느리게 느껴졌다. 위젯 확대 및 저장된 순서에는 영향을 주지 않았다.

## Fix

드래그 중에는 인라인 `transition`을 `none`으로 설정하고 hover transition 클래스도 제외했다. 드래그하지 않을 때는 hover와 정렬 애니메이션을 유지한다.

## Regression Check

- 드래그 중 위젯이 포인터를 즉시 따라오는지 수동 확인한다.
- 드래그하지 않을 때 hover 애니메이션이 유지되는지 확인한다.
- 드래그 종료 후 위젯 정렬 애니메이션과 순서 저장이 정상인지 확인한다.
- `pnpm lint`, `pnpm typecheck`, `pnpm check:agent`를 실행한다.
