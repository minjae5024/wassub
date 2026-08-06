# Notion 멤버 권한과 개인 즐겨찾기 설계

- 상태: 승인
- 결정일: 2026-08-05
- 기준 브랜치: `develop` (`1bfbf2d`)

## 배경

현재 Notion 템플릿, 중요문서, 즐겨찾기는 워크스페이스 OWNER만 변경할 수 있다. 페이지 분류는
`notion_page_preferences`의 `(workspace_id, page_id)` 한 행에 `favorite`와 `important`를 함께
저장하므로 두 값 모두 워크스페이스 공용이다.

템플릿과 중요문서는 팀이 함께 관리해야 하지만 OWNER에게만 쓰기 권한을 제한할 이유는 없다. 반면
즐겨찾기는 사용자마다 달라야 한다. API 경로와 응답을 바꾸지 않으면서 권한과 데이터 소유 범위를
분리한다.

## 목표

- 모든 워크스페이스 멤버가 Notion 템플릿을 조회·등록·수정한다.
- 모든 워크스페이스 멤버가 팀 공용 중요문서를 등록·해제한다.
- 각 멤버가 자신의 즐겨찾기만 등록·해제하고 다른 멤버의 즐겨찾기에 영향을 주지 않는다.
- 기존 페이지 preference API 경로와 `NotionPageResponse` 형식을 유지한다.
- 기존 공용 즐겨찾기를 전환 시점의 워크스페이스 멤버 전원에게 개인 즐겨찾기로 복사한다.

## 범위 밖

- 템플릿 삭제 API는 추가하지 않는다.
- Notion OAuth 연결·해제와 Database 생성 권한은 변경하지 않는다.
- 중요문서와 즐겨찾기의 최대 개수, 정렬 영속화 방식은 변경하지 않는다.
- 프론트엔드 코드는 이 브랜치에서 수정하지 않는다. 변경 계약은 프론트팀 전달 문서로 제공한다.
- 별도 API 버전은 도입하지 않는다.

## 권한 정책

| 기능 | 데이터 범위 | 조회 | 등록·수정·해제 |
|---|---|---|---|
| 템플릿 | 워크스페이스 공용 | MEMBER 이상 | MEMBER 이상 |
| 중요문서 | 워크스페이스 공용 | MEMBER 이상 | MEMBER 이상 |
| 즐겨찾기 | 사용자 개인 | 본인 상태 | 본인 상태 |

세 mutation 모두 `WorkspaceAuthorizationService.requireMember(userId, workspaceId)`를 통과해야 한다.
즐겨찾기의 `userId`는 요청 body나 경로에서 받지 않고 인증 principal만 사용한다.

## API 계약

### 페이지 preference 변경

경로와 HTTP method는 유지한다.

```http
PUT /api/workspaces/{workspaceId}/integrations/notion/pages/{pageId}/preference
Authorization: Bearer {serviceAccessToken}
Content-Type: application/json
```

요청은 `favorite` 또는 `important` 중 정확히 하나만 포함한다.

```json
{ "favorite": true }
```

```json
{ "important": false }
```

- `true`는 해당 상태를 멱등 등록한다.
- `false`는 해당 상태를 멱등 해제한다.
- 두 필드를 모두 보내거나 모두 생략하면 `400 Bad Request`를 반환한다.
- DTO는 필드 생략을 구분할 수 있도록 `Boolean`을 사용하고, 클래스 수준 검증으로 XOR 조건을 강제한다.

응답 형식은 유지한다.

```json
{
  "pageId": "page-id",
  "title": "Page title",
  "url": "https://www.notion.so/page-id",
  "icon": null,
  "lastEditedTime": "2026-08-05T00:00:00.000Z",
  "favorite": true,
  "important": false
}
```

응답의 `favorite`은 요청 사용자 기준이고 `important`는 워크스페이스 공용 기준이다.

### 기존 조회 API

다음 경로와 응답 스키마를 유지한다.

```http
GET /api/workspaces/{workspaceId}/integrations/notion/pages
GET /api/workspaces/{workspaceId}/integrations/notion/pages/registered?category=ALL|FAVORITE|IMPORTANT
```

- `FAVORITE`: 현재 사용자의 개인 즐겨찾기만 반환한다.
- `IMPORTANT`: 워크스페이스 공용 중요문서를 반환한다.
- `ALL`: 두 목록의 합집합을 페이지 ID로 중복 제거하고 두 상태를 함께 표시한다.
- 일반 페이지 검색 결과에도 동일한 사용자별 `favorite`와 공용 `important`를 병합한다.

