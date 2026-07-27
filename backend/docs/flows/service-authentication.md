# 서비스 인증 (회원가입 · 로그인 · 재발급 · 로그아웃)

## 개요

우리 서비스 자체의 인증 흐름. `/api/auth/**`에서 AT/RT를 발급·검증·폐기한다.
외부 도구 연동(GitLab·Notion)은 별개 흐름이다.

용어(AT/RT/Rotation)는 [`../CONTEXT.md`](../CONTEXT.md) 참조.
JWT + 세션 조합의 근거는 [ADR-0001](../adr/0001-authentication-and-oauth-state.md),
RT를 Redis에 둔 근거는 [ADR-0002](../adr/0002-refresh-token-redis-storage.md).

## 토큰 발급 (회원가입 · 로그인)

회원가입과 로그인은 검증 방식만 다르고, **발급 경로는 동일**하다
(`AuthService.issueTokens()` 공유).

```mermaid
sequenceDiagram
    participant Client
    participant AuthController
    participant AuthService
    participant UserRepository
    participant Redis

    Client->>AuthController: POST /api/auth/signup 또는 /login
    AuthController->>AuthService: @Valid 통과 후 위임
    alt 회원가입
        AuthService->>AuthService: email trim + 소문자 정규화
        AuthService->>UserRepository: existsByEmail
        UserRepository-->>AuthService: 중복 여부
        AuthService->>UserRepository: save (BCrypt 해시, role=USER)
    else 로그인
        AuthService->>UserRepository: findByEmail
        UserRepository-->>AuthService: User
        AuthService->>AuthService: passwordEncoder.matches
    end
    AuthService->>AuthService: AT 생성 (email, role, type=access)
    AuthService->>AuthService: RT 생성 (type=refresh)
    AuthService->>Redis: SET auth:refresh:{userId} (TTL 14일)
    AuthService-->>Client: TokenResponse (AT, RT, expiresIn)
```

### 단계

1. **입력 검증** — DTO의 Bean Validation. 회원가입은 이름 50자 이내, 이메일 형식·255자 이내,
   비밀번호 8자 이상 + 대소문자·숫자 포함, `passwordConfirm` 일치, `terms=true`.
2. **이메일 정규화** — 회원가입 시 `trim` 후 소문자로 변환해 저장한다. 중복 검사도 정규화된 값으로 한다.
3. **비밀번호** — BCrypt 해시만 저장한다. 검증은 `PasswordEncoder.matches()`로 한다.
4. **토큰 발급** — AT에는 `email`·`role`·`type=access`, RT에는 `type=refresh` 클레임이 담긴다.
   둘 다 issuer는 `sixmen-backend`, HS256 서명.
5. **RT 저장** — Redis에 `auth:refresh:{userId}`로 저장한다. 사용자당 1개이므로
   같은 사용자가 다시 로그인하면 **이전 RT가 덮어써진다**.

> `passwordConfirm` 일치는 DTO의 `@AssertTrue`와 `AuthService` 양쪽에서 검증한다.
> DTO에서 걸리면 400, 서비스에서 걸리면 `IllegalArgumentException` → 400이다.

## 토큰 재발급

```mermaid
sequenceDiagram
    participant Client
    participant AuthService
    participant Redis
    participant UserRepository

    Client->>AuthService: POST /api/auth/refresh (RT)
    AuthService->>AuthService: 서명·만료·type=refresh 검증
    AuthService->>Redis: GET auth:refresh:{userId}
    Redis-->>AuthService: 저장된 RT
    alt 저장값 없음
        AuthService-->>Client: 401
    else 제출 RT ≠ 저장 RT
        AuthService->>Redis: DEL auth:refresh:{userId}
        AuthService-->>Client: 401
    else 일치
        AuthService->>UserRepository: findById
        AuthService->>Redis: SET 새 RT (TTL 14일 리셋)
        AuthService-->>Client: 새 AT + 새 RT
    end
```

### 단계

1. **RT 파싱** — 서명·만료·issuer를 검증하고 `type=refresh`를 확인한다. 실패 시 401.
2. **저장값 대조** — Redis 값과 비교한다.
3. **불일치 시 즉시 삭제** — 제출된 RT가 저장값과 다르면 **저장된 RT를 삭제**한다.
   탈취된 RT의 재사용으로 간주하고 해당 사용자의 세션을 끊는 동작이다.
   정상 사용자도 재로그인이 필요해진다.
4. **Rotation** — 검증 통과 시 새 AT/RT를 발급하고 TTL을 14일로 리셋한다 (sliding).

## 로그아웃

`Redis DEL auth:refresh:{userId}` 한 번이다. AT는 필수이며, `@AuthenticationPrincipal`로
사용자를 식별한다.

> **로그아웃 후에도 AT는 만료(1시간)까지 유효하다.** 블랙리스트가 없으므로 클라이언트가
> AT를 폐기해야 한다 ([`../decisions-later.md`](../decisions-later.md)).

## 보호 엔드포인트 요청 검증

```mermaid
sequenceDiagram
    participant Client
    participant JwtAuthenticationFilter
    participant Controller

    Client->>JwtAuthenticationFilter: Authorization: Bearer {AT}
    JwtAuthenticationFilter->>JwtAuthenticationFilter: 서명·만료·issuer 검증
    alt 검증 성공 & type=access
        JwtAuthenticationFilter->>JwtAuthenticationFilter: SecurityContext 설정 (userId, ROLE_{role})
        JwtAuthenticationFilter->>Controller: 통과
        Controller-->>Client: 정상 응답
    else 검증 실패
        JwtAuthenticationFilter->>JwtAuthenticationFilter: SecurityContext 비움
        JwtAuthenticationFilter->>Controller: 통과 (차단하지 않음)
        Controller-->>Client: 401 (JsonAuthenticationEntryPoint)
    end
```

- 필터는 **검증 실패 시에도 요청을 통과시킨다.** 인증 여부 판단은 인가 단계가 하고,
  401 응답은 `JsonAuthenticationEntryPoint`가 만든다.
- 필터는 **DB를 재조회하지 않는다.** 클레임만으로 인증 객체를 만든다. 따라서 사용자 삭제나
  권한 회수가 AT 만료 전까지 반영되지 않는다.
- `type=access`가 아닌 토큰(즉 RT)으로는 인증되지 않는다.

## 예외

| 상황 | 응답 |
|---|---|
| 입력값 검증 실패 | 400 (`errors`에 `field`/`rejectedValue`/`reason`) |
| 이메일 중복 (회원가입) | 409 |
| 존재하지 않는 이메일 또는 비밀번호 불일치 | **401 (동일 응답)** — 사용자 존재 여부 누출 방지 |
| RT 무효 (서명·만료·type 불일치·저장값 없음·저장값 불일치) | 401 |
| AT 누락 또는 무효 (보호 엔드포인트) | 401 |
| Redis 연결 실패·타임아웃 | 503 — 인프라 장애를 애플리케이션 버그(500)와 구분 |
| 그 외 미처리 예외 | 500 |

## 관련 문서

- [ADR-0001](../adr/0001-authentication-and-oauth-state.md) — JWT + 세션 `IF_REQUIRED` 조합
- [ADR-0002](../adr/0002-refresh-token-redis-storage.md) — RT Redis 저장, 단일 RT, sliding TTL
- [`../CONTEXT.md`](../CONTEXT.md) — AT/RT/Rotation 용어
- [`../architecture/overview.md`](../architecture/overview.md) — 컴포넌트 경계
