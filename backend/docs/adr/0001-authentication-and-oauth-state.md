# ADR-0001: JWT 인증 + Spring Security 세션 유지 (MVP) 및 Redis/쿠키 마이그레이션

- 상태: 제안
- 결정일: 2026-07-21
- 관련: [ADR-0003](0003-notion-oauth-cookie-based-flow.md)에서 Notion 연동에 한해 세션 전제를 뒤집음

## 문맥

OAuth2(GitLab·Jira·Notion) 연동을 빠르고 안정적으로 MVP에 올려야 한다. `spring-boot-starter-oauth2-client`는 기본적으로 HTTP 세션에 OAuth2 authorization request와 state를 저장한다. 이를 그대로 두면 OAuth2 로그인 흐름을 가장 적은 코드로 가장 빠르게 가져갈 수 있다.

반면 세션을 곧바로 `STATELESS`로 끄면 `OAuth2AuthorizationRequestRepository`를 직접 구현하거나 JWT 기반 state 저장소를 만들어야 해서 MVP 속도가 느려진다.

## 결정

MVP 단계에서는 아래 조합으로 간다.

1. **인증 토큰**: 로그인 성공 후 JWT를 발급해 클라이언트에 내려준다. API 인가 판단은 JWT를 기준으로 한다.
2. **Spring Security 세션**: 끄지 않는다. `SessionCreationPolicy.IF_REQUIRED`(기본값)를 유지해 OAuth2 흐름 동안만 세션을 사용한다.
3. **OAuth2 state 저장**: 기본 세션 기반 `OAuth2AuthorizationRequestRepository`를 그대로 사용한다. 별도 Redis 구현체는 만들지 않는다.

이후 트래픽/확장 요구가 생기면 아래 순서로 마이그레이션한다.

- **1단계 (Redis)**: OAuth2 authorization request/state를 세션에서 Redis 기반 `OAuth2AuthorizationRequestRepository`로 이전. 동시에 refresh token도 Redis에 보관.
- **2단계 (쿠키/STATELESS)**: 세션 정책을 `STATELESS`로 전환하고 인증 상태는 JWT + Refresh 쿠키 조합으로 관리.

## 이유

- MVP에서 가장 비싼 비용은 OAuth2 흐름의 안정성이다. 세션을 유지하면 스프링이 검증한 기본 동작을 그대로 쓰므로 연동 버그 리스크가 가장 작다.
- 세션을 끄지 않아도 JWT 발급/검증은 독립적으로 동작하므로 API 인가 로직에 세션 의존이 묻지 않는다. 즉 마이그레이션 시 인가 코드는 거의 그대로 둔다.
- 세션 의존을 OAuth2 흐름으로 한정해두면 1단계 마이그레이션에서 바꿔야 할 지점이 state 저장소 하나로 좁혀진다.

## 보안 규칙

- JWT secret, OAuth client secret, 외부 AT/RT는 로그·응답·저장소에 노출하지 않는다.
- OAuth `state`는 callback에서 반드시 검증한다 (세션 기반이든 Redis 기반이든 검증 로직은 스프링에 위임).
- MVP에서 JWT 만료는 짧게, refresh는 안전한 저장소(1단계 마이그레이션 시 Redis)에 보관한다.
- 외부 토큰은 암호화 저장 여부와 refresh token 폐기 정책을 1단계 마이그레이션 전에 확정한다.

## 결과

- MVP에서는 OAuth2 흐름용 Spring Security 세션(IF_REQUIRED) 의존이 남는다. (RT는 #46에서 Redis로 이관했다 — [ADR-0002](0002-refresh-token-redis-storage.md).)
- 다중 인스턴스/오토스케일일 전에는 1단계 마이그레이션(OAuth state의 Redis 이관)을 반드시 선행해야 한다.
- `SecurityFilterChain`의 `sessionCreationPolicy`는 명시적으로 `IF_REQUIRED`로 고정해 의도를 코드에 드러낸다.

## 후속 결정

- ~~JWT 서명 알고리즘, 만료 시간, refresh token 저장소(Redis 도입 시점)~~ → RT 저장소는 [ADR-0002](0002-refresh-token-redis-storage.md)에서 결정 (HS256, RT 14일, Redis).
- 키 교체(rotation) 정책
- 1단계 Redis 기반 `OAuth2AuthorizationRequestRepository` 도입 시점
- 세션 → 쿠키/STATELESS 전환 시점과 전환 조건
- provider별 OAuth scope
