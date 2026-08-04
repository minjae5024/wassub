# Notion 페이지 Markdown 조회 API 설계

## 목표

인증된 WASSUB 워크스페이스 멤버가 `pageId`로 Notion 페이지 본문을 조회하면,
Notion Markdown API가 반환한 `markdown` 문자열을 변환이나 후처리 없이 전달한다.

## 범위

- 공개 API는 `GET /api/workspaces/{workspaceId}/integrations/notion/pages/{pageId}/markdown`이다.
- Provider API는 `GET /v1/pages/{pageId}/markdown`을 사용한다.
- `include_transcript`는 전송하지 않아 Notion 기본값 `false`를 사용한다.
- 정상적인 access token 상태에서는 Provider 본문 API를 정확히 한 번 호출한다.
- 첫 호출이 `401 Unauthorized`이면 기존 토큰 갱신 정책에 따라 갱신 후 한 번만 재시도한다.
- Provider 응답의 `markdown`만 공개한다.
- `truncated`, `unknown_block_ids`, `developer_survey`, `request_id`는 공개하지 않는다.
- `unknown_block_ids`를 추가 조회하거나 여러 Markdown 문자열을 합치지 않는다.
- 페이지 제목, 속성, 최종 수정 시각을 얻기 위한 별도 API를 호출하지 않는다.

## 공개 API 계약

### 요청

```http
GET /api/workspaces/{workspaceId}/integrations/notion/pages/{pageId}/markdown
Authorization: Bearer <WASSUB JWT>
```

`workspaceId`는 WASSUB 워크스페이스 식별자이고 `pageId`는 Notion 페이지 식별자다.
요청자는 해당 WASSUB 워크스페이스의 멤버여야 한다.

### 성공 응답

```json
{
  "success": true,
  "data": {
    "markdown": "Notion에서 받은 Markdown 원문"
  }
}
```

공개 응답 DTO는 `markdown` 필드 하나만 가진다. Markdown 문자열의 줄바꿈,
Notion 확장 태그 및 기타 내용은 애플리케이션에서 수정하지 않는다.

## 구조와 책임

### Controller

기존 `NotionWorkspacePageController`는 다음 책임만 추가로 가진다.

1. JWT principal과 경로 변수를 받는다.
2. `NotionWorkspacePageService`에 `userId`, `workspaceId`, `pageId`를 전달한다.
3. Service가 `WorkspaceAuthorizationService.requireMember(userId, workspaceId)`로 멤버 권한을 검증한다.
4. 결과를 `NotionPageMarkdownResponse`로 변환해 공통 `ApiResponse`로 감싼다.

### Service

기존 `NotionWorkspacePageService`는 멤버 권한을 검사한 뒤 `NotionApiService`에 조회를
위임한다. `NotionApiService`에 페이지 Markdown 조회 메서드를 추가한다. 이 메서드는 기존
access token 조회 및 첫 `401` 시 갱신 후 한 번 재시도하는 공통 실행 경로를 사용한다.
`401`이 아닌 Provider 오류에는 토큰 갱신을 시도하지 않는다. 재시도도 `401`이면
재연결이 필요한 상태로 변환한다.

### Client

`NotionApiClient`에 페이지 Markdown 조회 계약을 추가하고
`RestClientNotionApiClient`가 이를 구현한다. Client는 다음 작업을 수행한다.

- 설정된 Notion API base URI에 `v1/pages/{pageId}/markdown` 경로를 안전하게 조합한다.
- Bearer access token, `Accept: application/json`, `Notion-Version: 2026-03-11`을 전송한다.
- Provider 성공 응답을 내부 DTO로 역직렬화하고 `markdown` 값을 반환한다.
- 빈 `pageId`, 빈 access token, 누락되거나 잘못된 성공 응답을 거부한다.
- Provider 오류 본문과 토큰을 예외 메시지에 복사하지 않는다.

내부 Provider DTO는 향후 호환성을 위해 필요한 응답 필드를 역직렬화할 수 있지만,
공개 계층에는 `markdown`만 전달한다.

