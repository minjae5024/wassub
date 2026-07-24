# Notion OAuth Token 갱신 설계

- 상태: 승인
- 작성일: 2026-07-22
- 범위: 기존 단계 구분의 8단계 Token 갱신
- 제외: 9단계 실제 Notion API 호출, 401 응답 후 원래 API 요청 재시도

## 목표

저장된 Notion 연결에 refresh token이 있으면 사용자 개입 없이 token을 갱신하고, 새 token을 즉시 AES-256-GCM으로 다시 암호화해 저장한다. refresh를 지원하지 않거나 갱신이 불가능하면 연결을 `REAUTH_REQUIRED` 상태로 전환해 동일한 실패 호출이 반복되지 않게 한다.

## 현재 기반

- `NotionConnection`은 access token과 nullable refresh token의 AES-GCM 암호문을 저장한다.
- access token 만료 시각은 저장하지 않는다. 현재 token 교환 결과에도 `expires_in` 또는 `expires_at`이 없다.
- Notion API `2026-03-11` 공식 OpenAPI는 `grant_type=refresh_token`을 지원한다.
- refresh 응답은 `refresh_token` 필드를 포함하지만 값은 null일 수 있으며 만료 시각 필드는 제공하지 않는다.
- `NotionTokenCipher`는 access token과 refresh token을 목적별 AAD로 분리해 암복호화한다.
- `NotionTokenClient`는 authorization code 교환만 지원한다.
- 연결 상태는 현재 `ACTIVE` 하나만 존재한다.
- 실제 Notion API Client와 401 재시도 흐름은 아직 없다.

## 선택한 전략

### 갱신 시점

만료 시각을 사전에 계산하지 않는다. 9단계의 실제 Notion API Client가 401을 받았을 때 8단계 갱신 Service를 호출하도록 한다.

8단계에서는 다음 경계까지만 구현한다.

1. 서비스 사용자 연결 조회
2. 사용자별 연결 행 잠금
3. refresh 지원 여부 확인
4. refresh token 복호화
5. Notion refresh 요청
6. 새 token 재암호화 및 저장
7. 성공 또는 재인증 필요 결과 반환

401을 발생시킨 원래 Notion API 요청을 한 번 재시도하는 책임은 9단계에 둔다.

### 동시성 제어

PostgreSQL/JPA 비관적 쓰기 잠금을 사용한다.

- Repository는 `serviceUserId`로 연결을 조회할 때 `PESSIMISTIC_WRITE` 잠금을 획득한다.
- 동일 사용자의 refresh 요청은 한 번에 하나만 진행된다.
- 다른 사용자의 연결 행은 잠그지 않는다.
- 여러 애플리케이션 인스턴스에서도 DB가 갱신을 직렬화한다.
- 외부 HTTP 호출 동안 잠금과 트랜잭션이 유지되므로 Notion HTTP timeout을 반드시 제한한다.

현재 단계에서는 갱신 빈도가 낮고 구현과 실패 복구 흐름이 명확하다는 점을 우선한다. 향후 refresh 요청량이 증가하면 상태 선점 방식이나 분산 잠금으로 전환할 수 있다.

## 구성요소

### `NotionTokenRefreshClient`

refresh token을 Notion token endpoint로 교환하는 provider Client 경계다.

- 입력: refresh token 평문
- 출력: 새 access token, nullable 새 refresh token, token type
- 외부 요청 DTO와 응답 DTO는 Client 내부 전용 타입으로 둔다.
- authorization code 교환과 같은 HTTP Basic, `Notion-Version`, JSON 요청 정책을 재사용한다.
- 요청 body는 `grant_type=refresh_token`, `refresh_token={값}`을 사용한다.
- refresh token, Basic Authorization 헤더, 외부 오류 응답 원문을 로그나 예외 메시지에 포함하지 않는다.

현재 Notion 공식 문서가 정의한 `refresh_token` grant와 nullable refresh token 응답을 구현 계약으로 사용한다.

### `NotionTokenRefreshResult`

갱신에 필요한 내부 결과만 보관한다.

- `accessToken`: 필수
- `tokenType`: 필수이며 `bearer`만 허용
- `refreshToken`: nullable
- `toString()`에서 모든 token을 마스킹

Notion이 새 refresh token을 반환하지 않으면 기존 refresh token을 계속 사용한다. 새 refresh token을 반환하면 기존 값을 교체해 token rotation을 반영한다.

### `NotionConnectionRepository`

일반 조회와 별도로 사용자별 잠금 조회를 제공한다.

- `findByServiceUserIdForUpdate(Long serviceUserId)`
- `@Lock(LockModeType.PESSIMISTIC_WRITE)` 사용
- 연결이 없으면 갱신 불가 결과를 반환한다.

### `NotionTokenRefreshService`

갱신 처리 순서를 조율하는 트랜잭션 Service다.

