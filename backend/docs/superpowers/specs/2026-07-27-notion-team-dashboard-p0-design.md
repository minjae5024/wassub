# Notion 팀 공유 대시보드 P0 설계

## 목표

2026년 7월 27일부터 7월 31일까지 백엔드 개발자 1명이 팀장이 연결한 Notion Workspace를 팀원들이 공유하는 핵심 흐름을 완성한다.

```text
Team 생성과 등록 사용자 추가
→ OWNER의 Notion OAuth 연결
→ Notion 리소스 탐색
→ 리소스 등록
→ Widget 설정
→ OWNER와 MEMBER의 동일 대시보드 조회
```

이번 주에는 기존 Notion 문서를 읽고 대시보드에 표현하는 기능까지만 구현한다. Notion 문서 생성·수정, Template, Document Source는 다음 주 P1로 분리한다. 핵심 흐름이 일찍 완료될 때만 전체 수동 동기화를 Stretch 범위로 구현한다.

## 확정된 외부 계약

- 우리 백엔드의 Notion 기준 경로는 `/api/notion`이다.
- 기존 `/api/v1/notion/**` 경로는 제거하며 호환 경로를 병행하지 않는다.
- 모든 Notion Resource API 요청은 `Notion-Version: 2026-03-11`을 사용한다.
- 일반 Notion API 요청은 JWT와 `X-Team-Id` 헤더를 요구한다.
- OAuth Callback은 JWT와 `X-Team-Id` 대신 검증된 OAuth state에서 사용자와 팀을 복원한다.
- Notion 게스트 초대와 페이지별 권한 부여는 공식 Public API가 지원하지 않으므로 Notion UI에서 수행한다.

Notion `2026-03-11`은 Database와 Data Source를 구분하고 Views API를 제공한다. Views API는 View 목록·상세·저장된 필터와 정렬을 적용한 Query를 지원한다.

