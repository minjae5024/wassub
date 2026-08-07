# ADR-0006: 팀 공용 Notion 문서 탐색과 분류

- 상태: 폐기 — ADR-0009·ADR-0010으로 대체
- 결정일: 2026-07-28
- 티켓: S15P11A502-139

> **Superseded (2026-07-31):** 페이지 카탈로그의 소유 키와 API 경로는 NotionTeam이 아닌
> WASSUB Workspace 기준으로 교체되었다. 현재 기준은
> [ADR-0009](0009-notion-workspace-owned-shared-connection.md),
> [ADR-0010](0010-reset-legacy-notion-team-data.md),
> [현재 계획](../superpowers/plans/2026-07-31-notion-document-creation.md)을 따른다.
> 아래 내용은 당시 설계 이력이다.

## 목적

팀의 Notion 연결로 접근 가능한 페이지를 모달에서 검색하고, OWNER가 즐겨찾기와 중요문서를 팀 공용으로 지정한다. 모든 팀원은 등록된 문서의 Notion URL을 통해 원문으로 바로 이동할 수 있다.

## 결정

- API 경로는 `/api/notion/teams/{notionTeamId}/pages` 아래에 두며 버전 경로를 사용하지 않는다.
- OWNER와 MEMBER는 페이지 검색과 등록 목록 조회가 가능하고, 등록 상태 변경은 OWNER만 가능하다.
- 즐겨찾기와 중요문서는 서로 독립된 팀 공용 상태이며 한 페이지가 두 상태를 동시에 가질 수 있다.
- `notion_page_preferences`는 `(notion_team_id, notion_page_id)`를 유일키로 사용한다. 두 상태가 모두 `false`이면 행을 삭제한다.
- 페이지 등록 시 서버가 Notion API로 접근 권한을 검증하고 `title`, `url`, `icon`을 저장한다. 클라이언트가 보낸 표시 정보는 신뢰하지 않는다.
- 검색은 Notion Search API의 cursor를 그대로 사용한다. 검색 지연이나 빈 결과는 정상 빈 목록으로 반환한다.
- 원문 이동은 별도 redirect API 없이 응답의 `url`을 프론트가 새 창으로 연다.

## API

```http
GET /api/notion/teams/{notionTeamId}/pages?query={query}&cursor={cursor}&pageSize={1..100}
GET /api/notion/teams/{notionTeamId}/pages/registered?category=ALL|FAVORITE|IMPORTANT
PUT /api/notion/teams/{notionTeamId}/pages/{pageId}/preference

{
  "favorite": true,
  "important": false
}
```

페이지 응답은 `pageId`, `title`, `url`, `icon`, `lastEditedTime`, `favorite`, `important`를 제공한다.

