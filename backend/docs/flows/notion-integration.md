# Workspace Notion 연동

## 현재 계약

Notion 연결과 모든 파생 리소스의 서비스 소유 단위는 WASSUB `Workspace`다. 별도의
`NotionTeam`·Notion 전용 멤버십·초대 모델은 사용하지 않는다. `Workspace`의 `OWNER`가 OAuth
연결·해제와 Database 생성을 관리하고, 모든 `OWNER`와 `MEMBER`가 템플릿·공용 중요문서·본인의
즐겨찾기를 조회·관리한다.

`NotionConnection.serviceWorkspaceId`는 WASSUB Workspace ID이고,
`NotionConnection.workspaceId`는 provider가 발급한 Notion Workspace ID다. 둘을 같은 의미의
`workspaceId`로 혼용하지 않는다. 자세한 결정은
[ADR-0009](../adr/0009-notion-workspace-owned-shared-connection.md), legacy 전환은
[ADR-0010](../adr/0010-reset-legacy-notion-team-data.md)을 따른다.

## 엔드포인트와 권한

모든 신규 서비스 경로는 무버전 경로다. callback만 provider가 직접 호출하므로 서비스 JWT를
요구하지 않는다.

| 메서드 | 경로 | 최소 권한 | 외부 Notion 호출 |
|---|---|---|---|
| `POST` | `/api/workspaces/{workspaceId}/integrations/notion/oauth/authorize` | OWNER | 없음 |
| `GET` | `/api/notion/oauth/callback` | 공개 callback | token 교환 |
| `GET` | `/api/workspaces/{workspaceId}/integrations/notion/connection` | MEMBER | 없음 |
| `GET` | `/api/workspaces/{workspaceId}/integrations/notion/connection/diagnosis` | MEMBER | 현재 Bot 조회 |
| `DELETE` | `/api/workspaces/{workspaceId}/integrations/notion/connection` | OWNER | token revoke |
| `GET` | `/api/workspaces/{workspaceId}/integrations/notion/pages` | MEMBER | 요청값 없이 일반 페이지 최대 20개 조회 |
| `GET` | `/api/workspaces/{workspaceId}/integrations/notion/pages/registered` | MEMBER | 없음 |
| `PUT` | `/api/workspaces/{workspaceId}/integrations/notion/pages/{pageId}/preference` | MEMBER | 페이지 검증 |
| `GET` | `/api/workspaces/{workspaceId}/integrations/notion/databases` | MEMBER | 없음 |
| `POST` | `/api/workspaces/{workspaceId}/integrations/notion/databases` | OWNER | 부모·Database 생성/조회 |
| `GET` | `/api/workspaces/{workspaceId}/integrations/notion/templates` | MEMBER | 없음 |
| `PUT` | `/api/workspaces/{workspaceId}/integrations/notion/templates` | MEMBER | 없음 |

인가에는 JWT principal의 `userId`와 경로의 `workspaceId`만 사용한다. 템플릿과 페이지 분류의 조회·변경은
`WorkspaceAuthorizationService.requireMember`, OAuth 연결·해제와 Database 생성은 `requireOwner`를
통과해야 한다. 즐겨찾기 사용자 ID는 request에 받지 않고 JWT principal만 사용한다.

## OAuth 연결

Spring Security OAuth2 Client가 아니라 state와 암호화 HttpOnly 쿠키를 사용하는 직접 구현이다.
시작 응답은 Notion 승인 URL을 반환하고, callback은 일회성 Attempt의 사용자와 Workspace를 다시
검증한 뒤 token을 교환한다.

```mermaid
sequenceDiagram
    participant Owner
    participant Start as OAuthStartService
    participant Notion
    participant Callback as OAuthCallbackService
    participant Connection as NotionConnectionService

    Owner->>Start: authorize(userId, serviceWorkspaceId, returnPath)
    Start->>Start: requireOwner + Attempt 쿠키 저장
    Start-->>Owner: authorizationUrl
    Owner->>Notion: 승인
    Notion->>Callback: GET /api/notion/oauth/callback?code&state
    Callback->>Callback: 쿠키 1회 소비 + state + OWNER 재검증
    Callback->>Notion: authorization code 교환
    Callback->>Connection: saveOrUpdate(serviceWorkspaceId, tokenResult)
    Connection-->>Owner: 허용된 프런트 경로로 302
```

