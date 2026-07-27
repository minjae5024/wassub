# Notion OAuth Callback과 암호화 연결 저장 설계

- 상태: 승인
- 작성일: 2026-07-22
- 범위: 기존 단계 구분의 6단계 Callback과 7단계 PostgreSQL 연결 저장
- 제외: 8단계 token 갱신, 9단계 실제 Notion API 통신

## 목표

Notion OAuth callback에서 일회성 OAuth Attempt를 검증하고 authorization code를 token으로 교환한다. 발급된 access token과 refresh token은 애플리케이션에서 인증 암호화한 뒤 Workspace 메타데이터와 함께 PostgreSQL에 저장하고, 브라우저를 사전에 허용된 프런트엔드 경로로 redirect한다.

## 현재 기반

- 서비스 사용자는 JWT로 인증하며 Principal은 `Long userId`다.
- OAuth 시작 단계는 `state`, `serviceUserId`, `returnPath`, 생성·만료 시각을 AES-256-GCM HttpOnly 쿠키로 저장한다.
- `NotionOAuthAttemptCookieRepository.consume()`은 쿠키 삭제 응답을 먼저 설정한 뒤 복호화와 만료 검증을 수행한다.
- `NotionTokenClient.exchangeAuthorizationCode(String)`는 Notion token 응답을 `NotionTokenExchangeResult`로 변환한다.
- 외부 token, authorization code, state와 Client Secret은 로그·예외·redirect URL·외부 DTO에 노출하지 않는다.

## 선택한 접근

애플리케이션 계층에서 AES-256-GCM으로 token을 암호화한 뒤 JPA Entity에 암호문만 전달한다.

이 방식을 선택한 이유는 다음과 같다.

- 쿠키 암호화 키와 token 장기 저장 키의 수명과 교체 정책을 분리할 수 있다.
- JPA `AttributeConverter`처럼 암복호화 시점을 숨기지 않아 평문 token이 존재하는 경계를 명확히 확인할 수 있다.
- PostgreSQL `pgcrypto` 확장에 의존하지 않아 H2 단위·통합 테스트와 운영 환경의 차이를 줄인다.
- 8단계 token 갱신에서 같은 암호화 경계를 재사용할 수 있다.

## 구성요소

### Token 암호화 설정

`integration.notion.token-encryption.key-base64` 설정을 추가한다. 환경 변수는 `NOTION_TOKEN_ENCRYPTION_KEY_BASE64`이며 기본값을 두지 않는다.

- Base64 해독 결과는 정확히 32바이트여야 한다.
- OAuth Attempt 쿠키 키와 같은 값을 사용할 수 없다.
- 설정 객체의 `toString()`, 바인딩 실패 예외와 로그에 키 원문을 포함하지 않는다.

### NotionTokenCipher

평문 token을 versioned AES-256-GCM 암호문으로 변환하고 복원하는 경계다.

- 형식: `v1.{iv}.{ciphertextAndTag}`
- IV: 암호화마다 새 12바이트 난수
- 인증 태그: 128비트
- Base64: URL-safe, padding 없음
- AAD: token 종류를 포함해 access 암호문과 refresh 암호문을 서로 바꿔 사용할 수 없게 한다.
- 암복호화 예외는 token, 키, 암호문 원문을 메시지에 포함하지 않는다.
- `toString()`은 token이나 키를 출력하지 않는다.

### NotionConnection

`notion_connections` 테이블에 대응하는 JPA Entity다. 서비스 사용자 한 명당 활성 Notion 연결 하나를 유지한다.

필드는 다음과 같다.

- `id`
- `serviceUserId`
- `workspaceId`
- `workspaceName` nullable
- `workspaceIcon` nullable
- `botId`
- `notionOwnerId`
- `tokenType`
- `accessTokenCiphertext`
- `refreshTokenCiphertext` nullable
- `duplicatedTemplateId` nullable
- `status` (`ACTIVE`)
- `createdAt`
- `updatedAt`

`service_user_id`에는 UNIQUE 제약을 둔다. 재연결은 새 행을 계속 추가하지 않고 해당 사용자의 token 암호문과 Workspace 메타데이터를 갱신한다. Entity에는 평문 token 필드와 평문 token을 받는 getter를 만들지 않는다.

### NotionConnectionRepository

`JpaRepository<NotionConnection, Long>`를 확장하고 `findByServiceUserId(Long)` 조회를 제공한다. callback 저장은 Service의 단일 트랜잭션 안에서 신규 생성 또는 기존 연결 갱신으로 처리한다.

### NotionOAuthCallbackService

callback 흐름을 다음 순서로 조정한다.

1. OAuth Attempt 쿠키를 소비해 삭제 응답을 먼저 설정한다.
2. 쿠키가 없으면 신뢰할 returnPath가 없으므로 redirect하지 않고 callback 요청을 400으로 거부한다.
3. query의 `state`와 Attempt의 `state`를 상수 시간 비교한다.
4. Notion이 `error`를 반환했으면 token 교환 없이 허용된 returnPath로 실패 redirect 결과를 만든다.
5. `NotionTokenClient`로 authorization code를 교환한다.
6. access token과 선택적 refresh token을 서로 다른 AAD로 암호화한다.
7. Workspace 메타데이터와 암호문을 `NotionConnectionRepository`에 저장하거나 갱신한다.
8. 허용된 프런트엔드 returnPath의 성공 redirect URI를 반환한다.

