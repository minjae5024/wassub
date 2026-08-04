# Notion 접근 가능 페이지 목록 API 설계

## 목적

Workspace 멤버가 별도의 검색어·cursor·pageSize를 입력하지 않아도, 현재 Workspace의 Notion OAuth 연결로 접근 가능한 일반 페이지를 최근 수정 순으로 최대 20개 조회한다.

OAuth에서 사용자가 하나 또는 여러 최상위 페이지를 공유할 수 있다. Notion Search API가 반환하는 접근 가능 범위에는 공유된 페이지와 권한이 상속된 하위 페이지가 포함되므로, 서비스는 이 결과에서 일반 페이지 목록만 제공한다.

## API 계약

```http
GET /api/workspaces/{workspaceId}/integrations/notion/pages
Authorization: Bearer {serviceAccessToken}
```

요청 query parameter와 body는 사용하지 않는다. Workspace `OWNER`와 `MEMBER` 모두 호출할 수 있다.

응답은 다음 형태다.

```json
{
  "pages": [
    {
      "pageId": "3a4d8799-2e65-80f2-9283-ded68ea98c87",
      "title": "Notion API",
      "url": "https://app.notion.com/p/Notion-API-3a4d87992e6580f29283ded68ea98c87",
      "icon": null,
      "lastEditedTime": "2026-08-03T01:00:00.000Z",
      "favorite": false,
      "important": false
    }
  ],
  "truncated": false
}
```

- `pages`는 일반 페이지를 최근 수정 시각 내림차순으로 최대 20개 포함한다.
- 접근 가능한 일반 페이지가 21개 이상이면 `truncated=true`다.
- `nextCursor`는 공개 응답에서 제거한다.
- 기존 `favorite`·`important` 병합 동작은 유지한다.

## 일반 페이지 판정

Notion Search 결과의 Page `parent.type`을 읽어 다음과 같이 분류한다.

- 포함: `workspace`, `page_id` 부모를 가진 Page
- 제외: `database_id`, `data_source_id` 부모를 가진 Page

따라서 Database/Data Source 자체와 그 내부의 행 Page는 문서 목록에 포함하지 않는다. 계층 표시가 요구사항이 아니므로 `parentPageId`와 `depth`는 공개 응답에 추가하지 않는다.

## Provider 조회

서버가 Notion Search API의 pagination을 내부에서 처리한다.

1. `query`와 `start_cursor` 없이 첫 요청을 보낸다.
2. `page_size=100`, `last_edited_time` 내림차순 정렬, Page object filter를 사용한다.
3. 결과 순서를 유지하며 일반 페이지만 선택하고 `pageId`로 중복을 제거한다.
4. 일반 페이지 21개를 수집하거나 provider cursor가 끝날 때까지 다음 cursor를 조회한다.
5. 처음 20개만 응답하고 21번째가 있으면 `truncated=true`로 반환한다.

Database 행 Page가 검색 결과 앞쪽에 다수 포함될 수 있으므로 첫 provider 응답에서 일반 페이지가 20개 미만이어도 cursor가 남아 있으면 계속 조회한다.

## 오류와 권한

- Workspace 비멤버는 기존과 같이 `403 Forbidden`이다.
- Notion 연결이 없거나 사용할 수 없으면 기존 연결 오류 정책을 유지한다.
- provider 401 refresh, 429 재시도 및 안전한 오류 변환은 기존 `NotionApiService` 경계를 재사용한다.
- 개별 provider 응답이 잘못된 경우 부분 목록을 반환하지 않고 기존 provider 오류 정책에 따라 실패한다.

## 변경 범위

- 페이지 검색 Controller에서 `query`, `cursor`, `pageSize` 제거
- 공개 응답의 `nextCursor`를 `truncated`로 교체
- Notion Search client가 parent 정보와 provider cursor를 소비하도록 보완
- 일반 페이지 최대 20개 수집 orchestration 구현
- 기존 페이지 분류 병합 유지
- 관련 client/service/controller 테스트와 Notion flow 문서 갱신

## 제외 범위

- 링크 기반 페이지 등록 API
- 저장된 직접 등록 문서와 provider 결과 병합
- 페이지 계층·depth 반환
- Database 생성 API 변경
- Database·Data Source 및 내부 행 Page 조회 API
- `/pages/registered`와 preference 변경 API의 계약 변경

## 검증

- query parameter 없는 GET이 최대 20개와 `truncated`를 반환한다.
- Notion Search 요청에서 query가 생략되고 최근 수정 순 정렬이 적용된다.
- `workspace`·`page_id` 부모 Page는 포함한다.
- `database_id`·`data_source_id` 부모 Page는 제외한다.
- 첫 provider 페이지에서 20개를 채우지 못하면 다음 cursor를 조회한다.
- 일반 페이지가 정확히 20개면 `truncated=false`, 21개 이상이면 `true`다.
- 중복 pageId는 한 번만 반환한다.
- favorite·important 상태 병합과 Workspace MEMBER 권한은 유지된다.

