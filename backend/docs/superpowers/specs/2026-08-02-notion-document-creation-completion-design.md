# Notion 문서 생성 백엔드 완성 설계

## 상태

- 기준 브랜치: `origin/feature/S15P11A502-152-notion-document-creation`
- 기준 커밋: `bf28833`
- 범위: 백엔드 문서 생성 기능 완성
- 제외: 프런트엔드 API 연결과 화면 구현

## 목표

Workspace의 OWNER 또는 MEMBER가 저장된 Markdown 템플릿으로 Notion 문서를 생성할 수 있는 서비스 API를 제공한다. 동일 요청의 재전송은 서버가 멱등하게 처리하며, Notion의 처리 결과를 확정할 수 없는 경우 자동 재호출로 중복 문서를 만들지 않는다.

완료 조건은 다음과 같다.

- `POST /api/workspaces/{workspaceId}/integrations/notion/documents`가 동작한다.
- 요청은 `Idempotency-Key`와 문서 용도(`purpose`)를 받는다.
- ACTIVE Database 매핑과 저장된 사용자 템플릿만 사용한다.
- Markdown 원문을 Notion Page 생성 요청의 `markdown` 필드로 직접 전달한다.
- 최초 성공은 `201`, 완료된 요청의 replay는 `200`을 반환한다.
- 생성 상태가 DB에 남고 동시 요청에서도 Notion POST는 한 번만 실행된다.
- Provider 결과가 불명확하면 `RECONCILIATION_REQUIRED`로 남기고 자동 재시도를 막는다.
- 전체 백엔드 테스트와 문서 생성 집중 테스트가 통과한다.

## 비목표

- Notion 화면과 프런트 API Client 구현
- 관리자용 수동 reconciliation API
- 템플릿 삭제 또는 서비스 기본 템플릿 복원
- 생성된 Notion 문서의 수정, 삭제, 동기화
- 새로운 외부 라이브러리나 migration framework 도입

## 구현 기준과 기존 작업 재사용

최신 원격 152를 기준으로 새 격리 브랜치를 만든다. `feature/S15P11A502-152-notion-document-creation-sdd-fast`를 통째로 rebase하거나 merge하지 않는다. 다음 로컬 커밋은 구현과 테스트의 참고 자료로 사용하고, 최신 Workspace 계약에 맞는 변경만 커밋 단위로 선별 이식한다.

| 커밋 | 재사용 대상 |
|---|---|
| `5abbf80` | Markdown 직접 Page 요청 계약 |
| `24a7317` | Page 요청 헤더 검증 |
| `9dd9ae7` | 문서 생성 상태와 Repository |
| `a5172ec` | 오래된 PROCESSING 요청의 reconciliation 전환 |

템플릿 관련 중복 커밋, 문서 전용 rewrite 커밋, 현재 worktree의 미커밋 변경은 이식하지 않는다. 충돌이 발생하면 로컬 구현보다 `bf28833`의 Workspace 소유권, Repository, 예외 계약을 우선한다.

## 구조

```text
NotionDocumentController
        |
        v
NotionDocumentCreationService
        |-- WorkspaceAuthorizationService
        |-- NotionDatabaseMappingRepository
        |-- NotionTemplateSettingRepository
        |-- NotionDocumentCreationStateService
        `-- NotionApiService
                    |
                    v
             POST /v1/pages
```

각 구성요소의 책임은 다음과 같다.

- `NotionDocumentController`: 인증 사용자, Workspace ID, 멱등키와 요청 본문을 검증하고 HTTP 상태를 결정한다.
- `NotionDocumentCreationService`: 권한, Database 매핑, 템플릿, 멱등 선점, Provider 호출과 결과 확정을 순서대로 조립한다.
- `NotionDocumentCreationStateService`: 짧은 독립 트랜잭션으로 생성 선점과 상태 변경만 처리한다.
- `NotionApiService`: Workspace의 Notion token을 사용해 Markdown Page 생성을 호출하고 기존 401 refresh 및 429 retry 경계를 적용한다.
- `RestClientNotionApiClient`: Notion HTTP 요청과 응답 변환만 담당한다.

외부 Notion 호출은 DB 트랜잭션 안에서 수행하지 않는다.

## Provider Page 생성 계약

`NotionApiClient.createPage`의 최종 계약은 다음과 같다.

```java
NotionCreatedPage createPage(
        String accessToken,
        String dataSourceId,
        String titlePropertyName,
        String title,
        String markdown);
