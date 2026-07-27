# 아키텍처 개요

> 코드를 **어디에** 넣을지에 대한 답.
> **어떻게** 짜는지는 [`../conventions/code.md`](../conventions/code.md) 참조.
> 클래스 단위 구현 디테일은 코드가 진실이다. 이 문서는 경계와 배치만 다룬다.

Spring Boot 4.1 + Java 21. JWT 기반 인증, REST API, PostgreSQL 영속성, Redis(RT 저장).

## 패키지 구조

```
com.sixmen.backend/
├── BackendApplication.java          — @SpringBootApplication 진입점
├── global/                          — 도메인 공통 인프라
│   ├── config/                      — OpenAPI 등 공통 설정
│   ├── exception/                   — 전역 예외 처리
│   ├── response/                    — ApiResponse / ErrorResponse 포맷
│   └── security/                    — Spring Security + JWT
├── auth/                            — 서비스 인증 도메인
│   ├── controller/                  — AuthController + AuthApi (Swagger 분리)
│   ├── dto/
│   └── service/
├── user/                            — 사용자 도메인
│   ├── domain/
│   └── repository/
├── integration/                     — 외부 도구 연동
│   ├── oauth/                       — provider 공통: 엔티티·암호화·설정
│   ├── gitlab/                      — GitLab 연동
│   ├── jira/                        — Jira 연동
│   ├── mattermost/                  — Mattermost 연동
│   └── notion/                      — Notion 연동
```

### 외부 도구 연동 구조

새 provider를 추가할 때 따르는 배치다.

| 위치 | 책임 |
|---|---|
| `integration/oauth/` | GitLab·Jira 공통. `ExternalOAuthToken` 엔티티, `OAuthTokenCipher`(AES-GCM), 키 설정 |
| `integration/{provider}/client/` | 외부 API 호출만. 응답을 record로 매핑하고 실패는 provider 전용 예외로 감싼다 |
| `integration/{provider}/handler/` | Spring Security OAuth2 콜백 후처리 (토큰 저장·검증) |
| `integration/{provider}/service/` | 저장된 토큰의 유효성 판단과 갱신 |
| `integration/jira/cache/` | Jira 위젯 캐시, single-flight 갱신, rate-limit 보류 저장소 |

- 외부 HTTP 호출은 **client 클래스 안에서만** 한다. handler·service는 client를 통해 호출한다.
- 토큰 암호화는 `integration/oauth/`의 공통 컴포넌트를 쓴다. provider별로 만들지 않는다.
- Jira의 cloudId·사이트 URL·웹훅 상태는 `JiraConnectionDetail`에 두고 토큰은 `ExternalOAuthToken`에 저장한다.
- Jira에서만 사용하는 캐시와 웹훅 상태 타입은 `integration/jira/` 아래에 둔다.
- Self-hosted라 provider URI가 표준(`gitlab.com` 등)과 다르다. 설정값을 하드코딩하지 않고
  `integration.{provider}.*`로 주입받는다.

### Notion 연동의 내부 구조

Notion은 외부 서비스 연동이라는 성격에 맞춰 `integration/notion/` 아래에 둔다.
다만 위의 일반적인 provider 배치와 다른 내부 구조를 가진다.
GitLab과 달리 **Spring Security OAuth2 Client를 쓰지 않고 OAuth 흐름을 직접 구현**하기
때문이다. 그래서 `domain/`, `security/`, `config/`, `repository/`가 따로 있다.

| 위치 | 책임 |
|---|---|
| `integration/notion/domain/` | Attempt·연결 상태 등 규칙을 가진 값·엔티티 |
| `integration/notion/security/` | 토큰 암호화(목적별 AAD), Attempt 쿠키 인코딩·소비 |
| `integration/notion/service/` | OAuth 시작·callback, 토큰 갱신, API 호출 조율 |
| `integration/notion/client/` | Notion HTTP 호출과 실패 분류 enum |
| `integration/notion/config/` | 프로퍼티 바인딩과 수동 빈 조립 |

- `integration/notion/service`의 클래스 다수가 `@Service`가 아니라 **`config/`에서 수동 조립**된다.
  `Clock`·`SecureRandom` 같은 경계를 주입해 테스트 가능하게 만드는 방식이다.
- 두 연동이 구조·토큰 저장 방식·예외 매핑에서 다르다. 통합 여부는 미결정
  ([`../decisions-later.md`](../decisions-later.md)).

### 배치 규칙

- **글로벌/도메인 분리**: 공통 인프라는 `global/`, 비즈니스 도메인은 도메인별 패키지.
- 도메인 내부는 기술 레이어가 아닌 **도메인 응집**으로 묶는다
  (`auth/` 안에 controller + service + dto가 함께).
- 새 도메인은 `global/`이 아니라 최상위 패키지로 추가한다.

대시보드, 인프라, 알림, 스크럼, AI 기능은 요구사항 확정 후 별도 모듈로 추가한다.
(최종 목표 기능은 [`../project-overview.md`](../project-overview.md) 참조.)



## 인증 구조

인증은 두 경로로 나뉜다. **API 인가는 JWT, OAuth2 흐름은 세션**이다
([ADR-0001](../adr/0001-authentication-and-oauth-state.md)).

### 보호 엔드포인트 요청 경로

```
[클라이언트] Authorization: Bearer <AT>
   ▼
[SecurityFilterChain]
   ├─ JwtAuthenticationFilter  (서명·만료 검증 → type=access 확인 → SecurityContext 설정)
   └─ (인증 실패 시) SecurityContext 비우고 다음 필터로 패스
   ▼
[Controller] — @AuthenticationPrincipal Long userId 로 접근
   └─ 인증 안 됨 → JsonAuthenticationEntryPoint (401 ErrorResponse)
```

- `JwtAuthenticationFilter`는 **DB를 재조회하지 않고** 클레임으로 Authentication을 만든다.
  사용자 삭제/권한 즉시 회수가 필요해지면 DB 조회로 전환해야 한다
  ([decisions-later.md](../decisions-later.md)).
- 세션 정책은 `IF_REQUIRED`로 고정한다. OAuth2 흐름 동안만 세션을 사용한다.

### 컴포넌트 경계

| 위치 | 책임 |
|---|---|
| `global/security/` | 필터 체인 조립, JWT 발급·검증, 인증 실패 응답 변환, `PasswordEncoder` 빈 |
| `global/response/` | `ApiResponse<T>` / `ErrorResponse` 공통 포맷 |
| `global/exception/` | `@RestControllerAdvice` 전역 매핑 (400 / 401 / 503 / 500) |
| `auth/` | 회원가입·로그인·재발급·로그아웃. RT를 Redis에 저장·rotation |
| `user/` | `User` 엔티티와 조회 |
| `integration/` | 외부 도구(GitLab 등) OAuth 연동과 토큰 보관 |

> 클래스 목록과 시그니처는 코드와 Swagger가 진실이다. 여기에 복제하지 않는다.




### 로컬 실행 구성

- **PostgreSQL 15-alpine**, **Redis 7-alpine** (`compose.yml`). 실행 절차는
  [`../usage.md`](../usage.md) 참조.
- `infra/docker-compose.infra.yml`은 backend 작업에서 수정하지 않는다.

### SSAFY 환경 제약

- 별도 AWS 계정 없이 EC2 1대 (`t3.xlarge`, IP + `.pem` 키)로 배포 및 모니터링 환경 구성.
- 제공 도구: Self-hosted GitLab/Mattermost, Jira, Jenkins, Notion.
- 배포·에이전트 설치 절차를 단순하게 유지한다.

