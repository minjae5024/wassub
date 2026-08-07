# Notion Team Foundation 구현 계획

> 티켓: `S15P11A502-132`
> 브랜치: `feature/S15P11A502-132-notion-team-foundation`
> 실행 방식: Task 단위로 subagent 실행 후, 각 Task 종료마다 테스트와 리뷰를 통과시킨다.

## 한 줄 목표

Notion 연동을 팀 단위로 확장하기 위해 `NotionTeam`과 OWNER/MEMBER 권한 기반을 만든다.

## Story 1 범위

포함한다.

- Notion 전용 팀 생성
- 팀 생성자를 OWNER로 자동 등록
- OWNER가 가입 사용자를 MEMBER로 추가
- OWNER가 MEMBER를 제거
- OWNER/MEMBER가 자기 팀과 멤버 목록 조회
- 다른 팀 접근 차단
- OWNER 제거 차단
- 중복 멤버 차단
- 후속 Story에서 쓸 `NotionTeamContextService` 제공

포함하지 않는다.

- 실제 Notion API 호출
- 공통 Notion API Client 확장
- Notion OAuth/Connection을 팀 소유로 전환
- 기존 `notion_connections` 변경
- 연결 진단 API 팀 기반 전환
- 초대 메일, 게스트 초대, 역할 변경

## 전체 흐름

```text
1. Team 저장 구조 생성
   NotionTeam / NotionTeamMember / Repository

2. 권한 경계 생성
   requireMember / requireOwner

3. 비즈니스 규칙 구현
   팀 생성, 목록 조회, 멤버 추가, 멤버 제거

4. API 노출
   /api/notion/teams

5. 검증과 문서 갱신
   보안 테스트, ERD, CONTEXT, 전체 테스트
```

---

## Task 1. 도메인과 Repository

만들 것:

- `integration/notion/team/domain/NotionTeam`
- `integration/notion/team/domain/NotionTeamMember`
- `integration/notion/team/domain/NotionTeamRole`
- `integration/notion/team/repository/NotionTeamRepository`
- `integration/notion/team/repository/NotionTeamMemberRepository`

핵심 규칙:

- `NotionTeam.name`은 trim 후 저장한다.
- 팀 이름은 빈 값 불가, 100자 초과 불가.
- `NotionTeamMember.role`은 `OWNER` 또는 `MEMBER`.
- `(notion_team_id, user_id)`는 unique.
- OWNER는 제거할 수 없다.
- JPA 연관관계는 만들지 않고 ID 컬럼으로만 연결한다.

테스트:

- 팀 이름 trim/검증
- OWNER/MEMBER 생성
- OWNER 제거 시 409
- 같은 팀 중복 멤버 저장 실패
- `(notionTeamId, memberId)` 조회가 다른 팀 멤버를 가져오지 않음

검증 명령:

```bash
cd backend
./gradlew test --tests '*NotionTeam*'
```

---

## Task 2. 권한 Context

만들 것:

- `integration/notion/team/service/NotionTeamContext`
- `integration/notion/team/service/NotionTeamContextService`

인터페이스:

```java
NotionTeamContext requireMember(Long userId, Long notionTeamId);
NotionTeamContext requireOwner(Long userId, Long notionTeamId);
```

핵심 규칙:

- OWNER와 MEMBER는 `requireMember` 통과.
- OWNER만 `requireOwner` 통과.
- 미가입 사용자는 403.
- MEMBER의 관리 권한 요청은 403.
- 이 service는 Story 2/3에서 Notion API 권한 검증에 재사용한다.

테스트:

- OWNER/MEMBER의 조회 권한 통과
- OWNER의 관리 권한 통과
- MEMBER의 관리 권한 실패
- 미가입 사용자의 접근 실패

검증 명령:

```bash
cd backend
./gradlew test --tests '*NotionTeamContextServiceTest'
```

---

## Task 3. Service

만들 것:

- `integration/notion/team/service/NotionTeamService`
- `integration/notion/team/dto/NotionTeamCreateRequest`
- `integration/notion/team/dto/NotionTeamResponse`
- `integration/notion/team/dto/NotionTeamMemberAddRequest`
- `integration/notion/team/dto/NotionTeamMemberResponse`