```

요청 body는 `parent.data_source_id`, 제목 property와 `markdown`을 포함한다. `children`은 보내지 않는다. 이에 따라 `MarkdownTemplateRenderer`, `NotionDocumentBlock`과 관련 테스트를 제거한다.

HTTP 400은 `NotionApiFailure.BAD_REQUEST`로 분류한다. 기존의 401 token refresh 1회와 429 backoff retry 1회는 유지한다. 빈 page ID 또는 URL은 `INVALID_RESPONSE`다.

## 저장 모델

`NotionDocumentCreation`은 요청의 멱등 상태와 Provider 결과를 저장한다.

| 필드 | 의미 |
|---|---|
| `id` | 내부 생성 식별자 |
| `workspaceId` | 요청 Workspace |
| `requestedByUserId` | 요청 사용자 |
| `purpose` | 문서 용도 |
| `databaseMappingId` | 사용한 ACTIVE Database 매핑 |
| `templateSettingId` | 사용한 저장 템플릿 |
| `idempotencyKey` | 클라이언트 요청 식별자, 최대 128자 |
| `title` | 요청 시 확정한 문서 제목 |
| `status` | 생성 상태 |
| `notionPageId` | 성공한 Notion Page ID |
| `url` | 성공한 Notion Page URL |
| `failureCode` | 안전한 내부 실패 코드 |
| `createdAt`, `updatedAt` | 생성 및 변경 시각 |

DB는 `(workspace_id, idempotency_key)` unique 제약을 둔다.

상태는 다음 네 가지다.

- `PROCESSING`: 멱등 선점이 끝났고 Provider 결과를 기다리는 상태
- `COMPLETED`: page ID와 URL이 확정된 상태
- `FAILED`: Provider가 문서를 만들지 않았음을 확정할 수 있는 상태
- `RECONCILIATION_REQUIRED`: 문서 생성 여부를 확정할 수 없는 상태

허용 전이는 다음으로 제한한다.

```text
신규 -> PROCESSING
PROCESSING -> COMPLETED
PROCESSING -> FAILED
PROCESSING -> RECONCILIATION_REQUIRED
FAILED -> PROCESSING
만료된 PROCESSING -> RECONCILIATION_REQUIRED
```

`COMPLETED`와 `RECONCILIATION_REQUIRED`는 자동 재선점하지 않는다.

## 멱등 선점

`NotionDocumentCreationStateService`는 다음 메서드를 제공한다.

```java
NotionDocumentCreationClaim claim(
        Long workspaceId,
        Long userId,
        NotionDatabasePurpose purpose,
        Long databaseMappingId,
        Long templateSettingId,
        String idempotencyKey,
        String title);

NotionDocumentCreation complete(Long id, String pageId, String url);
void fail(Long id, NotionDocumentFailureCode failureCode);
void requireReconciliation(Long id, NotionDocumentFailureCode failureCode);
```

각 메서드는 `REQUIRES_NEW` 트랜잭션으로 실행한다.

- 신규 key는 `PROCESSING` row를 저장하고 새 요청임을 반환한다.
- `COMPLETED` key는 저장된 결과를 replay한다.
- 같은 key에 다른 `purpose`를 사용하면 충돌이다.
- `PROCESSING` key는 중복 Provider 호출을 막기 위해 충돌이다.
- `FAILED` key는 같은 purpose일 때 현재 매핑과 템플릿 snapshot으로 다시 선점할 수 있다.
- `RECONCILIATION_REQUIRED` key는 운영 확인 전까지 충돌이다.
- 동시 insert의 unique 제약 위반은 기존 row를 다시 조회해 같은 판정을 수행한다.

오래된 `PROCESSING`을 자동으로 다시 호출하지 않는다. lease는 `updatedAt`부터 고정 10분이며 정확히 10분인 경계는 활성으로 유지한다. 그 이후 잠금 조회에서 `RECONCILIATION_REQUIRED`로 전환한다.

## 문서 생성 흐름

`NotionDocumentCreationService.create`는 다음 순서를 지킨다.

1. `WorkspaceAuthorizationService.requireMember`로 OWNER와 MEMBER를 허용한다.
2. Workspace와 요청 purpose에 해당하는 ACTIVE Database 매핑을 조회한다.
3. 해당 매핑에 연결된 저장 템플릿을 조회한다.
4. `Asia/Seoul` 기준 날짜로 `<템플릿 제목> - yyyy-MM-dd` 제목을 확정하고, 요청 purpose의 `NotionDatabasePurpose.titlePropertyName()`으로 선택한 title property에 전송한다 (`MEETING`은 `회의명`).
5. 상태 서비스에서 멱등키를 선점한다.
6. replay면 Notion을 호출하지 않고 저장 결과를 반환한다.
7. 신규 요청이면 Markdown 원문을 `NotionApiService.createPage`에 전달한다.
8. Provider 결과에 따라 `COMPLETED`, `FAILED`, `RECONCILIATION_REQUIRED`를 먼저 저장한다.
9. 저장된 결과 또는 안전한 API 오류를 반환한다.

템플릿 Markdown은 trim하거나 변환하지 않고 저장된 원문 그대로 전달한다.

## 서비스 API

요청:

```http
POST /api/workspaces/10/integrations/notion/documents
Idempotency-Key: request-1
Content-Type: application/json

