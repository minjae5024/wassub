# Notion 문서 생성 API 설계

- 이슈: S15P11A502-152
- 브랜치: `feature/S15P11A502-152-notion-document-creation`
- 작성일: 2026-07-30

## 1. 목표

Workspace의 OWNER와 MEMBER가 서비스 DB에 저장된 목적별 Markdown 템플릿을 선택하면,
연결된 Notion Workspace의 ACTIVE Data Source 아래에 문서를 생성한다.

문서 제목은 사용자 입력 없이 템플릿 제목과 한국 날짜로 결정한다.

```text
{template.title} - yyyy-MM-dd
```

날짜 계산의 고정 시간대는 `Asia/Seoul`이다.

## 2. 확정된 제품 규칙

1. Notion 연결·DB bootstrap·템플릿 설정은 Workspace OWNER만 관리한다.
2. 문서 생성은 Workspace OWNER와 MEMBER 모두 할 수 있다.
3. 문서는 ACTIVE Database 매핑과 저장된 템플릿이 모두 있는 목적에 대해서만 생성한다.
4. 서비스가 제공하는 기본 템플릿은 없다.
5. 사용자가 저장한 Markdown을 별도 block 변환 없이 Notion의 `markdown` 필드에 전달한다.
6. 같은 날 같은 목적의 문서를 여러 개 만들 수 있다.
7. HTTP 재전송과 더블클릭에 의한 중복은 `Idempotency-Key`로 차단한다.
8. 서비스 API 경로에는 `/v1`과 같은 버전을 넣지 않는다.
9. 외부 Notion API의 `/v1/pages`와 필수 `Notion-Version` 헤더는 기존 설정을 사용하고,
   문서 생성 코드에 특정 버전을 새로 하드코딩하지 않는다.

## 3. 선행 통합 원칙

현재 원격 152 브랜치는 Notion 전용 `NotionTeam`을 소유 단위로 사용하지만 최종 사용자 흐름의
권한 기준은 서비스 `Workspace`다. 132 브랜치의 Workspace 기반 연결 계약을 기준으로 페이지,
Database, 템플릿, 문서 생성 기능을 정렬한다.

```text
notionTeamId                 -> workspaceId
notion_team_id               -> workspace_id
NotionTeamContextService     -> WorkspaceAuthorizationService
/api/notion/teams/{id}/...   -> /api/workspaces/{id}/integrations/notion/...
```

Notion 자체의 Workspace 역할은 서비스 권한 판단에 사용하지 않는다. GitLab Maintainer 여부는
서비스 Workspace 생성 자격이고, 생성 이후 Notion 기능의 권한은 `workspace_members.role`이
단일 기준이다.

## 4. 서비스 API

### 4.1 문서 생성

```http
POST /api/workspaces/{workspaceId}/integrations/notion/documents
Idempotency-Key: <client-generated-unique-key>
Content-Type: application/json
```

요청:

```json
{
  "purpose": "MEETING"
}
```

`purpose`는 네 고정 Database 목적 중 하나다.

```text
MEETING
DAILY_SCRUM
DECISION
TROUBLESHOOTING
```

최초 성공 응답은 HTTP 201이다.

```json
{
  "documentId": 15,
  "purpose": "MEETING",
  "title": "회의록 - 2026-07-30",
  "notionPageId": "provider-page-id",
  "url": "https://www.notion.so/provider-page-id",
  "replayed": false
}
```

완료된 `Idempotency-Key`의 재요청은 외부 호출 없이 HTTP 200으로 같은 결과를 반환하고
`replayed`만 `true`가 된다.

### 4.2 헤더 검증

`Idempotency-Key`는 앞뒤 공백을 제거한 뒤 1자 이상 128자 이하이어야 한다. 빈 값, 누락,
제한 초과는 HTTP 400으로 거부한다. 같은 Workspace 안에서만 유일하며 다른 Workspace는 같은
키를 사용할 수 있다.

## 5. Notion Create Page 요청

문서의 부모는 Database ID가 아니라 bootstrap 과정에서 저장한 `dataSourceId`다. 제목 속성명은
해당 `NotionDatabasePurpose`의 TITLE 속성 정의에서 얻는다.

```json
{
  "parent": {
    "type": "data_source_id",
    "data_source_id": "mapped-data-source-id"
  },
  "properties": {
    "회의명": {
      "title": [
        {
          "text": {
            "content": "회의록 - 2026-07-30"
          }
        }
      ]
    }
  },
  "markdown": "# 안건\n\n- [ ] 첫 번째 작업"
}
```