## 구현 계획

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` to implement the tasks in order. 체크박스로 진행 상태를 관리한다.

**목표:** 팀 멤버가 접근 가능한 Notion 페이지를 검색하고 OWNER가 팀 공용 즐겨찾기·중요문서를 관리하는 무버전 API를 제공한다.

**구조:** 기존 팀 소유 OAuth token과 401 refresh 경계를 재사용한다. Provider Client가 Notion 페이지를 조회하고, 애플리케이션 서비스가 팀 권한과 `NotionPagePreference`를 결합한다.

**기술:** Java 21, Spring Boot, Spring Data JPA, Spring RestClient, JUnit 5, Mockito, MockRestServiceServer

### 공통 제약

- 신규 공개 API에 `/v1`과 같은 버전 경로를 넣지 않는다.
- 클래스와 핵심 메서드에는 기존 Notion 코드와 같은 형태의 상세 한글 Javadoc과 필요한 `ponytail` 주석을 작성한다.
- 구현 범위 밖의 기존 코드와 다른 연동 도메인은 수정하지 않는다.
- 각 Task는 핵심 계약 테스트만 작성하고 별도 커밋으로 종료한다.
- 커밋 메시지에 `[S15P11A502-139]`를 포함한다.

---

### Task 1: Notion 페이지 검색·조회 Client

**파일:**

- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionPageSummary.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionPageSearchResult.java`
- 수정: `backend/src/main/java/com/sixmen/backend/integration/notion/client/NotionApiClient.java`
- 수정: `backend/src/main/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClient.java`
- 수정: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionApiService.java`
- 테스트: `backend/src/test/java/com/sixmen/backend/integration/notion/client/RestClientNotionApiClientTest.java`
- 테스트: `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionApiServiceTest.java`

**인터페이스:**

```java
NotionPageSearchResult searchPages(String accessToken, String query, String startCursor, int pageSize);
NotionPageSummary retrievePage(String accessToken, String pageId);
NotionPageSearchResult searchPages(Long notionTeamId, String query, String cursor, int pageSize);
NotionPageSummary retrievePage(Long notionTeamId, String pageId);
```

- [ ] Search API가 bearer token, `Notion-Version`, Page filter, cursor와 page size를 전달하고 페이지 표시 정보와 다음 cursor를 변환하는 실패 테스트를 작성한다.
- [ ] Retrieve Page가 ID를 path segment로 조립하고 페이지 표시 정보를 변환하는 실패 테스트를 작성한다.
- [ ] 두 테스트가 기능 부재로 실패하는 것을 확인한다.
- [ ] Client와 모델을 최소 구현하고 `NotionApiService`의 기존 401 1회 갱신 경계를 검색·조회에도 재사용한다.
- [ ] `RestClientNotionApiClientTest`, `NotionApiServiceTest`를 실행해 통과를 확인한다.
- [ ] `feat: [S15P11A502-139] Notion 페이지 검색 클라이언트 추가`로 커밋한다.

### Task 2: 팀 공용 분류 저장과 API

**파일:**

- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/page/domain/NotionPagePreference.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/page/repository/NotionPagePreferenceRepository.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/page/service/NotionTeamPageService.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/page/controller/NotionTeamPageController.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/page/dto/NotionPagePreferenceRequest.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/page/dto/NotionPageResponse.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/page/dto/NotionPageSearchResponse.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/page/domain/NotionPageCategory.java`
- 수정: `backend/docs/ERD.md`
- 테스트: `backend/src/test/java/com/sixmen/backend/integration/notion/page/service/NotionTeamPageServiceTest.java`
- 테스트: `backend/src/test/java/com/sixmen/backend/integration/notion/page/controller/NotionTeamPageControllerTest.java`

**인터페이스:**

```java
NotionPageSearchResponse search(Long userId, Long notionTeamId, String query, String cursor, int pageSize);
List<NotionPageResponse> listRegistered(Long userId, Long notionTeamId, NotionPageCategory category);
NotionPageResponse updatePreference(Long userId, Long notionTeamId, String pageId,
                                    NotionPagePreferenceRequest request);
```

- [ ] MEMBER 검색 결과에 팀 공용 `favorite`·`important` 상태가 합쳐지는 서비스 실패 테스트를 작성한다.
- [ ] MEMBER의 변경은 거부되고 OWNER의 변경은 Notion 조회 결과만 저장하며 두 상태가 모두 `false`이면 삭제되는 실패 테스트를 작성한다.
- [ ] 무버전 Controller 경로와 principal·path variable 전달을 검증하는 핵심 MVC 실패 테스트를 작성한다.
- [ ] 테스트가 기능 부재로 실패하는 것을 확인한다.
- [ ] 엔티티, Repository, 서비스, DTO, Controller를 최소 구현하고 ERD를 동기화한다.
- [ ] 새 서비스·Controller 테스트와 기존 Notion 관련 테스트를 실행해 통과를 확인한다.
- [ ] `feat: [S15P11A502-139] 팀 공용 Notion 문서 분류 API 추가`로 커밋한다.

## 결과와 한계

Notion Search API는 접근 가능한 모든 페이지의 완전한 열거와 즉시 반영을 보장하지 않는다. 따라서 모달은 cursor 기반 추가 조회와 새로고침을 제공해야 한다. 루트 페이지 선택과 Database 생성은 다음 Story에서 별도로 처리한다.