{
  "purpose": "MEETING"
}
```

성공 응답 데이터는 다음 필드를 제공한다.

```json
{
  "creationId": 100,
  "purpose": "MEETING",
  "title": "주간 회의록 - 2026-08-02",
  "status": "COMPLETED",
  "notionPageId": "page-1",
  "url": "https://www.notion.so/page-1",
  "replayed": false
}
```

- 최초 성공: `201 Created`, `replayed=false`
- 완료된 요청 replay: `200 OK`, `replayed=true`
- `Idempotency-Key` 누락, blank 또는 128자 초과: `400 Bad Request`
- 비멤버: `403 Forbidden`

## 실패 분류와 HTTP 응답

상태를 저장한 다음 예외를 반환한다.

| 조건 | 저장 상태 | HTTP |
|---|---|---:|
| ACTIVE 매핑 또는 템플릿 없음 | 생성 row 없음 | 409 |
| 같은 key 처리 중 | 기존 `PROCESSING` 유지 | 409 |
| 같은 key의 purpose 불일치 | 기존 상태 유지 | 409 |
| reconciliation 필요 key | 기존 상태 유지 | 409 |
| Notion 400, 403, 404 | `FAILED` | 502 |
| refresh 후에도 401 | `FAILED` | 409 |
| 429 retry 소진 | `FAILED` | 503 |
| Notion 5xx | `RECONCILIATION_REQUIRED` | 503 |
| network 오류 | `RECONCILIATION_REQUIRED` | 503 |
| 빈 ID/URL 등 invalid response | `RECONCILIATION_REQUIRED` | 503 |
| 분류하지 못한 Provider 오류 | `RECONCILIATION_REQUIRED` | 503 |

응답과 로그에는 Provider 원문 body, access token, refresh token을 포함하지 않는다.

## 테스트 전략

구현은 TDD 순서로 진행한다.

1. RestClient 요청 body, 헤더, 오류 분류 테스트
2. 상태 전이와 unique 제약 Repository 테스트
3. 멱등 선점, replay, 충돌, 재시도와 만료 처리 테스트
4. 권한, 매핑, 템플릿, 성공과 실패 상태 확정 서비스 테스트
5. `201`, `200 replay`, `400`, `403`, `409`, `502`, `503` Controller 테스트
6. Notion 집중 테스트
7. 전체 백엔드 테스트
8. 최신 develop 통합 후 전체 백엔드 테스트 재실행

실제 Notion Workspace를 사용하는 수동 E2E는 자동 테스트와 별도로 수행한다. 최소 시나리오는 최초 생성, 같은 key replay, 다른 key 추가 생성, 권한 없는 사용자 거부다.

## 문서화

- `backend/docs/ERD.md`에 `NOTION_DOCUMENT_CREATIONS` 관계와 unique 제약을 추가한다.
- `backend/docs/notion-document-api.md`에 요청, 최초 성공, replay, 오류 표와 멱등키 사용법을 기록한다.
- 기존 설계와 구현이 다르면 이 문서를 최종 계약으로 사용하고 역사적 문서는 폐기 여부를 명시한다.

## 구현 완료 기준

- 문서 생성 관련 신규 집중 테스트가 모두 통과한다.
- 전체 백엔드 테스트가 통과한다.
- `git diff --check`가 통과한다.
- `MarkdownTemplateRenderer`, `NotionDocumentBlock`, `children` Page 생성 계약이 운영 코드에서 제거된다.
- 문서 생성 Controller, Service, 상태 Service, Entity와 Repository가 존재한다.
- 실제 Notion 수동 E2E 결과를 기록한다.
- 프런트 변경은 포함하지 않는다.
