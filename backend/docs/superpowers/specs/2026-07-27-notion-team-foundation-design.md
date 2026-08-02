# Notion 전용 Team Foundation Story 1 설계

## 목표

서비스 사용자가 Notion 전용 Team을 만들고 가입된 다른 사용자를 MEMBER로 추가하며, 이후 Notion 공유 연결 API만 재사용할 소속·역할 검증 경계를 제공한다. Jira, GitLab, Mattermost와 프로젝트 전역 권한 모델에는 적용하지 않는다.

Story 1은 외부 Notion API를 호출하지 않는다. Notion OAuth, 팀 소유 NotionConnection, 연결 상태·진단·해제, 게스트 초대 상태, Notion 사용자 매핑은 각각 후속 Story의 범위다.

## 사용자 흐름

```text
인증 사용자가 NotionTeam 생성
→ 생성자를 OWNER NotionTeamMember로 같은 트랜잭션에서 등록
→ OWNER가 가입 사용자의 이메일로 MEMBER 추가
→ OWNER와 MEMBER가 자신이 속한 NotionTeam과 멤버 목록 조회
→ OWNER만 MEMBER 제거 가능
→ 후속 Notion API는 JWT userId와 X-Notion-Team-Id로 NotionTeamContext를 확인
```

## 도메인 모델

### NotionTeam

- `id`: Long
- `name`: 앞뒤 공백 제거 후 1~100자
- `createdAt`: Instant

### NotionTeamMember

- `id`: Long
- `notionTeamId`: NotionTeam 식별자
- `userId`: 서비스 사용자 식별자
- `role`: `OWNER`, `MEMBER`
- `createdAt`: Instant
- `(notionTeamId, userId)` unique

기존 엔티티와 동일하게 JPA 연관관계를 만들지 않고 식별자를 일반 컬럼으로 저장한다. NotionTeam 생성과 OWNER 등록은 하나의 트랜잭션으로 처리한다. 테이블 이름은 `notion_teams`, `notion_team_members`로 제한한다.

### NotionTeamRole

- `OWNER`: NotionTeam 멤버 추가·제거 권한
- `MEMBER`: NotionTeam과 멤버 목록 조회 권한

Story 1에는 역할 변경 API가 없다. NotionTeam 생성자만 OWNER가 되고 이메일로 추가되는 사용자는 항상 MEMBER다. OWNER 자신과 OWNER 역할의 NotionTeamMember는 제거할 수 없다.

### NotionTeamContext

- `notionTeamId`
- `userId`
- `role`

`NotionTeamContextService`는 `(notionTeamId, userId)`로 NotionTeamMember를 조회하고 요구 역할을 검증한다.

- `requireMember(userId, notionTeamId)`: OWNER와 MEMBER 허용
- `requireOwner(userId, notionTeamId)`: OWNER만 허용

NotionTeam 관리 API는 path의 `notionTeamId`를 이 경계에 전달한다. 후속 `/api/notion/**` API는 `X-Notion-Team-Id`를 파싱한 뒤 동일한 Notion 전용 경계를 사용한다. 다른 도메인은 이 헤더나 Context에 의존하지 않는다.

## API 계약

모든 API는 JWT 인증을 요구하며 `@AuthenticationPrincipal Long userId`만 요청 사용자로 신뢰한다.

### NotionTeam 생성

```http
POST /api/notion/teams

{
  "name": "A502 프로젝트팀"
}
```

생성된 NotionTeam과 요청 사용자의 `OWNER` 역할을 반환한다.

### 내 NotionTeam 목록

```http
GET /api/notion/teams
```

요청 사용자가 속한 NotionTeam만 반환하며 각 NotionTeam에서의 역할을 포함한다.

### NotionTeam 멤버 목록

```http
GET /api/notion/teams/{notionTeamId}/members
```

해당 NotionTeam의 OWNER와 MEMBER가 조회할 수 있다.

### MEMBER 추가

```http
POST /api/notion/teams/{notionTeamId}/members

{
  "email": "member@example.com"
}
```

OWNER만 호출할 수 있다. 이메일은 `trim` 후 소문자로 정규화하고 가입된 User를 조회한다. 추가되는 역할은 항상 MEMBER다.

### MEMBER 제거

```http
DELETE /api/notion/teams/{notionTeamId}/members/{memberId}
```

OWNER만 호출할 수 있다. 다른 NotionTeam의 memberId는 노출하지 않고 찾을 수 없는 대상으로 처리한다. OWNER 역할의 멤버는 제거할 수 없다.

성공 응답은 기존 `ApiResponse` 형식을 사용한다. Entity는 Controller 응답에 직접 반환하지 않는다.

