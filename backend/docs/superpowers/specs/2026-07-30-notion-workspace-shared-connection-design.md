# Workspace 단위 Notion 공동 연결 설계

## 목표

GitLab 프로젝트를 기준으로 생성된 서비스 `Workspace`에 Notion OAuth 연결을 귀속하고,
`Workspace` OWNER가 만든 하나의 연결을 OWNER와 MEMBER가 공동 사용한다.

별도의 `NotionTeam`과 이메일 초대 시스템은 만들지 않는다. 서비스 팀 생성과 구성원 참여는 기존
GitLab 로그인·Workspace 생성·Workspace 참여 흐름을 그대로 사용한다.

## 범위

### 포함

- 기존 `Workspace`와 `WorkspaceMember`를 Notion의 팀·멤버십 기준으로 사용
- OWNER 전용 Notion OAuth 시작, 재연결, 연결 해제
- OAuth callback에서 시작 사용자와 대상 Workspace 검증
- Workspace당 하나의 `NotionConnection`
- OWNER와 MEMBER의 공용 Notion 연결 상태 조회, 진단 및 API 사용
- Workspace 연결 행 기준 access token 조회, 401 refresh 및 동시성 제어
- access/refresh token의 서버 측 암호화와 클라이언트 비노출
- 기존 사용자 단위 연결 스키마에서 Workspace 단위 연결 스키마로 변경

### 제외

- `NotionTeam`, `NotionTeamMember`, `NotionTeamInvitation`
- 이메일 초대, 초대 수락·거절·만료
- `ADMIN` 역할
- OWNER 양도와 탈퇴 정책
- GitLab 로그인 전 사용자의 사전 초대
- Notion 데이터베이스 탐색·선택·복제와 위젯 기능

## 사용자 흐름

1. 사용자는 SSAFY GitLab 계정으로 서비스에 로그인한다.
2. GitLab Maintainer가 프로젝트를 선택해 서비스 `Workspace`를 생성하고 OWNER가 된다.
3. GitLab 프로젝트 멤버는 로그인 후 후보 검증을 거쳐 Workspace MEMBER로 참여한다.
4. OWNER가 Workspace 설정에서 Notion 연결을 시작한다.
5. 서버는 OWNER 권한을 확인하고 `userId`, `workspaceId`, `state`, `returnPath`, 만료 시각을
   암호화된 일회용 OAuth attempt 쿠키에 저장한다.
6. 사용자가 Notion 승인 화면에서 Workspace와 접근할 페이지를 선택한다.
7. callback은 attempt와 state를 검증하고, 사용자가 여전히 Workspace OWNER인지 다시 확인한다.
8. 서버는 authorization code를 token으로 교환해 해당 Workspace의 `NotionConnection`을 생성하거나
   기존 연결을 원자적으로 교체한다.
9. OWNER와 MEMBER는 별도 Notion OAuth 없이 같은 연결을 통해 Notion API를 사용한다.
10. 재인증이나 연결 해제가 필요하면 OWNER만 관리 작업을 수행한다.

## 권한 정책

| 작업 | OWNER | MEMBER |
|---|---:|---:|
| OAuth 연결 시작 | 허용 | 거부 |
| 재연결 | 허용 | 거부 |
| 연결 해제 | 허용 | 거부 |
| 연결 상태 조회 | 허용 | 허용 |
| 연결 진단 | 허용 | 허용 |
| Notion API 사용 | 허용 | 허용 |

인가 판단은 요청의 사용자 ID나 헤더를 신뢰하지 않고 JWT principal의 `userId`와 path의
`workspaceId`로 수행한다. 미소속 사용자는 Workspace 또는 연결의 상세 존재 여부를 알 수 없는
권한 오류를 받는다.

## 도메인과 저장 구조

### Workspace 멤버십

새로운 Notion 전용 팀 엔티티를 만들지 않는다. 다음 기존 엔티티를 그대로 사용한다.

- `Workspace`: 서비스 팀
- `WorkspaceMember`: 사용자 소속과 역할
- `WorkspaceRole`: `OWNER`, `MEMBER`

공통 Workspace 권한 서비스는 다음 경계를 제공한다.

```java
WorkspaceMember requireMember(Long userId, Long workspaceId);
WorkspaceMember requireOwner(Long userId, Long workspaceId);
```

### NotionConnection

`NotionConnection.serviceUserId`를 `NotionConnection.serviceWorkspaceId`로 교체한다. 기존
`workspaceId`는 Notion 공급자가 발급한 Workspace ID이므로 의미를 유지한다. 테이블은
`service_workspace_id`에 unique 제약을 두어 서비스 Workspace당 연결을 하나만 허용한다.

연결에는 다음 Notion 전용 상태를 유지한다.

- Notion workspace ID, 이름, 아이콘
- bot ID와 승인 owner ID
- token type
- 암호화된 access token과 refresh token
- 복제된 template ID
- `ACTIVE`, `REAUTH_REQUIRED`, 연결 해제 중 상태
- 생성·수정 시각

Notion refresh token과 상태를 `WorkspaceToolConnection`에 중복 저장하지 않는다.
`NotionConnection`이 OAuth 연결과 token 수명을 소유하고, 향후 선택된 Notion Database만
`WorkspaceToolConnection(provider=NOTION, resourceType=DATABASE)`로 표현한다.

