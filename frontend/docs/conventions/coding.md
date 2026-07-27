# Coding Conventions

## Architecture

- `src/app/`의 page와 layout은 라우팅, 데이터 연결, 화면 조립만 담당한다.
- 서비스 고유 기능과 API는 `src/features/<service>/`에 둔다.
- 여러 feature가 공유하는 범용 HTTP transport만 `src/lib/api/`에 둔다.
- 서버 전용 코드는 `*.server.ts` 또는 `server/`로 구분한다.
- API 응답 타입, 도메인 모델, 화면 표시 모델은 필요에 따라 분리한다.
- 공용 컴포넌트는 두 곳 이상에서 사용되거나 디자인 시스템 요소일 때만 `src/components/ui/`로 이동한다.

## Naming

- React 컴포넌트와 타입: `PascalCase`
- 함수와 변수: `camelCase`
- 상수: `UPPER_SNAKE_CASE`
- hook: `use` 접두사
- feature 폴더: 외부 서비스의 공식 명칭을 소문자로 사용한다. Mattermost는 `mattermost`로 표기한다.

## TypeScript

- `strict` 설정을 유지하고 `any` 사용을 피한다.
- 외부 데이터는 타입 단언이 아니라 런타임 검증을 거친다.
- Zod 등 검증 도구는 설치 여부를 확인한 뒤 사용한다.
- 서버와 클라이언트 경계를 넘는 값은 직렬화 가능해야 한다.

## React And Accessibility

- `"use client"`는 상호작용이 필요한 가장 작은 경계에만 사용한다.
- 파생 상태를 중복 저장하거나 렌더링 중 부수 효과를 실행하지 않는다.
- 의미 있는 HTML 요소, label, 키보드 조작, focus 상태를 기본으로 제공한다.
- 외부 연동 화면은 로딩, 빈 결과, 오류, 권한 부족, 인증 만료 상태를 처리한다.

## Package Management

- 패키지 매니저는 pnpm만 사용한다.
- 의존성은 `pnpm add <package>`, 개발 의존성은 `pnpm add -D <package>`로 추가한다.
- 의존성을 추가하면 `pnpm-lock.yaml`을 함께 갱신한다.

## Verification

- `pnpm lint`와 `pnpm typecheck`는 작업 중 반복 실행하지 않고, 최종 PR 작성 직전에 각각 한 번만 실행한다.
- 라우팅, 설정, Server/Client 경계 변경: 위 명령과 `pnpm build`
- 전체 Agent 게이트: `pnpm check:agent`

