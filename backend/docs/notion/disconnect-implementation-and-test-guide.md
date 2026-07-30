# Notion 연결 해제 구현 및 테스트 가이드

> 이 문서는 당시 사용자 소유 구현의 이력이다. 현재 OWNER 전용 워크스페이스 공유 연결 해제
> 계약은 [ADR-0009](../adr/0009-notion-workspace-owned-shared-connection.md)와
> [Notion 연동 흐름](../flows/notion-integration.md)을 기준으로 한다.

## 설계 원칙

연결 해제는 Notion Provider의 토큰 폐기와 로컬 연결 삭제를 하나의 순서로 조율한다. 인증된 사용자 자신의 연결만 대상으로 하며, Provider에서 폐기가 확인되기 전에는 로컬 데이터를 삭제하지 않는다. 이 원칙으로 네트워크 장애나 Provider 응답 이상이 발생해도 재시도 가능한 연결 정보를 보존한다.

동일 사용자의 연결 해제와 재연결/토큰 갱신이 경합하지 않도록 연결 행을 비관적으로 잠근다. 잠금 획득부터 Provider revoke와 삭제까지는 하나의 트랜잭션 경계에서 직렬화한다.

## DELETE `/api/notion/connection` 흐름

1. Spring Security가 검증한 JWT의 `@AuthenticationPrincipal Long userId`만 사용한다. 요청 파라미터나 body의 사용자 ID는 받거나 신뢰하지 않는다.
2. `NotionConnectionDisconnectService`가 `findByServiceUserIdForUpdate`로 해당 사용자의 연결을 비관적 쓰기 잠금으로 조회한다.
3. 연결이 없으면 이미 해제된 상태로 처리한다. 연결이 있으면 저장된 access-token 암호문을 `ACCESS_TOKEN` 목적값으로 복호화한다.
4. `NotionTokenRevokeClient`가 Notion revoke endpoint에 요청한다. 정상 완료는 HTTP 200, JSON 본문, 유효한 UUID 형식의 `request_id`가 모두 확인된 경우다.
5. 성공이 검증되면 로컬 `notion_connection` 행을 삭제한다. 기존 호환 처리인 `TOKEN_REJECTED`도 이미 Provider에서 무효화된 토큰으로 보고 삭제한다.
6. Controller는 연결 해제와 이미 해제된 상태 모두 본문 없는 `204 No Content`를 반환한다. 따라서 같은 DELETE를 반복해도 멱등하다.

JWT principal이 아닌 값으로 다른 사용자의 연결을 지정할 수 없으므로 소유권은 URL이나 body가 아니라 인증 경계에서 보장된다.

## 실패 시 보존 규칙

복호화 실패, revoke 네트워크 실패, Provider 400/401/403/429/5xx, 응답 형식 오류, 또는 성공 응답의 `request_id` 검증 실패에서는 예외를 반환하고 연결 행을 보존한다. 특히 Provider의 400은 토큰이 이미 폐기되었다고 단정할 수 없으므로 삭제하지 않는다.

revoke 요청은 HTTP Basic 인증, JSON `Content-Type`/`Accept`, 설정된 `Notion-Version`을 사용한다. access token은 revoke JSON body에만, Client Secret은 Basic 인증 헤더에만 존재해야 한다. access token, 암호문, Client Secret, Basic 헤더, Provider 원문은 로그·예외 메시지·응답·`toString()`에 포함하지 않는다. revoke 요청 DTO는 문자열 표현에서 토큰을 마스킹한다.

## 자동 테스트

백엔드 디렉터리에서 다음을 실행한다.

```powershell
.\gradlew.bat test --tests '*RestClientNotionTokenRevokeClientTest' --tests '*NotionConnectionDisconnectServiceTest' --tests '*NotionConnectionControllerTest' --console=plain
.\gradlew.bat test --tests '*NotionOAuthConfigurationTest' --tests '*NotionOAuthPropertiesTest' --tests '*GlobalExceptionHandlerTest' --console=plain
.\gradlew.bat test --tests 'com.sixmen.backend.integration.notion.*' --console=plain
.\gradlew.bat test --console=plain --rerun-tasks
```

첫 명령은 HTTP revoke 계약, 성공 응답 검증, 실패 분류, 잠금·보존·멱등성, JWT 기반 Controller 응답을 집중 검증한다. 두 번째 명령은 설정과 안전한 오류 변환을, 세 번째 명령은 Notion 전체 범위를 확인한다. 마지막 전체 테스트는 다른 도메인을 포함한 저장소 회귀 정보로 기록한다.

## Postman 실제 OAuth 연결 후 해제 검증

OAuth 연결 준비와 callback 처리 방법은 [Notion OAuth Postman 가이드](notion-oauth-postman-guide.md)를 따른다. 발급받은 서비스 JWT를 Postman 환경의 `accessToken`에 저장한 뒤 아래 순서로 검증한다.

1. OAuth authorize와 browser 승인/callback을 완료해 Notion 연결을 만든다.
2. 다음 진단 요청이 `200 OK` 및 공개 가능한 Bot/Workspace 정보만 반환하는지 확인한다.

   ```http
   GET {{baseUrl}}/api/notion/connection/diagnosis
   Authorization: Bearer {{accessToken}}
   ```

3. 같은 JWT로 연결을 해제한다. 응답은 body 없는 `204 No Content`여야 한다.

   ```http
   DELETE {{baseUrl}}/api/notion/connection
   Authorization: Bearer {{accessToken}}
   ```

4. 동일 DELETE를 다시 보내도 body 없는 `204 No Content`인지 확인한다.
5. 진단 요청을 다시 보내 연결이 사라졌음을 확인한다. 현재 구현의 진단 경로는 연결이 없으면 정상 Bot 정보를 반환할 수 없으므로, 안전한 Notion 오류 응답을 기대한다.
6. PostgreSQL에서 해당 사용자의 행이 삭제됐는지 확인한다. 토큰 값이나 암호문 자체는 조회하거나 기록하지 않는다.

   ```sql
   SELECT service_user_id, workspace_id, status
   FROM notion_connection
   WHERE service_user_id = :service_user_id;
   ```

   결과 행이 없어야 한다. `:service_user_id`에는 JWT가 인증한 테스트 사용자 ID를 사용한다.

## Versionless API 경로

현재 공개 연결 경로는 `/api/notion/connection`이다. Postman과 프런트엔드도 이 versionless 경로를 사용해야 한다.

## 2026-07-27 최신 develop 기준 검증 결과

- 반영한 `origin/develop`: `e417b3b`
- Notion 패키지 경로: `com.sixmen.backend.integration.notion`
- revoke Client, 연결 해제 Service·Controller, OAuth 설정·속성, 전역 Notion 오류 처리 집중 테스트: 통과
- Notion 전체 범위 테스트(`com.sixmen.backend.integration.notion.*`): 통과
- 두 명령 모두 `BUILD SUCCESSFUL`
- 최신 develop 대비 충돌 표식 및 whitespace 오류: 없음

연결 해제 브랜치의 합격 조건은 위 집중 테스트와 Notion 전체 범위 검증이다. Auth와 Mattermost 등 변경 범위 밖의 도메인은 이번 최신화의 필수 검증 범위에서 제외한다.
