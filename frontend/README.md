# WASSUB

WASSUB은 SSAFY 교육생이 여러 협업 도구에 흩어진 팀 작업 정보를 하나의 화면에서 확인하고 관리할 수 있도록 돕는 웹 대시보드입니다.

## 해결하려는 문제

팀 협업을 위해 Jira, GitLab, Notion, Mattermost를 함께 사용하면 정보를 확인하기 위해 여러 서비스를 반복해서 이동해야 합니다. 이 프로젝트는 자주 확인하는 정보를 하나의 대시보드에 모아 협업 도구 관리에 드는 시간과 노력을 줄이는 것을 목표로 합니다.

- 주요 사용자: SSAFY 교육생
- 핵심 가치: 분산된 협업 정보를 한곳에서 빠르게 확인
- MVP: Jira, GitLab, Notion, Mattermost 연동 대시보드

## 주요 기능

| 서비스 | 제공할 기능 |
| --- | --- |
| Jira | 이슈와 스프린트 진행 상태 확인 |
| GitLab | 최근 커밋과 README, API 문서, 설계 결정 등 주요 문서 확인 |
| Notion | 등록된 팀 페이지 확인 및 원문 이동 |
| Mattermost | 팀 세션과 조직 공지사항 확인 |

로그인, 메인, 대시보드, 연동 설정 화면을 중심으로 구현합니다. SSAFY 교육생 인증이 필요하므로 사용자는 회원가입 또는 로그인 후 대시보드에 접근합니다.

```text
서비스 접속
  → 회원가입 또는 로그인
  → 메인 화면
  → 통합 대시보드
  → 서비스별 정보 확인
```

## 기술 스택

- Next.js 16
- React 19
- TypeScript 5
- Tailwind CSS 4
- pnpm 11.9

외부 API 응답의 런타임 검증을 위한 Zod 도입을 검토하고 있지만 현재는 설치되어 있지 않습니다.

## 시작하기

### 요구 환경

- Node.js
- pnpm 11.9

의존성을 설치하고 개발 서버를 실행합니다.

```powershell
pnpm install
pnpm dev
```

브라우저에서 [http://localhost:3000](http://localhost:3000)을 엽니다.

백엔드 API 주소를 변경하려면 로컬 `.env` 파일에 다음 환경 변수를 설정합니다.
설정하지 않으면 `http://localhost:8080`을 사용합니다.

```dotenv
NEXT_PUBLIC_API_BASE_URL=http://localhost:8080
```

## 주요 명령

```powershell
# 개발 서버
pnpm dev

# 린트
pnpm lint

# TypeScript 검사
pnpm typecheck

# 프로덕션 빌드
pnpm build

# 린트 + 타입 검사 + 빌드
pnpm check

# 위 검사 + 문서 드리프트 + 구조 검사
pnpm check:agent
```

## 목표 디렉터리 구조

현재 프로젝트는 초기 단계이므로 다음 구조는 기능 구현에 맞춰 필요한 폴더부터 생성합니다. 사용하지 않는 빈 폴더를 미리 만들지 않습니다.

```text
src/
├─ app/
│  ├─ (auth)/
│  └─ (service)/
├─ features/
│  ├─ auth/
│  ├─ jira/
│  ├─ gitlab/
│  ├─ notion/
│  └─ mattermost/
├─ components/
│  ├─ ui/
│  └─ layout/
├─ lib/
│  └─ api/
└─ types/
```

- `src/app/`: 라우팅, 데이터 연결, 페이지 조립
- `src/features/`: 인증 및 외부 서비스별 기능
- `src/components/`: 여러 기능에서 공유하는 UI와 layout
- `src/lib/api/`: 여러 feature가 공유하는 범용 API 기반 코드
- `src/types/`: 프로젝트 전반에서 공유하는 타입

상세한 배치 및 코딩 규칙은 [코딩 컨벤션](docs/conventions/coding.md)을 참고합니다.

## 프로젝트 문서

- [Agent 작업 규칙](AGENTS.md)
- [코딩 컨벤션](docs/conventions/coding.md)
- [Git 컨벤션](docs/conventions/git.md)
- [도메인 용어집](docs/domain/glossary.md)
- [설계 결정 템플릿](docs/decisions/000-template.md)
- [장애 기록 템플릿](docs/failures/000-template.md)

