# ADR-0007: Notion 기본 Database 생성

> **Superseded (2026-07-31):** NotionTeam 소유·경로와 이 문서의 구현 계약은 폐기되었다.
> 현재 기준은 [ADR-0009](0009-notion-workspace-owned-shared-connection.md),
> [ADR-0010](0010-reset-legacy-notion-team-data.md),
> [현재 계획](../superpowers/plans/2026-07-31-notion-document-creation.md)을 따른다.
> 아래 내용은 당시 설계 이력이며 현재 API 계약으로 사용하지 않는다.

## 상태

폐기 — ADR-0009·ADR-0010으로 대체

## 목적

OWNER가 Notion OAuth 연결에 공유된 기존 프로젝트 페이지를 선택하면, 서비스가 해당 페이지 아래에 용도별 Database 네 개를 생성하고 Database ID와 최초 Data Source ID를 팀 단위로 보관한다.

서비스가 루트 페이지를 만들거나 관리하지 않는다. 사용자가 선택한 기존 페이지는 이번 생성 요청의 `Database 부모 페이지`로만 사용한다.

## 범위

고정 생성 대상은 다음 네 종류다.

| purpose | Database 제목 |
|---|---|
| `MEETING` | 회의록 |
| `DAILY_SCRUM` | 데일리 스크럼 |
| `DECISION` | 의사결정 |
| `TROUBLESHOOTING` | 트러블슈팅 |

기존 Database 매핑, 일부 항목 선택 생성, 제목·Property 사용자 지정, Database 자동 이동, 페이지 계층 전체 동기화는 제외한다.

## API

페이지 후보 조회는 기존 API를 재사용한다.

```http
GET /api/notion/teams/{notionTeamId}/pages?query=&cursor=&pageSize=20
```

기본 Database 생성 API에는 버전을 넣지 않는다.

```http
POST /api/notion/teams/{notionTeamId}/databases
Content-Type: application/json

{
  "parentPageId": "notion-page-id"
}
```

생성은 OWNER만 수행한다. 서버는 `parentPageId`로 Notion Page를 다시 조회해 접근 가능 여부와 응답용 부모 페이지 정보를 확인한다. 읽기 조회 성공만으로 쓰기 권한을 단정하지 않으며, 실제 Database 생성의 `403/404`도 권한·공유 오류로 분류한다.

## 처리 흐름

1. OWNER 권한을 확인한다.
2. Notion에서 부모 페이지를 다시 조회한다.
3. 팀의 기존 Database 매핑을 조회한다.
4. 기존 매핑과 요청의 `parentPageId`가 다르면 `409 Conflict`를 반환한다.
5. `MEETING`, `DAILY_SCRUM`, `DECISION`, `TROUBLESHOOTING` 순서로 처리한다.
6. `ACTIVE` 매핑은 외부 호출 없이 `EXISTING`으로 반환한다.
7. 누락된 용도는 `PENDING`으로 저장하고, 각 `PENDING` 또는 `FAILED` 항목은 외부 호출 직전 짧은 DB 트랜잭션에서 `CREATING`으로 선점한다.
8. `POST /v1/databases`로 Database와 최초 Data Source를 생성한다.
9. 생성 응답의 `databaseId`를 즉시 저장한다.
10. `GET /v1/databases/{databaseId}`의 `data_sources`에서 최초 `dataSourceId`와 URL을 확인하고 매핑을 `ACTIVE`로 전환한다.
11. 확정적인 개별 실패는 `FAILED`로 기록한다. 생성 결과가 불확실하면 `RECONCILIATION_REQUIRED / CREATE_OUTCOME_UNKNOWN`으로 기록하며, 어느 경우든 나머지 용도를 계속 처리한다.

Notion 호출은 기존 401 단일 Token Refresh 경계를 재사용한다. `429`는 `Retry-After`를 존중해 한 번 재시도한다.

## 고정 Property

모든 Data Source에는 정확히 하나의 `title` Property를 둔다. `created_time`과 `last_edited_time`은 Notion이 자동 관리한다. `people` Property는 선택값이며 생성 시 비워둔다.

### 회의록

- `회의명`: `title`
- `회의 일시`: `date`
- `참석자`: `people`
- `회의 유형`: `select` — 정기 회의, 기획, 기술, 회고, 기타
- `상태`: `select` — 예정, 진행 중, 완료
- `태그`: `multi_select`
- `생성 일시`: `created_time`
- `수정 일시`: `last_edited_time`

### 데일리 스크럼

- `스크럼 제목`: `title`
- `기준일`: `date`
- `작성자`: `people`
- `상태`: `select` — 작성 중, 공유 완료
- `블로커 있음`: `checkbox`
- `태그`: `multi_select`
- `생성 일시`: `created_time`
- `수정 일시`: `last_edited_time`