`registered` 응답은 이전과 동일한 JSON 배열이며 각 원소는 `pageId`, `title`, `url`, `icon`,
`lastEditedTime`, `favorite`, `important`만 같은 이름과 타입으로 제공한다. 개인화 구현을 위해 `userId`,
소유자 정보, 별도 wrapper 또는 pagination 필드를 추가하지 않는다. 바뀌는 것은 category별 조회 대상과
`favorite` 값의 사용자 기준뿐이다.

## 데이터 모델

### `notion_important_pages`

워크스페이스 공용 중요문서와 검증된 Notion 페이지 snapshot을 저장한다.

- `id`
- `workspace_id`
- `page_id`
- `title`
- `url`
- `icon`
- `last_edited_time`
- unique `(workspace_id, page_id)`

### `notion_page_favorites`

사용자 개인 즐겨찾기와 검증된 Notion 페이지 snapshot을 저장한다.

- `id`
- `workspace_id`
- `user_id`
- `page_id`
- `title`
- `url`
- `icon`
- `last_edited_time`
- unique `(workspace_id, user_id, page_id)`
- 사용자별 조회를 위한 `(workspace_id, user_id)` 인덱스

두 aggregate가 snapshot을 각자 소유한다. 같은 페이지가 중요문서이면서 여러 사용자의 즐겨찾기일 수
있지만, 등록·삭제 수명 주기가 섞이지 않는다. 등록할 때마다 Notion API가 반환한 canonical page ID와
최신 표시 정보를 저장한다.

## 백엔드 처리 흐름

### 등록·해제

1. principal의 워크스페이스 멤버십을 검증한다.
2. 요청이 `favorite` 또는 `important` 하나만 포함하는지 검증한다.
3. 기존 동작과 같이 Notion API에서 페이지 접근 권한과 canonical page ID를 확인한다.
4. `favorite` 요청이면 `(workspaceId, userId, pageId)` 개인 행만 upsert 또는 delete한다.
5. `important` 요청이면 `(workspaceId, pageId)` 공용 행만 upsert 또는 delete한다.
6. 변경 후 두 repository에서 현재 사용자 기준 상태를 다시 계산해 기존 응답 DTO로 반환한다.

유일 제약을 최종 무결성 경계로 사용하고 같은 상태의 반복 요청은 성공하도록 만든다. 개인 즐겨찾기
변경은 공용 중요문서 행을 쓰지 않고, 중요문서 변경은 어떤 사용자의 즐겨찾기 행도 쓰지 않는다.

### 조회

일반 페이지 검색은 현재 provider 결과의 page ID 묶음에 대해 중요문서와 현재 사용자 즐겨찾기를 각각
한 번씩 조회한다. 페이지마다 repository를 호출하지 않는다.

등록 목록 `ALL`은 두 repository 결과를 page ID 기준 `LinkedHashMap`으로 병합한다. 동일 페이지가 두
목록에 있으면 한 응답에 `favorite=true`, `important=true`를 설정한다. 카테고리별 조회도 동일한 응답
스키마를 사용한다.

## 프론트엔드 전달 계약

이 브랜치는 백엔드만 구현한다. 프론트엔드가 후속 작업에서 반영해야 할 계약은
`backend/docs/handoffs/2026-08-05-notion-member-preferences-frontend.md`로 전달한다.

응답 parser, `notices`·`favorites` 상태, 페이지 선택 모달, 최초 `ALL` 조회와 필터링은 유지한다.

`updateNotionPagePreference` 요청 타입만 컴파일 시점에도 한 필드만 허용하도록 바꾼다.

```ts
type NotionPagePreferenceRequest =
  | { favorite: boolean; important?: never }
  | { important: boolean; favorite?: never };
```

- 중요문서 등록·해제·되돌리기는 `{ important: boolean }`만 전송한다.
- 즐겨찾기 등록·해제·되돌리기는 `{ favorite: boolean }`만 전송한다.
- 두 상태를 보존하기 위해 반대쪽 값을 계산해서 보내던 코드는 제거한다.
- 중요문서와 즐겨찾기의 `role === "OWNER"` 관리 UI 제한을 제거한다.
- 템플릿 설정 카드의 OWNER 전용 등록·수정 제한을 제거한다.
- Database 설정처럼 이번 범위 밖인 OWNER 전용 UI는 변경하지 않는다.