Service 메서드:

```java
NotionTeamResponse create(Long userId, NotionTeamCreateRequest request);
List<NotionTeamResponse> list(Long userId);
List<NotionTeamMemberResponse> listMembers(Long userId, Long notionTeamId);
NotionTeamMemberResponse addMember(Long userId, Long notionTeamId, NotionTeamMemberAddRequest request);
void removeMember(Long userId, Long notionTeamId, Long memberId);
```

핵심 규칙:

- 팀 생성과 OWNER 등록은 하나의 transaction.
- 목록 조회는 사용자가 속한 팀만 반환.
- 멤버 목록은 OWNER/MEMBER 모두 가능.
- 멤버 추가/삭제는 OWNER만 가능.
- 추가 대상 email은 trim + lowercase.
- 가입되지 않은 email은 404.
- 이미 팀 멤버면 409.
- OWNER 삭제는 409.

테스트:

- 팀 생성 시 OWNER 자동 등록
- 사용자별 팀 목록 조회
- 멤버 목록 권한
- OWNER 멤버 추가/삭제
- MEMBER 관리 요청 403
- 미가입 email 404
- 중복 멤버 409
- OWNER 삭제 409

검증 명령:

```bash
cd backend
./gradlew test --tests '*NotionTeamServiceTest' --tests '*NotionTeamContextServiceTest'
```

---

## Task 4. Controller API

만들 것:

- `integration/notion/team/controller/NotionTeamController`
- `integration/notion/team/controller/NotionTeamApi`

API:

```http
POST   /api/notion/teams
GET    /api/notion/teams
GET    /api/notion/teams/{notionTeamId}/members
POST   /api/notion/teams/{notionTeamId}/members
DELETE /api/notion/teams/{notionTeamId}/members/{memberId}
```

Controller 규칙:

- 모든 endpoint는 JWT 인증 필요.
- 사용자 식별은 `@AuthenticationPrincipal Long userId`만 사용.
- request body나 header에서 userId를 받지 않는다.
- 성공 응답은 `ApiResponse`.
- Entity 직접 반환 금지.
- request DTO는 `@Valid` 적용.

테스트:

- 토큰 없으면 401
- 팀 생성/목록/멤버 목록 응답
- OWNER 멤버 추가 성공
- MEMBER 멤버 추가 403
- OWNER 삭제 요청 409
- 다른 팀 접근 403
- validation 실패 400

검증 명령:

```bash
cd backend
./gradlew test --tests '*NotionTeamControllerTest'
```

---

## Task 5. 보안, 문서, 최종 검증

보안:

- `/api/notion/teams/**`는 public path에 추가하지 않는다.
- 토큰 없는 요청은 401이어야 한다.
- 기존 Notion OAuth callback public 설정은 유지한다.

문서:

- `backend/docs/erd.md`
  - `notion_teams`
  - `notion_team_members`
  - `(notion_team_id, user_id)` unique
- `backend/docs/CONTEXT.md`
  - `NotionTeam`
  - `NotionTeamMember`
  - `OWNER`
  - `MEMBER`

최종 검증:

```bash
cd backend
./gradlew test --console=plain --rerun-tasks
./gradlew build --console=plain
```

Git 확인:

```bash
git status --short --branch
git log --oneline -5
```

완료 기준:

- 인증 사용자가 팀을 만들면 OWNER가 된다.
- OWNER는 MEMBER를 추가/삭제할 수 있다.
- OWNER와 MEMBER는 자기 팀과 멤버 목록만 볼 수 있다.
- MEMBER는 관리 요청을 할 수 없다.
- 다른 팀 접근은 차단된다.
- OWNER 삭제와 중복 멤버 추가는 409로 막힌다.
- `NotionTeamContextService`가 후속 Story의 권한 검증 경계로 사용 가능하다.

## Subagent 분할

추천 분할:

1. Domain Agent: Task 1
2. Service Agent: Task 2, Task 3
3. Controller Agent: Task 4
4. Review Agent: Task 5와 전체 범위 검토

각 agent는 자기 Task 테스트를 통과시킨 뒤 종료한다. 다음 Task로 넘어가기 전 메인 세션에서 diff와 테스트 결과를 검토한다.
