# 시스템 구조와 모듈 구성

## 개요

Spring Boot 4.1.0 + Java 21 백엔드. JWT 기반 인증, REST API, PostgreSQL 영속성.

## 레이어 구성

```
com.sixmen.backend/
├── BackendApplication.java          — @SpringBootApplication 진입점
├── global/                          — 도메인 공통 인프라
│   ├── exception/                   — 전역 예외 처리
│   ├── response/                    — ApiResponse / ErrorResponse 포맷
│   └── security/                    — Spring Security + JWT
├── auth/                            — 인증 도메인
│   ├── controller/
│   ├── dto/
│   └── service/
└── user/                            — 사용자 도메인
    ├── domain/
    └── repository/
```

- **글로벌/도메인 분리 (Approach B)**: 공통 인프라는 `global/`, 비즈니스 도메인은 도메인별 패키지.
- 도메인 내부는 기술 레이어(controller/service/repository)가 아닌 **도메인 응집**으로 묶음 (`auth/` 안에 controller+service+dto가 함께).

## 인증 흐름

회원가입 흐름은 `AuthController`의 `POST /auth/signup`에서 시작한다. `AuthService.signup()`이 이메일을 정규화하고 중복을 확인한 뒤 BCrypt로 비밀번호를 해시해 `User`를 `USER` 권한으로 저장한다. 이후 기존 `issueTokens(User)`를 재사용해 로그인과 동일한 AT·RT를 발급하며, RT rotation/Redis 저장 규칙도 동일하다.

```
[클라이언트]
   │  POST /auth/login {email, password}
   ▼
[AuthController] → [AuthService]
                      │
                      ├─ UserRepository.findByEmail
                      ├─ PasswordEncoder.matches (BCrypt)
                      └─ JwtTokenProvider.generateAccessToken / generateRefreshToken
                             │
                             ▼
                  [TokenResponse] (AT + RT)
                       │ RT 저장: Redis `auth:refresh:{userId}` (TTL 14일)
                      ▼
                  클라이언트에 반환
```

**API 요청 시 (보호 엔드포인트)**:

```
[클라이언트] Authorization: Bearer <AT>
   ▼
[SecurityFilterChain]
   ├─ JwtAuthenticationFilter
   │    ├─ JwtTokenProvider.parse (서명+만료 검증)
   │    ├─ type=access 확인
   │    └─ SecurityContext에 Authentication(userId, ROLE_X) 설정
   ├─ (인증 실패 시) SecurityContext 비우고 다음 필터로 패스
   │
   ▼
[Controller] — @AuthenticationPrincipal Long userId 로 접근
   │
   └─ 인증 안 됨 → JsonAuthenticationEntryPoint (401 ErrorResponse)
```

## 핵심 컴포넌트

### `global/security/`

| 클래스 | 역할 |
|---|---|
| `SecurityConfig` | 필터 체인 조립. permitAll 경로 세분화 (`/auth/signup`, `/auth/login`, `/auth/refresh`). `JwtAuthenticationFilter`를 `UsernamePasswordAuthenticationFilter` 앞에 등록. 세션은 `IF_REQUIRED` (ADR-0001). |
| `JwtTokenProvider` | AT/RT 발급·검증. HS256, secret은 `${app.jwt.secret}`. `parse()`/`parseRefreshToken()` 제공. |
| `JwtAuthenticationFilter` | `OncePerRequestFilter`. `Authorization: Bearer` 헤더에서 AT 추출·검증. **DB 재조회 생략**, 클레임으로 Authentication 생성 (사용자 삭제/권한 즉시 회수 필요 시 DB 조회로 전환). |
| `CustomUserDetails(Service)` | OAuth2/폼 로그인 경로용 `UserDetailsService` (JWT 경로에선 미사용). |
| `PasswordEncoderConfig` | `BCryptPasswordEncoder` 빈 (strength=10). |
| `JsonAuthenticationEntryPoint` | 401을 `ErrorResponse` JSON으로 변환. |
| `JsonAccessDeniedHandler` | 403을 `ErrorResponse` JSON으로 변환. |
| `SecurityErrorResponseSender` | EntryPoint/Handler 공통 직렬화 헬퍼. |