## 오류 처리

| 상황 | HTTP | 공개 메시지 의미 |
|---|---:|---|
| NotionTeam 이름·이메일 형식 오류 | 400 | 요청값 검증 실패 |
| JWT 없음·무효 | 401 | 인증 필요 |
| NotionTeam 미소속·MEMBER의 관리 요청 | 403 | NotionTeam 접근 권한 없음 |
| NotionTeam, 가입 사용자 또는 대상 NotionTeamMember 없음 | 404 | 대상을 찾을 수 없음 |
| 이미 NotionTeam에 가입한 사용자 | 409 | 이미 등록된 NotionTeam 멤버 |
| OWNER 제거 요청 | 409 | OWNER는 제거할 수 없음 |

비즈니스 오류는 기존 `BusinessException`과 `GlobalExceptionHandler`를 사용하며 별도 오류 코드 필드를 추가하지 않는다.

## 동시성과 데이터 무결성

- `(notionTeamId, userId)` DB unique 제약으로 동시 중복 추가를 최종 차단한다.
- Service는 사전 중복 검사 후 저장하고 unique 위반도 동일한 409 정책으로 변환한다.
- NotionTeam 생성과 OWNER 등록은 같은 트랜잭션에서 성공하거나 함께 롤백한다.
- 제거 대상은 `(notionTeamId, memberId)`로 조회해 다른 NotionTeam의 NotionTeamMember를 삭제하지 않는다.

## 패키지와 컴포넌트

NotionTeam은 Notion 연동에만 사용하는 모델이므로 `com.sixmen.backend.integration.notion.team` 아래에 둔다. 프로젝트 최상위 `team` 패키지나 공통 Team 추상화는 만들지 않는다.

```text
integration/notion/team/
├─ controller/   NotionTeamController, NotionTeamApi
├─ dto/          요청·응답 record
├─ domain/       NotionTeam, NotionTeamMember, NotionTeamRole
├─ repository/   NotionTeamRepository, NotionTeamMemberRepository
├─ service/      NotionTeamService, NotionTeamContextService, NotionTeamContext
└─ exception/    NotionTeam 비즈니스 예외
```

## 테스트 전략

- Domain: NotionTeam 이름 정규화, 역할 규칙, OWNER 제거 차단
- Repository: `(notionTeamId, userId)` unique, 사용자별 NotionTeam 목록, `(notionTeamId, memberId)` 격리 조회
- Service: NotionTeam과 OWNER 원자적 생성, 가입 이메일 추가, 중복 409, OWNER 권한, 타 NotionTeam 접근 차단
- NotionTeamContextService: MEMBER 허용, OWNER 요구, 미소속 403
- Controller: JWT principal 사용, 입력 검증, 상태 코드와 `ApiResponse`, 임의 사용자 ID 무시
- Security: JWT 없는 `/api/notion/teams/**` 요청 401

## Story 1 완료 조건

- 인증 사용자가 NotionTeam을 만들고 자동으로 OWNER가 된다.
- OWNER가 가입 사용자를 MEMBER로 추가·제거한다.
- OWNER와 MEMBER가 자신이 속한 NotionTeam과 멤버 목록만 조회한다.
- MEMBER의 관리 요청과 다른 NotionTeam 접근이 403 또는 정보 비노출 404로 차단된다.
- OWNER 제거와 중복 NotionTeamMember 생성이 409로 차단된다.
- `NotionTeamContextService`가 후속 Story 2·3에서 재사용 가능한 Notion 전용 역할 검증 경계를 제공한다.
- NotionTeam 관련 집중 테스트에 신규 실패가 없다.
- Jira, GitLab, Mattermost와 프로젝트 전역 권한 구조가 변경되지 않는다.

## 명시적 비범위

- Notion OAuth와 NotionConnection 변경
- `/api/notion/**` 경로 전환
- 연결 확인·진단·해제의 NotionTeam 기준 전환
- Notion 게스트 초대와 초대 상태 관리
- 서비스 사용자와 Notion 사용자 ID 매핑
- 초대 이메일 발송과 미가입 사용자 대기 초대
- 역할 변경과 OWNER 양도
- 실제 Notion 데이터 조회

## 후속 Story

1. Story 2: OWNER OAuth와 NotionTeam 소유 NotionConnection
2. Story 3: 연결 상태·진단·해제의 NotionTeam 기준 전환
3. Story 4 이후: Explorer, Resource, Widget, Dashboard

각 Story는 선행 Story가 develop에 통합된 뒤 최신 origin/develop에서 별도 브랜치로 시작한다. Stacked Branch는 사용하지 않는다.
