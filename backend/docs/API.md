# API 명세

> 백엔드 HTTP API 명세. OpenAPI/Swagger는 `/swagger-ui.html`에서 실시간으로 확인 가능 (`springdoc-openapi-starter-webmvc-ui`).

## 공통 응답 포맷

### 성공 (`ApiResponse<T>`)

```json
{
  "success": true,
  "status": 200,
  "message": "OK",
  "data": { ... },
  "timestamp": "2026-07-21T15:00:00Z"
}
```

### 실패 (`ErrorResponse`)

```json
{
  "success": false,
  "status": 401,
  "message": "이메일 또는 비밀번호가 올바르지 않습니다.",
  "errors": null,
  "path": "/auth/login",
  "timestamp": "2026-07-21T15:00:00Z"
}
```

- 별도 비즈니스 `code` 필드는 두지 않는다 (HTTP `status` + `message`로 식별).
- 필드 검증 실패 시 `errors` 배열에 `{ field, rejectedValue, reason }` 항목이 담긴다.

## 인증 API (`/auth`)

### POST `/auth/signup`

회원가입은 공개 API다. `name`, `email`, `password`, `passwordConfirm`, `terms`를 받고, 이름 1~50자·이메일 형식·비밀번호 8자 이상 및 대문자/소문자/숫자 포함·비밀번호 확인 일치·약관 동의를 검증한다. 이메일은 trim 후 소문자로 정규화하고 비밀번호는 BCrypt 해시만 저장한다.

성공 시 기존 로그인과 동일한 `TokenResponse`로 AT·RT를 즉시 발급한다. 검증 실패는 400, 중복 이메일은 409이며, RT는 기존과 동일하게 `auth:refresh:{userId}`에 저장한다.

이슈 [S15P11A502-10]에서 구현. JWT(AT/RT) 기반 자체 로그인 파이프라인.

### POST `/auth/login`

이메일/비밀번호로 AT/RT 발급. 인증 불필요 (permitAll).

**요청 본문** (`LoginRequest`):

```json
{
  "email": "user@example.com",
  "password": "raw-password"
}
```

| 필드 | 타입 | 검증 |
|---|---|---|
| `email` | string | `@NotBlank`, `@Email` |
| `password` | string | `@NotBlank` |

**성공 응답** (200, `TokenResponse`):

```json
{
  "success": true,
  "status": 200,
  "data": {
    "accessToken": "eyJhbGciOi...",
    "refreshToken": "eyJhbGciOi...",
    "expiresIn": 3600
  }
}
```

| 필드 | 설명 |
|---|---|
| `accessToken` | API 인증용 JWT (1시간 만료) |
| `refreshToken` | 재발급용 JWT (14일 만료) |
| `expiresIn` | AT 만료까지 남은 초 (발급 시점 고정값) |

**실패 응답**:

| status | message | 조건 |
|---|---|---|
| 400 | 입력값 검증에 실패했습니다. | `@Valid` 실패 |
| 401 | 이메일 또는 비밀번호가 올바르지 않습니다. | 존재하지 않는 이메일 또는 비밀번호 불일치 |

> 보안: 존재하지 않는 이메일과 비밀번호 불일치를 동일한 401로 응답해 사용자 존재 여부 누출을 방지한다.

### POST `/auth/refresh`

RT로 AT/RT 재발급 (rotation). 인증 불필요 (permitAll).

**요청 본문** (`RefreshRequest`):

```json
{
  "refreshToken": "eyJhbGciOi..."
}
```

**성공 응답** (200, `TokenResponse` — `login`과 동일 구조).

**실패 응답**:

| status | message | 조건 |
|---|---|---|
| 400 | 입력값 검증에 실패했습니다. | `refreshToken` 누락 |
| 401 | 유효하지 않은 토큰입니다. | RT 서명 무효/만료, type 불일치, 저장된 RT와 불일치 (재사용 의심) |
| 503 | 일시적인 서비스 장애입니다. | Redis 연결 실패 또는 타임아웃 |

> 재발급 시 이전 RT는 즉시 폐기된다 (rotation). 이전 RT로 재시도하면 401.

> 로그인·재발급·로그아웃 중 Redis 연결 실패 또는 타임아웃이 발생하면 `ErrorResponse` 형식의 503을 반환한다.

### POST `/auth/logout`

현재 RT 폐기. **AT 필수** (Authorization 헤더).

**헤더**:

```
Authorization: Bearer <accessToken>
```

**성공 응답** (200, 빈 data):

```json
{
  "success": true,
  "status": 200,
  "data": null
}
```

**실패 응답**:

| status | message | 조건 |
|---|---|---|
| 401 | 인증이 필요합니다. | AT 누락/무효 |

> 로그아웃 후에도 AT는 만료(1시간)까지 유효하다 (블랙리스트 미도입). 클라이언트는 AT를 폐기해야 한다.

## JWT 클레임 구조

| 토큰 | 클레임 |
|---|---|
| **Access Token** (HS256) | `iss=sixmen-backend`, `sub=userId`, `email`, `role`, `type=access`, `iat`, `exp` |
| **Refresh Token** (HS256) | `iss=sixmen-backend`, `sub=userId`, `type=refresh`, `iat`, `exp` |

- 서명 secret: 환경변수 `JWT_SECRET` (최소 32바이트).
- `type` 클레임으로 AT/RT 오용 방지 (RT로 API 인증 시도, AT로 재발급 시도 차단).

## 인증 방식

보호 엔드포인트는 `Authorization: Bearer <accessToken>` 헤더 필요.

- `JwtAuthenticationFilter`가 헤더에서 토큰을 추출·검증하고 `SecurityContext`를 설정.
- AT 만료 시 클라이언트는 `/auth/refresh`로 갱신.
- 인증 실패(401) 응답은 `JsonAuthenticationEntryPoint`가 `ErrorResponse` 포맷으로 반환.

## 인가 경로 분류

| 경로 | 분류 |
|---|---|
| `/auth/signup`, `/auth/login`, `/auth/refresh` | permitAll |
| `/auth/logout` | AT 필요 (authenticated) |
| `/health`, `/actuator/health`, `/actuator/info` | permitAll |
| `/swagger-ui/**`, `/v3/api-docs/**` | permitAll |
| 그 외 | authenticated |

## 제약 (MVP)

- RT 저장소는 Redis (`StringRedisTemplate`, 키 `auth:refresh:{userId}`, TTL 14일, rotation). 인메모리에서 이슈 #46에서 이전했다 ([ADR-0002](adr/0002-refresh-token-redis-storage.md)).
- OAuth2 임시 상태(`state`, authorization request)는 Spring Security 세션(`IF_REQUIRED`)으로 유지. Redis 기반 state 저장소는 후속 이슈 ([ADR-0001](adr/0001-authentication-and-oauth-state.md) 1단계).
- AT 블랙리스트 없음 — 로그아웃 후에도 AT는 만료까지 유효.
- 회원가입은 `/auth/signup`에서 처리하며, 새 로컬 PostgreSQL 볼륨은 init SQL로 테스트 계정을 생성한다.