### 의사결정

- `결정 사항`: `title`
- `결정일`: `date`
- `결정자`: `people`
- `상태`: `select` — 제안, 검토 중, 확정, 폐기
- `영향도`: `select` — 낮음, 보통, 높음
- `태그`: `multi_select`
- `생성 일시`: `created_time`
- `수정 일시`: `last_edited_time`

### 트러블슈팅

- `이슈명`: `title`
- `발생 일시`: `date`
- `해결 일시`: `date`
- `담당자`: `people`
- `상태`: `select` — 접수, 분석 중, 해결, 보류
- `심각도`: `select` — 낮음, 보통, 높음, 긴급
- `재발 방지 완료`: `checkbox`
- `태그`: `multi_select`
- `생성 일시`: `created_time`
- `수정 일시`: `last_edited_time`

긴 회의 내용, 스크럼 내용, 결정 배경, 장애 원인과 해결 과정은 Property가 아니라 각 행의 페이지 본문에 작성한다. 본문 생성은 후속 범위다.

## 저장 모델과 멱등성

`notion_database_mappings`는 다음 정보를 저장한다.

- `id`
- `notion_team_id`
- `purpose`
- `parent_page_id`
- `title`
- `database_id` nullable
- `data_source_id` nullable
- `url` nullable
- `status`: `PENDING`, `CREATING`, `ACTIVE`, `FAILED`, `RECONCILIATION_REQUIRED`
- `failure_code` nullable
- `created_at`, `updated_at`

`(notion_team_id, purpose)`에 unique 제약을 둔다.

- `ACTIVE`: `EXISTING` 반환
- `PENDING`: 외부 호출 직전에 `CREATING`으로 선점
- `FAILED`이며 `database_id`가 없음: Database 생성부터 재시도
- `FAILED`이며 `database_id`가 있음: 새 Database를 만들지 않고 Database 조회부터 재시도
- `CREATING`: `updated_at`부터 10분 안에는 다른 요청이 처리 중이므로 `409 Conflict`
- 만료된 `CREATING`이며 `database_id`가 있음: ID를 보존한 `FAILED`로 전환해 조회부터 재개
- 만료된 `CREATING`이며 `database_id`가 없음: `RECONCILIATION_REQUIRED / CREATE_OUTCOME_UNKNOWN`으로 전환
- `RECONCILIATION_REQUIRED`: `FAILED / CREATE_OUTCOME_UNKNOWN` 응답 후 다음 목적 처리, 자동 POST 금지
- 기존 매핑과 다른 `parentPageId`: Database 분산 방지를 위해 `409 Conflict`

외부 생성 직후 프로세스가 종료되거나 생성 응답이 불확실해 `databaseId` 저장까지 도달하지 못하면 자동 POST를 반복하지 않는다. `RECONCILIATION_REQUIRED` 매핑은 별도 운영 조정 절차가 마련될 때까지 보존한다.

## 응답과 실패 정책

각 항목의 응답 상태는 `CREATED`, `EXISTING`, `FAILED`다. 이번 요청에서 POST로 생성한 항목만 `CREATED`이며, 기존 `databaseId`로 조회부터 재개해 활성화한 항목은 `EXISTING`이다.

- 실패 항목이 없으면 `overallStatus=COMPLETED`
- 하나라도 실패하면 `overallStatus=PARTIAL`
- 성공 결과는 즉시 저장하며 다른 항목 실패로 되돌리지 않는다.
- Provider 원문 오류, access token, refresh token은 응답과 로그에 포함하지 않는다.
- `failureCode`는 서비스가 정의한 안전한 코드만 반환한다.

응답 집계에는 `createdCount`, `existingCount`, `failedCount`를 포함한다.

## 검증 범위

빠른 구현을 우선하되 다음 핵심 계약은 테스트한다.

- 용도별 Database 생성 JSON에 고정 Property가 포함된다.
- 생성 후 `databaseId`와 최초 `dataSourceId`가 저장된다.
- 기존 `ACTIVE` 매핑은 외부 생성 호출 없이 `EXISTING`이 된다.
- 부분 실패 후 동일 부모로 재요청하면 누락된 단계부터 재개한다.
- 다른 부모 페이지 요청과 10분 lease 안의 `CREATING` 요청은 `409`가 된다.
- 생성 결과 불확실 실패와 databaseId 없는 만료 선점은 `RECONCILIATION_REQUIRED`가 되어 두 번째 POST를 차단한다.
- databaseId가 있는 만료 선점은 조회부터 재개하고 `EXISTING`으로 집계한다.
- OWNER만 생성할 수 있다.
- 무버전 REST API의 요청·응답 계약을 유지한다.