- [Notion API Authentication](https://developers.notion.com/reference/authentication)
- [Working with views](https://developers.notion.com/guides/data-apis/working-with-views)
- [Connection capabilities](https://developers.notion.com/reference/capabilities)
- [Notion OAuth authorization](https://developers.notion.com/guides/get-started/authorization)

## 범위

### 이번 주 P0

1. Team, TeamMember, OWNER·MEMBER 권한
2. 가입된 사용자를 이메일로 Team에 추가하는 최소 관리 API
3. Notion 수동 게스트 초대를 돕는 반자동 Onboarding 상태와 안내
4. `/api/notion/**` 경로 전환과 팀 소유 NotionConnection
5. OAuth 연결, 상태 조회, 진단, 연결 해제
6. Page, Database, Data Source, View 탐색
7. Page 본문 기반 대시보드 Preview 조회
8. 선택한 Notion 리소스의 로컬 등록·해제
9. 공통 DashboardWidget CRUD와 순서 변경
10. 통합 대시보드와 Calendar 일정 조회
11. Search → Resource → Widget → Dashboard 정상 흐름 E2E

### 이번 주 Stretch

- `POST /api/notion/sync` 전체 수동 동기화
- 동기화 작업 상태 조회는 동기 처리가 제한 시간을 넘을 때만 함께 도입한다.

### 다음 주 P1

- Document Source CRUD와 Property Mapping 검증
- Data Source Template 목록 조회
- 저장 전 문서 Draft 검증·미리보기
- Notion Page 생성과 생성 결과 재조회
- 생성 문서 상세 조회와 Property 수정
- 기본 Database·Data Source 자동 생성
- 개별 리소스 수동 동기화
- 게스트별 OAuth를 이용한 실제 Notion 읽기 권한 검증
- Webhook 서명 검증, 중복 제거, 변경 리소스 재조회

### P2

- 최근 변경 문서 조회
- 여러 Calendar 통합
- 서버 저장형 Draft
- View 생성·수정
- Webhook 이후 프론트 실시간 알림
- Enterprise SCIM 연계 검토

## 팀과 권한 모델

```text
User
  └─ TeamMember
       └─ Team
            └─ NotionConnection (최대 1개 활성 연결)
                 ├─ NotionResource
                 └─ DashboardWidget
```

### TeamRole

- `OWNER`: Team 멤버 관리, OAuth 연결·진단·해제, 리소스 등록·해제, Widget 설정, 수동 동기화
- `MEMBER`: 연결 상태, Explorer, 등록 리소스, Dashboard 조회

`X-Team-Id`는 사용자가 선택한 현재 Team을 식별한다. `TeamContextService`는 JWT의 `userId`와 헤더의 `teamId`로 TeamMember를 조회하고, 기능별 최소 역할을 검증한다. ID가 존재하더라도 요청 사용자가 해당 TeamMember가 아니면 접근을 거부한다.

### Notion 권한과 서비스 권한의 분리

Notion API 호출은 Team OWNER가 승인한 공유 Connection Token을 사용한다. Notion은 호출 시 MEMBER 개인의 게스트 권한이 아니라 Connection capability와 공유된 Page 범위를 검사한다. 따라서 다음 두 조건을 독립적으로 적용한다.

1. 우리 서비스는 TeamRole로 API 접근을 제어한다.
2. Notion은 Connection capability와 Page 접근 범위로 외부 작업을 제어한다.

Notion에서 설정한 게스트의 `Can view` 또는 `Can edit` 권한을 우리 서비스가 자동으로 조회하거나 변경했다고 간주하지 않는다.

## 반자동 게스트 Onboarding

Notion Public API는 게스트 초대와 페이지별 게스트 권한 변경을 지원하지 않는다. Enterprise SCIM도 Workspace 멤버와 그룹을 관리하지만 게스트 관리는 지원하지 않는다. P0는 다음 반자동 흐름을 제공한다.

```text
OWNER가 가입된 사용자 이메일과 기대 Notion 권한 입력
→ TeamMember(MEMBER) 생성
→ NotionGuestOnboarding을 NOTION_INVITE_PENDING으로 생성
→ 응답에서 Notion 수동 초대 단계 안내
→ OWNER가 Notion에서 이메일 초대와 Can view/Can edit 설정
→ OWNER가 Onboarding을 NOTION_INVITE_CONFIRMED로 변경
```

`expectedAccess`와 Onboarding 상태는 안내와 진행 상황 표시용이다. 서비스 접근 제어 또는 Notion 권한의 증거로 사용하지 않는다. P1에서 게스트 OAuth 검증을 추가하기 전에는 `CONFIRMED`가 OWNER의 수동 확인임을 응답에 명시한다.

## 저장 모델

### Team

- `id`
- `name`
- `createdAt`

### TeamMember

- `id`
- `teamId`
- `userId`
- `role`: `OWNER`, `MEMBER`
- `createdAt`
- Unique: `(teamId, userId)`

### NotionGuestOnboarding

- `id`
- `teamMemberId`
- `expectedAccess`: `CAN_VIEW`, `CAN_EDIT`
- `status`: `NOTION_INVITE_PENDING`, `NOTION_INVITE_CONFIRMED`
- `confirmedAt`
- Unique: `teamMemberId`

### NotionConnection

- 기존 `serviceUserId` 소유권을 `teamId` 소유권으로 변경한다.
- OAuth를 실행한 사용자는 `connectedByUserId`로 별도 기록한다.
- Workspace 메타데이터, Bot 정보, 암호화 Token, 상태와 생성·수정 시각을 유지한다.
- Unique: `teamId`

기존 개발 데이터는 안전한 전환 스크립트로 사용자별 개인 Team을 생성한 뒤 기존 Connection을 해당 Team에 연결한다. 새 컬럼 추가 → 데이터 이관 → Not Null·Unique 적용 → 기존 소유 컬럼 제거 순서로 진행한다.

### NotionResource

- `id`, `teamId`, `connectionId`
- `notionResourceId`
- `resourceType`: `PAGE`, `DATABASE`, `DATA_SOURCE`, `VIEW`
- `title`, `icon`, `url`, `lastEditedTime`
- `status`: `ACTIVE`, `INACCESSIBLE`, `DISABLED`
- `createdAt`, `updatedAt`
- Unique: `(connectionId, notionResourceId, resourceType)`

등록 요청 시 Explorer 응답을 신뢰하지 않고 Notion API로 접근 가능 여부와 실제 타입을 다시 검증한다.

### DashboardWidget

- `id`, `teamId`, `resourceId`
- `widgetType`: `NOTICE`, `TEAM_CONVENTION`, `CALENDAR`, `RESOURCE_SHORTCUT`
- `displayName`, `displayOrder`, `enabled`
- `settings`: JSON
- `createdAt`, `updatedAt`

Widget 타입별 리소스 제약은 도메인에서 검증한다.

| Widget | 허용 리소스 |
|---|---|
| `NOTICE` | `PAGE` |
| `TEAM_CONVENTION` | `PAGE` |
| `CALENDAR` | Calendar `VIEW` |
| `RESOURCE_SHORTCUT` | `PAGE`, `DATABASE`, `DATA_SOURCE`, `VIEW` |

## API 계약

### Team 기반 최소 API

```http
POST   /api/teams
GET    /api/teams
GET    /api/teams/{teamId}/members
POST   /api/teams/{teamId}/members
DELETE /api/teams/{teamId}/members/{memberId}
PATCH  /api/teams/{teamId}/members/{memberId}/notion-onboarding
```

멤버 추가는 이미 가입한 사용자의 이메일, 기대 Notion 권한을 받는다. 응답은 TeamMember, Onboarding 상태, Notion 수동 초대 지침을 반환한다. OWNER 자신과 마지막 OWNER는 제거할 수 없다.

### Notion 연결

```http
GET    /api/notion/oauth/authorize
GET    /api/notion/oauth/callback
GET    /api/notion/connection
POST   /api/notion/connection/diagnose
DELETE /api/notion/connection
```

`authorize`는 OWNER와 `X-Team-Id`를 검증한 뒤 OAuth state에 사용자·Team·만료 시각·return path를 암호학적으로 결합하고 Notion으로 302 redirect한다. Callback은 state와 OAuth attempt를 검증한 후 TeamConnection을 저장한다.

### Explorer

```http
POST /api/notion/explorer/search
GET  /api/notion/explorer/pages/{notionPageId}
GET  /api/notion/explorer/pages/{notionPageId}/preview
GET  /api/notion/explorer/databases/{notionDatabaseId}
GET  /api/notion/explorer/databases/{notionDatabaseId}/data-sources
GET  /api/notion/explorer/data-sources/{notionDataSourceId}
POST /api/notion/explorer/data-sources/{notionDataSourceId}/entries/query
GET  /api/notion/explorer/views
GET  /api/notion/explorer/views/{notionViewId}
POST /api/notion/explorer/views/{notionViewId}/query
```

Search는 접근 가능한 리소스 탐색에만 사용한다. Data Source 행은 Query API로 조회한다. Page Preview는 Page 메타데이터와 Block Children을 읽고 제목, 요약, 아이콘, URL, 수정 시각으로 정규화한다.

View Query는 Notion의 `query_id`와 약 15분 TTL을 내부 Cursor로 감싼다. Cursor는 Team, View, Query ID, Provider cursor, 만료 시각을 포함하고 서버 Secret으로 위변조를 방지한다. 만료된 Cursor는 400으로 거부하고 새 Query 시작을 안내한다.

### 등록 리소스

```http
GET    /api/notion/resources
POST   /api/notion/resources
DELETE /api/notion/resources/{resourceId}
```

등록은 OWNER만 가능하다. 목록 조회는 MEMBER도 가능하다. Widget이 참조하는 리소스 해제는 409로 거부한다.

### Widget 설정

```http
GET    /api/notion/dashboard/widgets
POST   /api/notion/dashboard/widgets
PATCH  /api/notion/dashboard/widgets/{widgetId}
DELETE /api/notion/dashboard/widgets/{widgetId}
PATCH  /api/notion/dashboard/widgets/order
```

목록은 MEMBER도 조회할 수 있고 변경은 OWNER만 가능하다. 순서 변경은 요청에 포함된 모든 Widget이 같은 Team에 속하는지 검증한 뒤 하나의 트랜잭션으로 반영한다.

### Dashboard

```http
GET /api/notion/dashboard
GET /api/notion/dashboard/calendar?start={ISO_DATE}&end={ISO_DATE}
```

통합 Dashboard는 활성 Widget 설정과 Notion 데이터를 조합한다.

- `NOTICE`, `TEAM_CONVENTION`: Page Preview
- `RESOURCE_SHORTCUT`: 저장된 Resource 메타데이터
- `CALENDAR`: 통합 응답에서는 Widget 메타데이터만 반환하고 일정은 Calendar API에서 기간별 조회

개별 Widget 조회 실패는 전체 Dashboard를 500으로 만들지 않는다. 해당 Widget에 `UNAVAILABLE` 상태와 안전한 공개 사유를 넣고 나머지 Widget은 정상 반환한다.

## 내부 컴포넌트 경계

```text
Controller
  → TeamContextService
  → 기능 Service
      ├─ NotionApiService
      │    ├─ NotionAccessTokenService
      │    └─ NotionApiClient
      │         └─ NotionApiRequestExecutor
      └─ 기능 Repository
```

- `TeamContextService`: `userId`, `teamId`, 요구 역할로 Team context 반환
- `NotionApiClient`: Search, Page, Block, Database, Data Source, View 외부 계약
- `NotionApiRequestExecutor`: 공통 Header, 상태·네트워크·JSON 오류, request ID 처리
- `NotionExplorerService`: 외부 DTO를 Explorer 응답으로 정규화
- `NotionResourceService`: 재검증, 등록, 목록, 참조 안전 해제
- `DashboardWidgetService`: 타입 제약, CRUD, 순서 트랜잭션
- `NotionDashboardService`: Widget별 데이터 조합과 부분 실패 격리

Provider 원본 JSON, 오류 code, message를 Controller까지 전달하지 않는다. 기능별 응답 DTO를 별도로 유지한다.

## 오류 처리

| 상황 | HTTP | 공개 동작 |
|---|---:|---|
| `X-Team-Id` 누락·형식 오류 | 400 | Team 식별자 필요 |
| JWT 없음·무효 | 401 | 공통 인증 오류 |
| 연결 재인증 필요 | 401 | Notion 재연결 필요 |
| Team 미소속·역할 부족 | 403 | 접근 거부 |
| Provider 권한 부족 | 403 | Notion 접근 권한 확인 필요 |
| 로컬 또는 접근 불가능 리소스 | 404 | 리소스 없음 또는 공유 필요 |
| 중복 등록·참조 중 삭제 | 409 | 충돌 사유 |
| Notion Rate Limit | 429 | 재시도 가능 응답 |
| Notion 5xx·Network·잘못된 응답 | 502 | Notion API 일시 오류 |

Access Token, Refresh Token, OAuth code, Provider 본문과 message는 로그·응답·예외 문자열에 포함하지 않는다. 정규화한 Notion `request_id`만 서비스 request ID와 함께 조건부 기록한다.

## 테스트 전략

- Domain: Team 역할, 마지막 OWNER 제거 금지, Widget 리소스 타입, 중복 등록
- Repository: Team 격리, Unique 제약, 다른 Team ID 조회 불가
- Service: OWNER·MEMBER 권한, OAuth Team 결합, Resource 재검증, Widget 순서 원자성
- Client: Search, Page, Block, Database, Data Source, View 정상·오류·Pagination
- Controller: `X-Team-Id`, 요청 검증, 상태 코드, 공통 응답
- Security: Callback만 state 검증, 일반 `/api/notion/**` JWT 필수
- E2E: OWNER 연결 → Search → Resource 등록 → Widget 생성 → OWNER·MEMBER Dashboard 동일 조회
- IDOR: 다른 Team의 connectionId, resourceId, widgetId 접근 전부 403 또는 정보 비노출 404
- Smoke: 실제 검증 Workspace에서 Page, Data Source, Calendar View 각각 한 건 조회

## 브랜치와 작업 격리

- P0 구현을 현재 `feature/S15P11A502-77-notion-disconnect` 브랜치에서 이어서 작업하지 않는다.
- 구현을 시작하기 전에 Remote를 Fetch하고 최신 `origin/develop`과 Story 1 공통 Notion Client의 통합 여부를 확인한다.
- 각 Story는 `codex/feature/<story-name>` 형식의 별도 브랜치와 격리 Worktree에서 진행한다.
- 선행 Story가 필요한 후속 Story는 선행 변경이 `develop`에 통합된 뒤 최신 `origin/develop`에서 새 브랜치를 만든다.
- 여러 Story 변경을 하나의 브랜치에 누적하거나, 사용자의 명시적 승인 없이 Stacked Branch로 진행하지 않는다.
- 각 브랜치는 해당 Story의 코드, 테스트, 필요한 문서만 포함하며 관련 없는 기존 변경을 Stage하거나 Commit하지 않는다.
- Story별 테스트와 독립 리뷰를 통과한 뒤에만 Push 또는 Merge Request 대상으로 제안한다.

## 완료 조건

- `/api/notion/**`만 노출되고 `/api/v1/notion/**` 매핑이 남지 않는다.
- Team OWNER가 등록 사용자를 MEMBER로 추가하고 Notion 수동 초대 안내 상태를 관리한다.
- Team당 하나의 공유 NotionConnection을 저장하고 MEMBER가 개인 OAuth 없이 Dashboard를 조회한다.
- MEMBER의 연결·리소스·Widget 변경 요청은 403이다.
- 다른 Team의 모든 Notion 데이터 접근이 차단된다.
- Page, Data Source, Calendar View를 포함한 핵심 E2E가 통과한다.
- Notion Token과 Provider 본문이 응답·로그에 노출되지 않는다.
- 전체 Gradle 테스트가 통과하거나, 작업 전부터 존재한 실패만 정확히 문서화되고 신규 실패가 없다.
- 실제 Notion 검증 Workspace Smoke Test가 통과한다.
- 문서 생성·수정 API를 P0 완료로 표시하지 않는다.

## 명시적 비범위

- Notion 게스트 자동 초대와 페이지 권한 자동 변경
- Notion 문서 생성·수정
- Document Source, Property Mapping, Template
- Webhook과 최근 변경 조회
- 게스트별 실제 Notion 권한 자동 검증
- 여러 Calendar 통합