`markdown`은 `children`, `content`, Notion native `template`과 함께 보내지 않는다. Jackson이 JSON
전송을 위해 줄바꿈을 `\n`으로 이스케이프하지만, 서비스는 저장된 문자열을 직접 수정하거나
수동 이스케이프하지 않는다.

Notion 공식 Create Page API와 Markdown API 계약을 따른다.

- https://developers.notion.com/reference/post-page
- https://developers.notion.com/guides/data-apis/working-with-markdown-content

## 6. Markdown 저장 보존 규칙

현재 템플릿 엔티티는 Markdown을 저장할 때 전체 문자열에 `trim()`을 적용한다. 문서 생성에서
사용자가 저장한 본문을 그대로 재현하기 위해 다음 규칙으로 변경한다.

- `title`: 앞뒤 공백을 제거해 저장한다.
- `markdownContent`: 선행·후행 공백과 줄바꿈을 포함한 입력 문자열을 그대로 저장한다.
- `markdownContent.isBlank()`인 값은 거부한다.
- 기존 최대 길이 100,000자는 유지한다.
- 문서 생성 시 저장된 `markdownContent`를 추가 가공 없이 Client에 전달한다.

## 7. 생성 처리 흐름

```text
1. WorkspaceAuthorizationService.requireMember(userId, workspaceId)
2. Idempotency-Key 정규화와 길이 검증
3. workspaceId + key로 기존 생성 요청 조회
4. 완료된 같은 요청이면 저장 결과 반환
5. purpose의 ACTIVE Database 매핑 조회
6. 해당 매핑과 목적에 연결된 템플릿 조회
7. 한국 날짜로 문서 제목 생성
8. PROCESSING 생성 요청 row 선점
9. Workspace의 Notion access token 로드
10. POST /v1/pages 호출
11. page ID와 URL을 저장하고 COMPLETED 전환
12. HTTP 201 응답
```

Notion 호출은 기존 `NotionApiService` 경계를 통과한다. 401이면 토큰 갱신 후 한 번 재시도하고,
429이면 기존 Retry-After 정책을 사용한다.

## 8. 멱등성 저장 모델

새 테이블 `notion_document_creations`를 추가한다.

| 컬럼 | 의미 |
|---|---|
| `id` | 서비스 문서 생성 ID |
| `workspace_id` | 연결과 리소스를 소유한 서비스 Workspace |
| `requested_by_user_id` | 생성을 요청한 Workspace 멤버 |
| `purpose` | 네 고정 Database 목적 |
| `database_mapping_id` | 사용한 ACTIVE Database 매핑 |
| `template_setting_id` | 사용한 저장 템플릿 |
| `idempotency_key` | 클라이언트 요청 식별자 |
| `title` | 생성 시 확정된 문서 제목 |
| `status` | 생성 상태 |
| `notion_page_id` | 성공한 Notion Page ID |
| `url` | 성공한 Notion Page URL |
| `failure_code` | 실패 또는 조정 필요 원인 |
| `created_at` | 최초 요청 시각 |
| `updated_at` | 마지막 상태 변경 시각 |

`(workspace_id, idempotency_key)`에 unique 제약을 둔다. `database_mapping_id`와
`template_setting_id`는 생성 시 사용한 설정을 추적하기 위한 snapshot 참조다.

상태는 다음 네 가지다.

```text
PROCESSING
COMPLETED
FAILED
RECONCILIATION_REQUIRED
```

## 9. 중복과 복구 정책

- 같은 key와 같은 purpose가 `COMPLETED`면 외부 호출 없이 기존 결과를 반환한다.
- 같은 key에 다른 purpose가 들어오면 HTTP 409를 반환한다.
- 같은 key가 `PROCESSING`이면 HTTP 409를 반환한다.
- Notion이 명확히 거절한 요청은 `FAILED`로 기록한다.
- 네트워크 단절, provider 5xx, 응답 역직렬화 실패처럼 Page 생성 여부를 알 수 없으면
  `RECONCILIATION_REQUIRED`로 전환한다.
- `RECONCILIATION_REQUIRED`는 동일 key로 자동 POST하지 않는다.
- 장시간 남아 있는 `PROCESSING` row도 자동 재호출하지 않고 `RECONCILIATION_REQUIRED`로
  전환한다.
- 실패 후 명시적으로 새 생성을 원하면 클라이언트가 새 `Idempotency-Key`를 사용한다.

외부 Notion API는 우리 DB 트랜잭션과 원자적으로 묶을 수 없으므로 결과가 불명확한 상황에서
가용성보다 중복 방지를 우선한다.

## 10. 오류 계약