## API 계약

### OAuth 시작

```http
POST /api/workspaces/{workspaceId}/integrations/notion/oauth/authorize
Authorization: Bearer <service-access-token>
Content-Type: application/json

{"returnPath":"/workspace/settings/integrations/notion"}
```

OWNER만 호출한다. 응답은 Notion authorization URL을 반환하며 기존 OAuth attempt 쿠키 보안 속성을
유지한다.

### OAuth callback

```http
GET /api/notion/oauth/callback?code=...&state=...
```

공개 callback이지만 암호화된 일회용 attempt 쿠키, state, 만료 시각을 모두 검증한다. callback
시점에 Workspace와 OWNER 권한을 다시 확인한다. 성공과 실패는 allowlist로 검증된 프런트 경로로
리다이렉트한다.

### 연결 조회·진단·해제

```http
GET    /api/workspaces/{workspaceId}/integrations/notion/connection
GET    /api/workspaces/{workspaceId}/integrations/notion/connection/diagnosis
DELETE /api/workspaces/{workspaceId}/integrations/notion/connection
```

조회와 진단은 MEMBER 이상, 해제는 OWNER만 허용한다. 응답에는 token 원문이나 암호문을 포함하지
않는다.

## 서비스 경계

- Workspace 권한 서비스: MEMBER/OWNER 검증
- `NotionOAuthStartService`: 검증된 사용자·Workspace 문맥으로 attempt 생성
- `NotionOAuthCallbackService`: attempt 소비, state·권한 재검증, token 교환과 연결 저장 조율
- `NotionConnectionService`: Workspace 기준 연결 생성·재연결
- `NotionAccessTokenService`: Workspace 기준 암호문 조회와 복호화
- `NotionTokenRefreshService`: Workspace 연결 행 잠금과 token 갱신
- `NotionConnectionQueryService`: MEMBER가 볼 수 있는 공개 연결 상태 조립
- `NotionConnectionDisconnectService`: OWNER 요청에 따른 revoke와 로컬 정리

Controller가 권한 검사만 하고 하위 서비스가 임의로 사용자 연결을 조회하지 않도록 모든 식별자를
`workspaceId`로 통일한다.

## 보안과 오류 처리

- OAuth 시작과 callback 양쪽에서 OWNER 권한을 검증한다.
- OAuth attempt는 일회성이며 만료 후 또는 소비 후 재사용할 수 없다.
- state는 상수 시간 비교를 유지한다.
- access/refresh token은 AES-256-GCM으로 암호화해 저장한다.
- token과 provider 원문 오류를 로그·응답·redirect query에 노출하지 않는다.
- MEMBER의 관리 요청은 403으로 거부한다.
- Workspace 미소속 요청은 403, 연결 없음은 검증된 멤버에게만 404로 응답한다.
- Notion 401은 한 번의 refresh와 재시도만 허용하고, refresh 불가능 시 `REAUTH_REQUIRED`로 전환한다.
- 같은 Workspace의 동시 refresh는 하나의 `NotionConnection` 행 잠금을 공유한다.

## 데이터 전환

현재 `service_user_id`만 가진 연결은 어느 Workspace에 귀속할지 자동으로 안전하게 결정할 수 없다.
사용자가 여러 Workspace에 속할 수 있기 때문이다. 따라서 자동 추측 마이그레이션은 하지 않는다.

개발 환경에서는 기존 `notion_connection` 데이터를 비우고 `workspace_id` unique 스키마로 전환한다.
운영 데이터가 존재한다면 배포 전에 사용자별 연결과 대상 Workspace의 명시적 매핑표를 준비해 별도
마이그레이션해야 한다.

## 테스트 전략

- Workspace 권한: MEMBER 허용, OWNER 요구, 미소속 거부
- OAuth 시작: OWNER 성공, MEMBER 403, 없는 Workspace 거부
- OAuth attempt: `workspaceId` 암호화 round-trip, 위변조·만료·state 불일치 거부
- callback: OWNER 재검증, Workspace 기준 연결 저장, 권한 변경 시 실패
- Repository: Workspace당 연결 unique, Workspace 기준 잠금 조회
- Token: Workspace 기준 복호화, 동시 refresh, refresh 불가 시 재인증 전환
- 연결 API: MEMBER 조회·진단 성공, MEMBER 해제 403, OWNER 해제 성공
- 회귀: token 비노출, 안전한 redirect, 기존 GitLab 로그인·Workspace 참여 흐름 유지

## 완료 조건

- 별도 NotionTeam이나 초대 관련 테이블·API 없이 기존 Workspace가 팀 경계가 된다.
- OWNER가 Notion을 연결·재연결·해제할 수 있다.
- MEMBER는 별도 OAuth 없이 Workspace 연결을 조회하고 Notion API를 사용할 수 있다.
- 모든 Notion token 조회와 갱신이 `workspaceId` 기준으로 동작한다.
- OAuth callback이 대상 Workspace와 OWNER 권한을 재검증한다.
- 관련 집중 테스트와 전체 백엔드 테스트가 통과한다.