1. 양수인 `serviceUserId`를 검증한다.
2. 연결 행을 비관적 잠금으로 조회한다.
3. 연결이 없거나 이미 `REAUTH_REQUIRED`면 외부 호출 없이 재인증 필요 결과를 반환한다.
4. refresh token 암호문이 없으면 `REAUTH_REQUIRED`로 변경한다.
5. refresh token을 `NotionTokenPurpose.REFRESH_TOKEN`으로 복호화한다.
6. `NotionTokenRefreshClient`를 호출한다.
7. 새 access token을 access 목적으로 암호화한다.
8. 새 refresh token이 있으면 암호화하고, 없으면 기존 refresh 암호문을 유지한다.
9. token type, 암호문, 상태, 수정 시각을 원자적으로 갱신한다.

성공 시 `REFRESHED`, 재인증이 필요하면 `REAUTH_REQUIRED` 결과를 반환한다. Controller나 외부 응답에 token을 반환하지 않는다.

## 연결 상태

`NotionConnectionStatus`에 다음 값을 사용한다.

- `ACTIVE`: 현재 token으로 연결을 사용할 수 있거나 갱신이 완료된 상태
- `REAUTH_REQUIRED`: refresh를 지원하지 않거나 복구 불가능한 인증 실패로 사용자의 OAuth 재연결이 필요한 상태

재연결 callback이 성공하면 기존 `NotionConnection.reconnect()`가 상태를 다시 `ACTIVE`로 변경한다.

## 실패 처리

| 상황 | 처리 |
|---|---|
| 연결 없음 | 외부 호출 없이 `REAUTH_REQUIRED` 결과 |
| 이미 재인증 필요 상태 | 외부 호출 없이 `REAUTH_REQUIRED` 결과 |
| refresh token 없음 | 상태를 `REAUTH_REQUIRED`로 변경 |
| refresh token 복호화 실패 | 상태를 `REAUTH_REQUIRED`로 변경하고 안전한 내부 오류 기록 |
| refresh 요청 400·401·403 | 복구 불가능한 인증 실패로 보고 `REAUTH_REQUIRED` 전환 |
| refresh 요청 429 | 상태를 바꾸지 않고 일시 실패 반환 |
| refresh 요청 5xx·네트워크 오류 | 상태를 바꾸지 않고 일시 실패 반환 |
| 응답 형식 오류 | 상태를 바꾸지 않고 공급자 응답 오류 반환 |
| DB 저장 실패 | 트랜잭션 rollback, 기존 암호문과 상태 유지 |

외부 오류 code, token, Client Secret, 암호문은 예외 메시지와 사용자 응답에 포함하지 않는다.

## timeout과 재시도

- refresh HTTP Client에 연결 timeout과 응답 timeout을 적용한다.
- 8단계 내부에서는 refresh HTTP 요청을 자동 재시도하지 않는다.
- 429의 `Retry-After`는 구조화된 실패 정보로 보존할 수 있지만 현재 단계에서 대기하거나 재호출하지 않는다.
- 9단계에서 하나의 원래 API 요청당 refresh 시도와 원래 요청 재시도를 각각 최대 한 번으로 제한한다.

## 테스트

### Client 테스트

- HTTP Basic과 필수 header
- refresh grant JSON body
- 정상 응답과 refresh token rotation
- nullable refresh token
- 필수 필드 누락과 token type 오류
- 400·401·403·429·5xx·네트워크 오류 매핑
- 요청·응답·예외·`toString()`의 민감정보 미노출

### Service 테스트

- 잠금 조회 사용
- refresh token 복호화 목적 확인
- 정상 갱신 후 access/refresh token 재암호화
- 새 refresh token이 없으면 기존 암호문 유지
- refresh 미지원 시 외부 호출 없이 `REAUTH_REQUIRED`
- 이미 `REAUTH_REQUIRED`인 연결은 외부 호출 차단
- 복구 불가능한 인증 실패 상태 전환
- 429·5xx·네트워크 실패 시 기존 `ACTIVE` 상태 유지
- 저장 실패 rollback 경계
- 재연결 후 `ACTIVE` 복귀

### 동시성 테스트

- 동일 사용자에 대한 두 갱신 요청이 잠금 조회를 통해 직렬화되는지 JPA 통합 테스트로 확인한다.
- 다른 사용자 연결은 독립적으로 처리되는 구조인지 Repository 잠금 범위를 확인한다.

## 제외 범위

- 실제 Notion 일반 API 호출
- 401을 발생시킨 API 요청의 자동 재시도
- 주기적·선제적 token 갱신 스케줄러
- Redis 분산 잠금
- refresh token이 없는 연결의 자동 OAuth 시작
- 브라우저 강제 redirect

## 운영 적용 전 확인

- 실제 응답의 refresh token rotation 여부
- refresh 요청의 공식 timeout·rate limit 정책
- PostgreSQL에 `notion_connection.status` 제약 변경이 필요한지 확인하고 DDL 반영
