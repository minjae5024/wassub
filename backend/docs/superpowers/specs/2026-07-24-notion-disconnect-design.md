# Notion 연결 해제 설계

## 목표

JWT 인증 사용자가 자신의 Notion OAuth token을 provider에서 폐기한 뒤 로컬 연결 정보를 안전하게 삭제할 수 있게 한다.

## API 계약

- `DELETE /api/notion/connection`
- 사용자 ID는 기존 JWT Principal에서만 가져온다.
- 연결이 없거나 정상적으로 해제되면 `204 No Content`를 반환한다.
- 요청 body, query parameter와 `X-User-Id` Header에서 사용자 ID를 받지 않는다.

## 처리 순서

1. 사용자 ID로 연결 row를 비관적 잠금 조회한다.
2. 연결이 없으면 외부 호출 없이 성공 처리한다.
3. access token 암호문을 전용 Cipher로 복호화한다.
4. Notion `POST /v1/oauth/revoke`를 HTTP Basic 인증으로 호출한다.
5. `200` 성공 응답의 JSON `request_id`가 표준 UUID인지 검증한 뒤에만 같은 트랜잭션에서 연결 row를 삭제한다.
6. `400`은 invalid token이라고 단정할 수 없는 provider 계약 또는 요청 오류로 보아 로컬 연결을 보존한다.
7. 빈 본문·형식 오류·누락/비정상 `request_id`, `401`, `403`, `429`, `5xx`, 네트워크 실패면 연결을 보존하고 안전한 오류로 응답한다.

## 동시성과 트랜잭션

기존 token 갱신과 동일한 `findByServiceUserIdForUpdate`를 사용한다. 잠금을 획득한 트랜잭션 안에서 revoke와 삭제를 수행하여 refresh, 재연결, 연결 해제가 같은 사용자 row를 동시에 변경하지 못하게 한다. 외부 HTTP 호출 동안 DB 잠금을 보유하는 비용은 있지만, 현재 프로젝트의 token refresh 정책과 일관성을 우선한다.

## 구성요소

- `NotionTokenRevokeClient`: 애플리케이션이 의존하는 provider revoke 경계
- `RestClientNotionTokenRevokeClient`: Basic 인증, JSON body와 실패 분류를 담당하는 HTTP 구현
- `NotionTokenRevokeFailure`: 안전한 실패 종류
- `NotionTokenRevokeException`: token과 외부 오류 원문이 없는 예외
- `NotionConnectionDisconnectService`: 잠금 조회, 복호화, revoke, 삭제 순서를 조정
- `NotionConnectionDisconnectOutcome`: 실제 해제와 이미 미연결 상태를 구분하는 내부 결과
- `NotionConnectionController`: JWT 사용자 ID로 Service를 호출하고 204를 반환

## 보안 규칙

- access token은 revoke 요청 body에서만 평문으로 사용한다.
- access token, 암호문, Client Secret, Basic Authorization Header와 provider 오류 원문을 로그·예외·응답에 포함하지 않는다.
- 복호화 실패 시 외부 폐기를 보장할 수 없으므로 DB 연결을 삭제하지 않는다.
- provider 폐기를 확인할 수 없는 일시 장애에서도 DB 연결을 삭제하지 않는다.

## 검증

- 올바른 revoke URI, Basic Header, Notion-Version, JSON token body
- request_id가 검증된 200 성공, 400 보수 분류와 로컬 연결 보존
- 401/403, 429, 5xx, 네트워크 오류 분류와 민감정보 미노출
- 연결 없음의 멱등 처리와 외부 호출 없음
- 검증된 200 성공에서만 삭제한다. `TOKEN_REJECTED`는 기존 Service의 호환성 fallback일 뿐 HTTP Client가 생성하지 않는다.
- provider·복호화 실패 시 연결 유지
- 비관적 잠금 조회 사용
- 미인증 DELETE 401, 인증 사용자 204, JWT 사용자 ID 전달