access/refresh token은 목적별 AAD를 적용한 AES-256-GCM 암호문만 저장한다. 단순 연결 조회와
Database·템플릿 상태 조회는 token을 복호화하거나 provider를 호출하지 않는다.

### 재연결과 provider Workspace 변경

재승인 결과의 provider Notion Workspace ID를 현재 연결의 `workspaceId`와 비교한다.

- ID가 같으면 기존 페이지 분류, Database 매핑, 템플릿 설정을 보존하고 token·Bot 메타데이터만
  같은 연결 행에 갱신한다.
- ID가 다르면 새 연결 메타데이터를 저장하기 전에 `NotionWorkspaceResourceResetService`가
  `notion_template_settings` → `notion_database_mappings` → `notion_page_favorites` →
  `notion_important_pages` 순서로 Workspace 행을 bulk delete한다.
- 초기화와 연결 갱신은 같은 트랜잭션이므로 어느 단계든 실패하면 모두 rollback된다.

## 연결 해제

연결 해제는 `ACTIVE/REAUTH_REQUIRED → DISCONNECTING → REVOKED_PENDING_DELETE → 삭제` 순서다.
provider revoke가 성공하거나 이미 거부된 token으로 확인된 뒤에만 최종 로컬 삭제로 간다.
최종 삭제 트랜잭션은 위 세 파생 리소스를 같은 순서로 초기화한 뒤 연결 행을 삭제한다.

provider 장애·network 오류나 access token 복호화 실패 시 파생 리소스와 연결 행을 삭제하지 않는다.
이미 `REVOKED_PENDING_DELETE`인 요청은 provider를 다시 호출하지 않고 최종 삭제만 재개한다.

## 페이지 분류

페이지 검색은 요청 파라미터 없이 OAuth 연결에 공유된 일반 페이지를 최근 수정 순으로 최대 20개
반환한다. Notion Search cursor는 서버가 내부에서 순회하며 Database/Data Source와 그 안의 행
페이지는 제외한다. 조회 가능한 일반 페이지가 20개를 넘으면 응답의 `truncated`가 `true`다.
각 페이지에는 현재 인증 사용자의 개인 `favorite`과 Workspace 공용 `important` 상태를 합친다.
모든 MEMBER가 분류를 변경할 수 있으며 provider에서 canonical 페이지 snapshot을 다시 확인해 저장한다.
`PUT .../preference` 요청은 `{ "favorite": boolean }` 또는 `{ "important": boolean }` 중 정확히 하나만
받고 둘 다 있거나 없으면 `400`이다. favorite은 `(workspace_id, user_id, page_id)`, important는
`(workspace_id, page_id)` 행만 각각 변경하므로 서로의 상태를 덮어쓰지 않는다.

`GET .../registered?category=FAVORITE`는 현재 사용자 행만, `IMPORTANT`는 Workspace 공용 행만 대상으로
한다. `ALL`은 두 목록을 page ID로 합쳐 중복을 제거한다. 응답은 기존 JSON 배열과 `pageId`, `title`,
`url`, `icon`, `lastEditedTime`, `favorite`, `important` 필드를 그대로 유지하며 사용자 ID를 노출하지
않는다. 등록 목록은 저장 snapshot을 반환하므로 페이지별 provider 재조회가 없다.

## 네 기본 Database

고정 목적과 응답 순서는 다음과 같다.

1. `MEETING` — 회의록
2. `DAILY_SCRUM` — 데일리 스크럼
3. `DECISION` — 의사결정
4. `TROUBLESHOOTING` — 트러블슈팅

### 저장 상태 조회

`GET .../databases`는 OWNER와 MEMBER가 호출할 수 있으며 provider를 호출하지 않는다. 항상 네 목적을
위 순서로 반환한다. 저장 행이 없는 목적은 식별자 필드가 `null`이고 응답 전용 상태가
`NOT_CONFIGURED`다. 네 목적이 모두 `ACTIVE`일 때만 `overallStatus=COMPLETED`, 그 밖에는
`PARTIAL`이다.

### OWNER bootstrap