쿠키는 token 교환이나 DB 저장이 실패해도 이미 삭제된 상태를 유지한다. 동일 authorization code와 Attempt를 재사용할 수 없게 하기 위한 처리 순서다.

### Callback Controller

`GET /api/v1/notion/oauth/callback`을 제공한다.

- Notion 브라우저 redirect는 서비스 JWT Authorization 헤더를 보내지 않으므로 callback 경로만 정확히 `permitAll`로 등록한다.
- `POST /api/v1/notion/oauth/authorize`는 계속 인증 필수로 유지한다.
- Controller는 cookie, token 교환과 저장을 직접 수행하지 않고 Callback Service에 위임한다.
- 성공과 신뢰 가능한 실패는 HTTP redirect로 응답한다.
- 쿠키가 없거나 복호화할 수 없는 요청처럼 안전한 returnPath를 확보할 수 없는 경우 공통 오류 응답으로 400을 반환한다.

## Redirect 계약

성공:

```text
{frontendBaseUri}{returnPath}?notion=connected
```

실패:

```text
{frontendBaseUri}{returnPath}?notion=failed&reason={SAFE_REASON}
```

허용하는 실패 reason은 애플리케이션 내부 enum의 고정 값만 사용한다.

- `ACCESS_DENIED`
- `STATE_INVALID`
- `TOKEN_EXCHANGE_FAILED`
- `CONNECTION_SAVE_FAILED`

외부 오류 code·message, token, authorization code, state, Client Secret과 예외 메시지는 query parameter에 포함하지 않는다. URI는 문자열 연결 대신 `UriComponentsBuilder`로 생성한다.

## 오류 처리

- 쿠키 없음·변조·Attempt 만료: 신뢰할 returnPath를 Callback Service가 확보할 수 없으므로 400 공통 오류 응답
- state 불일치: token 교환과 저장 없이 `STATE_INVALID` redirect
- Notion 사용자 거부: token 교환 없이 `ACCESS_DENIED` redirect
- token 교환 실패: `TOKEN_EXCHANGE_FAILED` redirect
- 암호화 또는 DB 저장 실패: `CONNECTION_SAVE_FAILED` redirect
- 예상하지 못한 오류: 기존 `GlobalExceptionHandler`의 500 처리

외부 공급자 응답 body와 내부 예외 원문은 사용자 응답에 사용하지 않는다. 운영 로그에도 token, code, state, Basic Authorization 헤더와 암호화 키를 기록하지 않는다.

## 스키마 관리

현재 프로젝트는 Flyway나 Liquibase를 사용하지 않고 `schema.sql`을 기준 스키마로 관리하며 운영 설정은 `ddl-auto=validate`, `spring.sql.init.mode=never`다.

- `schema.sql`에 `notion_connections` DDL을 추가한다.
- `service_user_id`는 `users(id)`를 참조하고 UNIQUE 제약을 가진다.
- token 컬럼은 암호문 길이와 향후 versioned 형식을 수용하도록 `TEXT`를 사용한다.
- `ERD.md`에 동일한 테이블과 보안 규칙을 반영한다.
- 실제 PostgreSQL 환경에서는 배포 전에 변경된 DDL을 별도 운영 절차로 적용해야 한다.

## 테스트 전략

### Token 암호화

- 동일 token을 두 번 암호화하면 다른 암호문 생성
- access·refresh token 왕복 복원
- token 종류가 다른 AAD로 복호화되지 않음
- 변조 암호문 거부
- 키 길이 검증
- 예외·`toString()` 민감정보 비노출

### Connection 저장

- 신규 사용자 연결 생성
- 동일 사용자 재연결 시 기존 행 갱신
- DB와 Entity에 평문 token이 없음
- refresh token null 저장
- 사용자별 UNIQUE 제약

### Callback Service

- 정상 흐름의 처리 순서와 성공 redirect
- 쿠키 없음, 만료, 변조와 state 불일치
- Notion 사용자 거부
- token 교환 실패
- 암호화 실패와 저장 실패
- 실패 시 token 교환·암호화·저장 중 불필요한 후속 작업이 호출되지 않음

### Controller 보안 통합

- callback은 JWT 없이 접근 가능
- authorize endpoint는 계속 JWT 필수
- 성공·실패 Location 형식
- callback 응답과 Location에 민감정보 없음
- 성공 시 암호문 Connection 저장 확인

## 범위 밖

- refresh token을 사용한 갱신
- 만료·401 응답 기반 자동 token rotation
- 실제 Notion `/users/me` 또는 Page API 호출
- token key rotation 실행과 이전 key 보관소
- 연결 revoke와 삭제
- 팀 단위 다중 Workspace 연결
- 전체 Spring Security 구조 변경

## 알려진 제약

- 실제 PostgreSQL DDL 적용은 애플리케이션이 자동 수행하지 않는다.
- 한 사용자당 한 연결만 지원하며 다중 Workspace는 별도 설계가 필요하다.
- callback 성공은 token 발급과 암호화 DB 저장까지 의미하며 실제 Notion API 접근 가능 여부는 9단계에서 검증한다.
- 현재 `SecurityFilterChain`의 세션 정책 `IF_REQUIRED`는 코드 컨벤션의 무상태 원칙과 다르지만, 이번 6·7단계에서는 callback 경로와 직접 관련 없는 전체 세션 정책을 변경하지 않는다.