| 상황 | HTTP | 처리 |
|---|---:|---|
| Idempotency-Key 누락·형식 오류 | 400 | 외부 호출 없음 |
| Workspace 비멤버 | 403 | 외부 호출 없음 |
| ACTIVE Database 매핑 없음 | 409 | setup 미완료 |
| 저장 템플릿 없음 | 409 | template 미설정 |
| 같은 key에 다른 purpose | 409 | 요청 충돌 |
| 같은 key 처리 중 | 409 | 중복 호출 차단 |
| 결과 불명 요청 재호출 | 409 | 운영 조정 필요 |
| Notion 400 | 502 | provider 요청 거절 기록 |
| Notion 401 후 갱신 불가 | 409 | 재인증 필요 |
| Notion 403·404 | 502 | 권한·리소스 오류 기록 |
| Notion 429 재시도 소진 | 503 | rate limit 실패 기록 |
| Notion 5xx·network·invalid response | 503 | 결과 불명으로 기록 |

오류 응답에 access token, refresh token, Markdown 본문 또는 provider 응답 본문을 포함하거나
로그로 남기지 않는다.

## 11. 컴포넌트 경계

```text
NotionDocumentController
  HTTP 요청, Idempotency-Key 검증, 201/200 응답

NotionDocumentCreationService
  권한, 매핑, 템플릿 조회와 전체 생성 흐름 조율

NotionDocumentCreationStateService
  멱등성 선점, 완료, 실패, 결과 불명 상태 전이

NotionDocumentCreation
  생성 요청과 provider 결과를 보관하는 Entity

NotionApiService
  Workspace token 로드, 401 갱신, 429 재시도

NotionApiClient
  POST /v1/pages 요청과 응답 변환
```

기존 `MarkdownTemplateRenderer`와 `NotionDocumentBlock`은 Markdown을 block으로 변환하므로
확정된 직접 전달 방식과 맞지 않는다. 다른 사용처가 없음을 확인한 후 제거한다.

## 12. 테스트 전략

### Domain과 저장

- Markdown 선행·후행 줄바꿈과 공백이 그대로 저장되는지 검증한다.
- 상태 전이가 허용된 출발 상태에서만 가능한지 검증한다.
- `(workspace_id, idempotency_key)` 동시 선점이 하나만 성공하는지 검증한다.
- 같은 key와 다른 purpose가 충돌하는지 검증한다.

### Service

- OWNER와 MEMBER가 모두 문서를 생성할 수 있는지 검증한다.
- 비멤버가 403으로 거부되는지 검증한다.
- ACTIVE Database 매핑과 템플릿 누락을 각각 409로 검증한다.
- `Asia/Seoul` 경계 시각에서 제목 날짜가 올바른지 검증한다.
- 완료된 key 재요청이 Notion Client를 다시 호출하지 않는지 검증한다.
- 결과 불명 상태를 자동 재호출하지 않는지 검증한다.

### HTTP Client

- 요청 parent가 `data_source_id`인지 검증한다.
- 목적별 TITLE 속성명이 사용되는지 검증한다.
- `markdown` 문자열이 저장값과 동일한지 검증한다.
- 요청에 `children`, `content`, `template`이 없는지 검증한다.
- page ID와 URL을 안전하게 역직렬화하는지 검증한다.
- provider HTTP 상태와 network 오류를 기존 실패 enum으로 분류하는지 검증한다.

### Controller와 회귀

- Idempotency-Key 누락과 길이 제한을 검증한다.
- 최초 생성 201과 replay 200 응답을 검증한다.
- Notion 전체 테스트와 Workspace 권한 테스트를 함께 실행한다.

## 13. 범위 제외

- Notion에 이미 존재하는 Database 자동 검색과 매핑
- 네 Database 중 일부만 선택 생성
- 서비스 기본 템플릿
- Notion native Database template ID 관리
- Markdown을 Notion block 배열로 변환
- 생성 직후 문서 본문의 재조회와 비교
- 결과 불명 Page의 자동 provider 검색·복구
- 프런트엔드 버튼과 메뉴 연결

## 14. 완료 기준

1. Workspace OWNER와 MEMBER가 동일 API로 문서를 생성할 수 있다.
2. 제목이 `Asia/Seoul` 기준 템플릿 제목과 날짜로 생성된다.
3. 저장된 Markdown 원문이 Notion `markdown` 필드로 전달된다.
4. ACTIVE Database와 저장 템플릿이 없으면 외부 호출 전에 거부된다.
5. 같은 Idempotency-Key의 정상 재전송은 Notion Page를 추가 생성하지 않는다.
6. 결과가 불명확한 외부 오류에서 자동 재호출로 중복 Page를 만들지 않는다.
7. 서비스 API 경로에 버전 segment가 없다.
8. 기존 Notion 및 Workspace 관련 테스트가 모두 통과한다.