기존 프론트는 preference 요청에 `favorite`와 `important`를 항상 함께 전송하므로 새 백엔드 계약에서는
`400 Bad Request`를 받는다. 따라서 운영 반영은 프론트 선배포가 가능한 호환 단계가 없으며, 백엔드와
프론트를 같은 배포 창에서 전환하거나 사용자 트래픽을 차단한 상태에서 백엔드 직후 프론트를 배포한다.

## 기존 데이터 전환

프로젝트는 Flyway/Liquibase 없이 `ddl-auto=update`를 사용하므로, 자동 startup migration을 넣지 않고
PostgreSQL 수동 전환 스크립트를 제공한다. 스크립트는 트랜잭션과 preflight 검증을 사용한다.

1. 신규 테이블과 유일 제약·인덱스를 생성한다.
2. 기존 `notion_page_preferences.important=true` 행을 `notion_important_pages`로 복사한다.
3. 기존 `favorite=true` 행을 `workspace_members`와 `workspace_id`로 조인한다.
4. 조인 결과를 각 기존 멤버의 `notion_page_favorites` 행으로 복사한다.
5. source와 target 행 수를 검증하고 불일치하면 transaction을 중단한다.
6. 재실행 안전성을 위해 unique 제약과 `ON CONFLICT DO NOTHING`을 사용한다.
7. 애플리케이션 전환 검증 전까지 기존 테이블을 보존하고, 별도 contract 단계에서 제거한다.

새로 가입한 멤버는 과거 공용 즐겨찾기를 자동 상속하지 않는다. 전환 시점에 존재한 멤버만 복사 대상이다.

## 삭제와 재연결

- Notion 연결 해제 또는 다른 provider Workspace로 재연결할 때 개인 즐겨찾기를 먼저, 중요문서를 다음에
  bulk delete한다.
- 워크스페이스 삭제도 기존 Notion cleaner를 통해 두 테이블을 제거한다.
- 회원 탈퇴 시 해당 사용자의 개인 즐겨찾기를 멤버십과 사용자 행보다 먼저 제거한다.
- 한 사용자의 탈퇴는 공용 중요문서와 다른 사용자의 즐겨찾기에 영향을 주지 않는다.

## 오류 처리

- 비멤버 요청: 기존 Workspace 권한 예외로 `403`.
- 요청 필드 XOR 위반: Bean Validation으로 `400`.
- 접근할 수 없거나 존재하지 않는 Notion 페이지: 기존 provider 오류 매핑 유지.
- 중복 등록·이미 해제된 상태의 해제: 성공하는 멱등 동작.
- migration preflight 또는 행 수 검증 실패: transaction 전체 rollback.

## 테스트 전략

### 백엔드

- MEMBER의 템플릿 등록·수정 성공과 비멤버 거절.
- MEMBER의 공용 중요문서 등록·해제와 다른 멤버 조회 반영.
- 사용자 A의 즐겨찾기가 사용자 B의 응답과 목록에 나타나지 않음.
- 같은 페이지에 사용자별 즐겨찾기와 공용 중요문서를 동시에 저장·해제해도 서로 영향이 없음.
- 요청에 두 필드가 모두 있거나 모두 없을 때 controller가 `400` 반환.
- `ALL`, `FAVORITE`, `IMPORTANT` 목록의 사용자별 병합과 중복 제거.
- 일반 페이지 검색이 N+1 없이 사용자별 상태를 병합.
- 연결 해제·provider Workspace 변경·워크스페이스 삭제·회원 탈퇴 정리.
- migration SQL의 기존 멤버 전원 복사, 재실행 안전성, 검증 실패 rollback.

## 문서 동기화

- `backend/docs/ERD.md`: 공용 중요문서와 개인 즐겨찾기 테이블 반영.
- `backend/docs/flows/notion-integration.md`: 권한 표, 페이지 분류와 전환 절차 갱신.
- `NotionWorkspacePageController`의 OpenAPI 설명: 요청 XOR 규칙과 사용자별 응답 의미 갱신.
- `backend/docs/handoffs/2026-08-05-notion-member-preferences-frontend.md`: 프론트팀용 API 변경 계약과 반영 체크리스트 제공.

## 기준선 제약

설계 작성 시점의 최신 `develop` 전체 백엔드 테스트는 이번 변경과 무관한
`JiraWebhookRegistryTest` 생성자 인자 불일치로 `compileTestJava`에서 실패한다. 구현 검증에서는 이 기존
실패를 별도로 보고하고 Notion 관련 테스트 결과와 구분해 기록한다.
