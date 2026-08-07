# Notion 멤버 권한·개인 즐겨찾기 프론트엔드 전달 문서

> 백엔드 구현 기준: `fix/notion-member-preferences`

## 변경 요약

백엔드는 중요문서를 워크스페이스 공용으로 유지하고, 즐겨찾기를 인증 사용자 개인 데이터로 분리한다.
모든 워크스페이스 멤버는 템플릿 조회·등록·수정, 중요문서 등록·해제, 본인의 즐겨찾기 등록·해제를 할 수 있다.
Notion OAuth 연결·해제와 Database 생성 권한은 기존처럼 OWNER 전용이다.

프론트에서 `userId`를 보내지 않는다. 백엔드가 Bearer token의 인증 principal을 사용한다.

## 페이지 preference 변경

경로와 HTTP method는 변경되지 않는다.

```http
PUT /api/workspaces/{workspaceId}/integrations/notion/pages/{pageId}/preference
Authorization: Bearer {serviceAccessToken}
Content-Type: application/json
```

요청 body는 `favorite` 또는 `important` 중 정확히 하나만 포함해야 한다.

```json
{ "favorite": true }
```

```json
{ "important": false }
```

- `true`: 선택한 분류를 등록한다.
- `false`: 선택한 분류를 해제한다.
- 두 필드를 모두 보내거나 둘 다 생략하면 `400 Bad Request`이다.
- `favorite` 요청은 현재 인증 사용자의 즐겨찾기만 변경한다.
- `important` 요청은 워크스페이스 공용 중요문서만 변경한다.

응답 형식과 필드 타입은 기존과 동일하다.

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

응답의 `favorite`은 현재 인증 사용자의 상태이고, `important`는 워크스페이스 공용 상태이다.

## 분류된 페이지 목록 조회

경로, query parameter, 응답 wrapper와 각 항목의 필드는 변경되지 않는다.

```http
GET /api/workspaces/{workspaceId}/integrations/notion/pages/registered?category=ALL|FAVORITE|IMPORTANT
Authorization: Bearer {serviceAccessToken}
```

`ApiResponse.data`는 기존과 동일한 JSON 배열이다. 각 항목은 아래 일곱 필드만 사용한다.

```json
[
  {
    "pageId": "page-id",
    "title": "Page title",
    "url": "https://www.notion.so/page-id",
    "icon": null,
    "lastEditedTime": "2026-08-05T00:00:00.000Z",
    "favorite": true,
    "important": true
  }
]
```

- `FAVORITE`: 현재 인증 사용자의 즐겨찾기만 반환한다.
- `IMPORTANT`: 워크스페이스 공용 중요문서를 반환한다.
- `ALL`: 두 목록을 page ID로 합치고 중복을 제거한다.
- 동일 페이지가 두 분류에 있으면 항목 하나에 `favorite=true`, `important=true`가 표시된다.
- `userId`, 새 wrapper, pagination 필드는 추가되지 않는다.

일반 페이지 조회 응답의 `favorite`도 현재 인증 사용자 기준으로 변경되며 응답 스키마는 유지된다.

## 템플릿 권한

기존 템플릿 조회·등록·수정 API의 경로와 DTO는 바뀌지 않는다. 기존 OWNER 전용 mutation 제한만
MEMBER 이상으로 완화된다. 템플릿 삭제 API는 추가되지 않는다.

## 프론트 반영 체크리스트

- preference 요청 타입을 다음과 같은 상호 배타 union으로 변경한다.

```ts
export type NotionPagePreferenceRequest =
  | { favorite: boolean; important?: never }
  | { important: boolean; favorite?: never };
```

- 중요문서 등록·해제·되돌리기는 `{ important: boolean }`만 보낸다.
- 즐겨찾기 등록·해제·되돌리기는 `{ favorite: boolean }`만 보낸다.
- 반대쪽 현재 상태를 계산해 요청 body에 함께 넣던 로직은 제거한다.
- 모든 활성 워크스페이스 멤버에게 템플릿, 중요문서, 즐겨찾기 관리 UI를 표시한다.
- Notion OAuth 연결·해제와 Database 생성 UI의 OWNER 제한은 유지한다.
- 기존 응답 parser, `notices`·`favorites` 상태, `ALL` 목록 분류 로직은 유지한다.
- MEMBER 계정 두 개로 서로 다른 즐겨찾기가 격리되는지 확인한다.

## 배포 주의

현재 프론트는 preference PUT에 `favorite`와 `important`를 함께 보내므로 새 백엔드에서는 `400`을 받는다.
기존 프론트와 새 백엔드를 장시간 혼용하지 않는다.

1. 백엔드 데이터 전환 스크립트의 preflight와 결과를 확인한다.
2. 같은 유지보수 창에서 백엔드와 프론트를 연속 배포한다.
3. 두 배포가 끝난 뒤 MEMBER 계정으로 템플릿 수정, 공용 중요문서 등록·해제, 개인 즐겨찾기 등록·해제를 smoke test한다.
4. 서로 다른 두 MEMBER 계정에서 즐겨찾기 목록이 분리되고 중요문서 목록은 동일한지 확인한다.
