# Notion Team Shared Connection Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 초대·수락 없이 이미 GitLab 로그인한 서비스 사용자가 팀의 하나의 Notion 연결과 토큰을 공동 사용하게 한다.

**Architecture:** `NotionConnection`의 소유 키를 `serviceUserId`에서 `notionTeamId`로 바꾸고, OAuth 연결 관리는 OWNER에게만 허용한다. 일반 Notion 호출은 MEMBER 검증 후 팀 ID로 연결·토큰을 조회하며 기존 암호화와 401 갱신 규칙은 유지한다.

**Tech Stack:** Java 21, Spring Boot, Spring Security, Spring Data JPA, JUnit 5, Mockito

## Global Constraints

- 초대·수락·만료 기능은 구현하지 않는다.
- 팀원은 GitLab 로그인을 최소 한 번 완료해 `User`가 존재한다고 가정한다.
- API 경로에 `/v1` 같은 버전 세그먼트를 사용하지 않는다.
- 주석은 한글로 작성한다.
- 핵심 권한·소유권 회귀 테스트만 추가하고 단계별로 커밋한다.

---

### Task 1: Notion 연결의 팀 소유권 전환

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/domain/NotionConnection.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/repository/NotionConnectionRepository.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionAccessTokenService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionTokenRefreshService.java`
- Test: 관련 domain/repository/service 기존 테스트

**Interfaces:**
- Produces: `findByNotionTeamId(Long)`, `findByNotionTeamIdForUpdate(Long)`, 팀 ID 기반 저장·조회·갱신

- [ ] 기존 테스트를 팀 ID 의미로 최소 수정하고 실패를 확인한다.
- [ ] 엔티티 컬럼과 유니크 제약을 `notion_team_id`로 변경한다.
- [ ] Repository와 서비스의 식별자를 `notionTeamId`로 변경한다.
- [ ] 관련 테스트를 실행해 통과를 확인한다.
- [ ] `feat: [S15P11A502-132] Notion 연결을 팀에 귀속`으로 커밋한다.

### Task 2: OWNER 전용 팀 OAuth와 무버전 경로

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/domain/NotionOAuthAttempt.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/domain/NotionOAuthAttemptFactory.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/security/AesGcmNotionOAuthAttemptCookieCodec.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionOAuthStartService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionOAuthCallbackService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/controller/NotionOAuthController.java`
- Modify: `backend/src/main/java/com/sixmen/backend/global/security/SecurityConfig.java`
- Test: OAuth Attempt, codec, start, callback, controller 기존 테스트

**Interfaces:**
- Consumes: Task 1의 팀 ID 기반 `NotionConnectionService.saveOrUpdate(Long notionTeamId, ...)`
- Produces: `POST /api/notion/teams/{notionTeamId}/oauth/authorize`, `GET /api/notion/oauth/callback`

- [ ] OAuth 핵심 테스트를 팀 ID와 OWNER 검증 기준으로 수정해 실패를 확인한다.
- [ ] OAuth 시작 전에 `requireOwner(userId, notionTeamId)`를 호출한다.
- [ ] Attempt와 암호화 쿠키에 `notionTeamId`를 보존하고 callback에서 팀 연결을 저장한다.
- [ ] `/api/v1`을 제거하고 Security callback 허용 경로를 갱신한다.
- [ ] 관련 테스트를 실행해 통과를 확인한다.
- [ ] `feat: [S15P11A502-132] 팀 단위 Notion OAuth 연결`로 커밋한다.

### Task 3: MEMBER 공동 Notion 호출

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/controller/NotionConnectionController.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionApiService.java`
- Modify: 필요한 Notion API 서비스 호출부
- Test: `NotionConnectionControllerTest.java`, `NotionApiServiceTest.java`

**Interfaces:**
- Consumes: `NotionTeamContextService.requireMember(Long userId, Long notionTeamId)` 및 팀 ID 기반 토큰 서비스
- Produces: `GET /api/notion/teams/{notionTeamId}/connection/diagnosis`

- [ ] 비멤버 거부와 MEMBER 공동 호출 테스트를 작성해 실패를 확인한다.
- [ ] Controller에서 멤버십 검증 후 팀 ID로 `NotionApiService`를 호출한다.
- [ ] API 호출과 401 갱신이 동일 팀 연결을 사용하도록 정리한다.
- [ ] 관련 테스트를 실행해 통과를 확인한다.
- [ ] `feat: [S15P11A502-132] 팀원 Notion 연결 공동 사용`으로 커밋한다.

### Task 4: 문서 동기화와 최종 검증

**Files:**
- Modify: `backend/docs/ERD.md`
- Modify: `backend/docs/CONTEXT.md`
- Modify: `backend/docs/flows/notion-integration.md`

**Interfaces:**
- Consumes: Task 1~3의 최종 엔티티와 API 경로

- [ ] ERD의 `notion_connection` 소유 키를 `notion_team_id`로 변경한다.
- [ ] 연결 용어와 OAuth/API 흐름을 팀 소유 기준으로 갱신한다.
- [ ] Notion 및 팀 관련 테스트 묶음과 전체 backend 테스트를 실행한다.
- [ ] `docs: [S15P11A502-132] 팀 공유 Notion 연결 문서 동기화`로 커밋한다.