### `auth/`

| 클래스 | 역할 |
|---|---|
| `AuthController` | `POST /auth/signup`, `/auth/login`, `/auth/refresh`, `/auth/logout`. `@AuthenticationPrincipal Long userId`로 로그아웃 사용자 식별. |
| `AuthService` | 로그인/재발급/로그아웃 로직. `StringRedisTemplate`으로 `auth:refresh:{userId}`에 RT를 14일 TTL로 저장하고, 재발급 시 rotation한다. |
| `dto/` | `LoginRequest`, `RefreshRequest`, `TokenResponse`. |

### `user/`

| 클래스 | 역할 |
|---|---|
| `User` | JPA 엔티티. `User.of(email, encodedPassword, role)` 팩토리. |
| `UserRepository` | `findByEmail(String)`. |

### `global/response/`, `global/exception/`

| 클래스 | 역할 |
|---|---|
| `ApiResponse<T>` | 성공 응답 공통 포맷. |
| `ErrorResponse` | 실패 응답 공통 포맷. |
| `GlobalExceptionHandler` | `@RestControllerAdvice`. 검증 실패(400), 인증 실패(401), Redis 장애(503), 서버 오류(500) 매핑. |
| `InvalidCredentialsException` | 로그인 자격 증명 실패 (401). |
| `InvalidTokenException` | RT 검증 실패 (401). |

## 의존성

| 의존성 | 용도 |
|---|---|
| `spring-boot-starter-webmvc` | REST API |
| `spring-boot-starter-security` | 인증·인가 |
| `spring-boot-starter-oauth2-client` | OAuth2 (후속 이슈) |
| `spring-boot-starter-data-jpa` | 영속성 |
| `spring-boot-starter-data-redis` | RT 저장 및 조회 |
| `spring-boot-starter-validation` | `@Valid` |
| `postgresql` | DB 드라이버 |
| `jjwt-api/impl/jackson 0.13.0` | JWT 발급·검증 |
| `lombok` | 보일러플레이트 제거 |
| `springdoc-openapi-starter-webmvc-ui` | Swagger UI (`/swagger-ui.html`) |
| `h2` (test) | 테스트용 인메모리 DB |

## 테스트 전략

| 레벨 | 위치 | 내용 |
|---|---|---|
| 단위 | `JwtTokenProviderTest` | 토큰 발급/파싱/무효 토큰 (3개) |
| 단위 | `AuthServiceTest` | Redis mock 기반 login/refresh/logout 분기 (7개) |
| 통합 | `AuthControllerTest` | `MockMvc`로 HTTP 엔드투엔드 (H2, 4개) |
| 스프링 컨텍스트 | `BackendApplicationTests` | 부팅 검증 (1개) |

- 테스트는 `@ActiveProfiles("test")`로 `application-test.yml` 사용 (H2, `ddl-auto=create-drop`).
- **총 15개 테스트** — `./gradlew build`로 전체 검증.

## 인프라

로컬 backend Compose는 PostgreSQL 15와 Redis 7을 사용하고, 새 PostgreSQL 볼륨에서 `db/init/01-schema.sql`과 `db/init/02-test-user.sql`을 순서대로 실행한다. CORS 허용 origin은 `CORS_ALLOWED_ORIGINS` 환경변수로 관리한다. `infra/docker-compose.infra.yml`은 backend 작업에서 수정하지 않는다.

- **PostgreSQL 15-alpine** (`compose.yml`의 `postgres` 서비스). 환경변수 `POSTGRES_DB/USER/PASSWORD/PORT`.
- **Redis 7-alpine** (`compose.yml`의 `redis` 서비스). RT 저장에 사용하며 키는 `auth:refresh:{userId}`이다.
- 세션은 `IF_REQUIRED`이며 RT는 Redis에 저장한다.