`POST .../databases`는 OWNER 전용이며 `{ "parentPageId": "..." }`를 받는다. 서버가 부모 페이지를
다시 조회하고 네 Database를 목적 순서대로 준비한다. `prepare`는 먼저 Workspace 행을 잠근 뒤 기존
매핑 전체를 purpose 순서의 `PESSIMISTIC_WRITE`로 잠근다. 이 순서는 결과 기록 트랜잭션과 겹쳐도
stale entity가 `recordDatabaseId` 또는 `activate` 결과를 덮지 않게 한다.

각 매핑 상태는 `PENDING`, `CREATING`, `ACTIVE`, `FAILED`, `RECONCILIATION_REQUIRED`다.
외부 호출 직전에 한 항목만 `CREATING`으로 선점하며 lease는 10분이다. 생성 직후 `databaseId`를 먼저
저장하고 Database 조회에서 최초 `dataSourceId`와 URL을 확인한 뒤 `ACTIVE`로 전환한다.
생성 성공 여부가 불명확하면 `CREATE_OUTCOME_UNKNOWN`과 `RECONCILIATION_REQUIRED`를 기록해 자동
중복 POST를 금지한다. 한 목적의 실패는 나머지 목적 처리를 중단하지 않는다.

## 저장 템플릿

템플릿은 서비스 기본값을 합성하지 않는다. `GET .../templates`는
`notion_template_settings`에 실제 저장된 행만 반환하므로 설정하지 않은 목적은 목록에 없다.
응답 필드는 `purpose`, `title`, `markdown`이다.

MEMBER의 `PUT .../templates`는 `purpose`, `title`, `markdown`을 저장한다. 같은 Workspace와 purpose의
`ACTIVE` Database 매핑이 있어야 하며, 저장 행은 해당 `database_mapping_id`를 참조한다. 같은 목적의
최초 저장은 Database 매핑 행 잠금으로 직렬화하고 `(workspace_id, purpose)` unique 제약을 유지한다.

## 401 갱신

provider 호출이 처음 401을 반환하면 연결 행을 `PESSIMISTIC_WRITE`로 잠그고 실패한 요청이 사용한
암호문이 여전히 현재 값인지 확인한다. 같을 때만 refresh하고, 다른 요청이 이미 갱신했다면 최신
token으로 바로 한 번 재시도한다. 두 번째 401이나 refresh 불가 상태는 `REAUTH_REQUIRED`로 전환한다.
평문 token은 API 응답이나 로그에 포함하지 않는다.

## legacy clean reset

NotionTeam 스키마에서 Workspace 스키마로 자동 이관하지 않는다. 배포 전용
[`2026-07-31-reset-notion-to-workspace.sql`](../../db/manual/2026-07-31-reset-notion-to-workspace.sql)은
legacy 리소스·팀·연결 테이블을 한 번 제거한다. 실행 전 백업과 애플리케이션 중지가 필수다.

스크립트는 PostgreSQL preflight에서 현재 schema의 `notion_teams` 테이블과
`notion_page_preferences.notion_team_id` 컬럼을 모두 요구한다. 하나라도 없으면 transaction을
abort한다. Workspace 기반 테이블이 생성된 뒤 재실행해 신규 데이터를 지우는 것을 막기 위한
의도적인 비멱등 보호 장치다.

## 페이지 분류 데이터 전환

[`2026-08-05-migrate-notion-member-preferences.sql`](../../db/manual/2026-08-05-migrate-notion-member-preferences.sql)은
기존 공용 `important=true`를 `notion_important_pages`로 복사하고, 기존 공용 `favorite=true`를 실행
시점의 `workspace_members` 전원에게 `notion_page_favorites`로 복사한다. 트랜잭션·source preflight·
`ON CONFLICT DO NOTHING`·사후 누락 검증을 포함한다. rollback 확인을 위해 legacy
`notion_page_preferences`는 이 단계에서 삭제하지 않는다.

## 관련 문서

- [ADR-0003](../adr/0003-notion-oauth-cookie-based-flow.md) — 직접 OAuth와 암호화 쿠키
- [ADR-0004](../adr/0004-notion-token-refresh-on-401.md) — 401 refresh 경계
- [ADR-0009](../adr/0009-notion-workspace-owned-shared-connection.md) — Workspace 공유 연결
- [ADR-0010](../adr/0010-reset-legacy-notion-team-data.md) — legacy clean reset
- [ERD](../ERD.md) — 현재 Workspace 기반 저장 구조
- [CONTEXT](../CONTEXT.md) — 서비스/Provider Workspace 용어
