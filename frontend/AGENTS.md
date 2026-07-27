# AGENTS.md

## Project Overview

- 프로젝트: WASSUB
- 목적: Jira, GitLab, Notion, Mattermost에 흩어진 팀 작업 정보를 한 화면에서 제공
- 주요 사용자: SSAFY 교육생
- 기술: Next.js 16, React 19, TypeScript 5, Tailwind CSS 4
- 패키지 매니저: pnpm 11.9

제품 목표, 주요 기능, 사용자 흐름은 `README.md`를 기준으로 한다. 설치되지 않은 도구를 사용할 수 있다고 가정하지 않으며 실제 의존성과 명령은 `package.json`을 기준으로 확인한다.

## Core Rules

- 기존 Next.js, React, TypeScript, pnpm 구성과 디렉터리 방향을 보존한다.
- 변경은 사용자가 요청한 동작과 필요한 검증으로 한정한다.
- 기존 도구로 해결할 수 있으면 새 프레임워크, 패키지 매니저, 상태 관리 도구 또는 UI 라이브러리를 추가하지 않는다.
- 의존성 추가 전 목적, 대안, 번들 및 유지보수 영향을 확인한다.
- 사용자 작업과 무관한 기존 변경을 되돌리거나 덮어쓰지 않는다.
- `temp_`, `_new`, `_old`, `_backup`, `_fix`, `*.bak` 형태의 임시 파일을 남기지 않는다.
- `.next/`, `out/`, `build/`, `node_modules/`를 직접 편집하지 않는다.
- 비밀값을 코드, 브라우저 번들, 로그 또는 오류 메시지에 노출하지 않는다. 브라우저에 공개 가능한 환경 변수만 `NEXT_PUBLIC_` 접두사를 사용한다.
- 문서와 실제 설정이 다르면 코드와 설정을 먼저 확인하고 차이 및 문서 갱신 필요성을 보고한다.

## Source Of Truth And Analysis Order

분석, 설명, 온보딩 또는 구조 변경 전에 작업과 관련된 자료를 다음 순서로 확인한다.

1. `README.md` — 제품 목표, 기능, 실행 방법
2. `AGENTS.md` — Agent 작업 계약
3. `package.json` — 실제 의존성 및 명령
4. `next.config.ts`, `tsconfig.json`, `eslint.config.mjs` — 프레임워크 설정
5. `docs/decisions/` — 관련 아키텍처 결정
6. `docs/conventions/coding.md` — 상세 코딩 및 배치 규칙
7. `docs/domain/glossary.md` — 도메인 용어
8. `docs/failures/` — 유사 장애와 회귀 방지 기록
9. 변경 대상과 인접한 `src/` 코드 및 테스트

## Architecture Invariants

상세 규칙은 `docs/conventions/coding.md`를 따른다. 다음 경계는 항상 유지한다.

- `src/app/`의 page와 layout은 라우팅, 데이터 연결, 화면 조립을 담당한다.
- 서비스 고유 기능과 API 호출은 `src/features/<service>/`에 둔다.
- 여러 feature가 공유하는 범용 HTTP 기반 코드만 `src/lib/api/`에 둔다.
- 서버 전용 코드는 `*.server.ts` 또는 `server/`로 구분하고 Client Component에서 import하지 않는다.
- 외부 API 응답 타입, 도메인 모델, 화면 표시 모델을 필요에 따라 분리한다.
- 외부 응답은 feature의 API 또는 mapper 경계에서 검증하고 변환한다.
- Client Component는 상호작용이 필요한 가장 작은 경계에만 사용한다.
- 공용 컴포넌트는 실제 두 곳 이상에서 사용되거나 명확한 디자인 시스템 요소일 때만 이동한다.
- 외부 연동 화면은 로딩, 빈 결과, 권한 부족, 인증 만료, 네트워크 오류 상태를 처리한다.
- 폴더와 코드 표기는 공식 명칭에 맞춰 `mattermost`로 통일한다.

## Knowledge Store

- `docs/decisions/`: 라우팅, 인증, 상태 관리, API 경계, 디자인 시스템 등 이후 작업에 영향을 주는 결정
- `docs/failures/`: 재현 가능한 장애의 원인, 영향, 수정 및 회귀 검사
- `docs/conventions/coding.md`: 상세 아키텍처, TypeScript, React, 접근성 및 패키지 규칙
- `docs/domain/glossary.md`: 제품과 외부 서비스 용어

비자명한 구조 결정에는 ADR을 추가하거나 기존 ADR을 인용한다. 재현 가능한 버그 수정은 failure 문서에 기록한다. 단순 문구나 국소 스타일 변경에는 불필요한 문서를 만들지 않는다. 관련 문서를 갱신하지 않았다면 완료 보고에서 이유를 설명한다.

## Commands

```powershell
pnpm dev
pnpm lint
pnpm typecheck
pnpm build
pnpm check
pnpm check:agent
```

`pnpm lint`와 `pnpm typecheck`는 작업 중 반복 실행하지 않고, 최종 PR 작성 직전에 각각 한 번만 실행한다.

테스트 도구가 도입되면 변경 범위에 맞는 테스트와 전체 `pnpm test`를 완료 게이트에 추가한다. 팀 합의 전에는 테스트 프레임워크나 Zod를 임의로 추가하지 않는다.

## Git Rules

- 브랜치 전략, 네이밍, commit 및 PR 규칙은 `docs/conventions/git.md`를 따른다.
- 사용자가 요청하지 않은 브랜치 생성, 커밋, push, PR 생성은 하지 않는다.
- 일반 작업 브랜치는 `develop`에서 분기하고 작업 성격에 맞는 prefix와 Jira 이슈 키를 포함한다.
- 커밋 메시지는 `<type>: [<JIRA-KEY>] <변경 내용>` 형식을 사용한다.
- 커밋 전 `git status`와 staged diff를 확인한다.
- `main`, `develop` 또는 보호 브랜치에 직접 push하지 않는다.
- 생성물, 비밀값, 임시 파일이 staged되지 않았는지 확인한다.

## Completion Criteria

- 요청한 사용자 동작이 구현되었고 범위 밖 동작을 바꾸지 않았다.
- 최종 PR 작성 직전에 한 번 실행한 lint와 타입 검사, 그리고 적용 가능한 build와 테스트가 통과했다.
- 변경 범위에 맞게 로딩, 오류, 빈 상태와 접근성을 확인했다.
- Server/Client 경계와 외부 API 데이터 검증을 확인했다.
- 임시 파일과 디버그 출력이 남아 있지 않다.
- 필요한 ADR 또는 failure 문서를 기록했다.
- 완료 보고에 변경 내용, 검증 결과, 남은 위험과 실행하지 못한 검증을 포함한다.