## 데이터 흐름

1. 클라이언트가 WASSUB JWT, `workspaceId`, `pageId`와 함께 공개 API를 호출한다.
2. Controller가 Service에 요청을 위임하고 Service가 워크스페이스 멤버십을 검증한다.
3. Service가 해당 워크스페이스의 공유 Notion access token을 로드한다.
4. Client가 Notion Markdown API를 호출한다.
5. 성공하면 Notion 응답의 `markdown` 문자열을 그대로 공개 응답에 담는다.
6. 첫 호출이 `401`이면 Service가 기존 정책으로 token을 갱신하고 4~5단계를 한 번 반복한다.

## 오류 처리

기존 Notion 공통 오류 분류와 `GlobalExceptionHandler` 매핑을 재사용한다.

| 상황 | 공개 HTTP 상태 |
| --- | --- |
| 유효하지 않은 요청 또는 `pageId` | 400 |
| Notion 권한 부족 | 403 |
| 페이지 없음 또는 연결에 공유되지 않음 | 404 |
| 저장된 연결 없음 또는 재인증 필요 | 409 |
| Notion 요청 한도 초과 | 429 |
| Notion 서비스 장애 | 503 |
| 네트워크 오류 또는 처리 불가능한 Provider 응답 | 502 |

오류 응답과 로그에 access token, Provider 오류 본문 또는 페이지 Markdown을 포함하지 않는다.
Provider `request_id`는 현재 공통 오류 정책이 허용하는 경우에만 안전한 추적 값으로 로그에
남길 수 있으며 공개 응답에는 포함하지 않는다.

## 잘림과 미지원 블록 정책

Notion은 큰 페이지, 권한이 없는 하위 콘텐츠 또는 일부 미지원 블록에 대해
`truncated=true`와 `unknown_block_ids`를 반환할 수 있다. 이 API는 Provider 응답을 한 번만
사용한다는 요구사항에 따라 누락 블록을 재조회하지 않는다. 반환된 `markdown` 안의
`<unknown>` 등 Notion 확장 표현도 수정하지 않는다.

## 테스트 전략

### Controller 테스트

- 워크스페이스 멤버에게 `{data: {markdown}}` 계약으로 응답한다.
- 멤버십 검증에 `userId`와 `workspaceId`를 전달한다.
- 공개 응답에 Provider 메타데이터가 포함되지 않는다.

### Client 테스트

- 올바른 URI와 공통 인증·버전 헤더로 GET 요청한다.
- Provider의 `markdown` 문자열을 내용 변경 없이 반환한다.
- 빈 `pageId`와 빈 token을 실제 HTTP 요청 전에 거부한다.
- 빈 본문, 누락된 `markdown`, 잘못된 JSON을 안전한 응답 오류로 분류한다.
- `400`, `401`, `403`, `404`, `409`, `429`, `5xx` 및 네트워크 오류를 공통 실패 유형으로 변환한다.

### Service 테스트

- 정상 상태에서 Client를 한 번 호출하고 token 갱신을 호출하지 않는다.
- 첫 `401`에서 token을 갱신하고 새 token으로 정확히 한 번 재시도한다.
- `401` 이외 오류에서는 갱신하지 않는다.
- 두 번째 `401`은 재연결 필요 상태로 변환한다.

### 회귀 검증

- Notion 패키지 전체 테스트를 실행한다.
- 전체 백엔드 테스트를 실행한다.
- `git diff --check`로 공백 오류를 확인한다.

## 완료 조건

- 승인된 공개 경로로 페이지 Markdown을 조회할 수 있다.
- 정상 token에서 Notion 페이지 Markdown API 호출은 한 번뿐이다.
- 응답에는 `markdown`만 포함되고 그 문자열은 애플리케이션에서 변경되지 않는다.
- 추가 페이지, 블록 또는 누락 블록 조회가 발생하지 않는다.
- 기존 401 token 갱신·1회 재시도 및 Notion 오류 정책이 유지된다.
- 관련 단위 테스트와 전체 백엔드 테스트가 통과한다.
