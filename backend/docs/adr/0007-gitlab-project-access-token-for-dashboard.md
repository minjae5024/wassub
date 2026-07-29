# ADR-0007: GitLab 대시보드 조회는 워크스페이스 단위 Project Access Token으로 한다

- 상태: 승인
- 결정일: 2026-07-28
- 관련: [workspace-setup](../flows/workspace-setup.md), [service-authentication](../flows/service-authentication.md), ADR-0005 (GitLab OAuth 토큰을 저장하지 않는다), 이슈 S15P11A502-111

## 문맥

ADR-0005에 따라 GitLab OAuth access token은 저장하지 않는다. 로그인 성공 직후
`removeAuthorizedClient`로 즉시 폐기하며(`GitLabOAuthSuccessHandler.handleLogin`의
`finally`), 워크스페이스 생성용으로만 setup ticket을 통해 Redis에 5분간 머문다.

그런데 GitLab 대시보드 조회 API 14개(`/project`, `/commits`, `/merge-requests` 등)는
GitLab API를 호출할 자격 증명이 필요하다. 구현 초기에는
`WorkspaceGitLabContextService`가 `GitLabTokenService.getValidAccessToken(userId)`를
호출해 `external_oauth_tokens`에서 토큰을 찾았으나, ADR-0005 때문에 이 테이블에
GitLab 행이 **절대 생성되지 않아 대시보드는 항상 실패하는 상태**였다.

또한 대시보드는 성격상 **워크스페이스 단위 공유 화면**이다. 같은 워크스페이스의
팀원 전원이 동일한 GitLab 프로젝트 정보를 본다. 조회 주체가 "지금 화면을 보고 있는
사용자"일 필요가 없고, 오히려 그렇게 만들면 팀원마다 GitLab 재인증이 필요해진다.

## 결정

1. **조회 자격 증명**: 대시보드는 사용자 OAuth access token이 아니라 **워크스페이스당
   1개의 GitLab Project Access Token(PAT)** 으로 GitLab을 읽는다.
2. **저장 위치**: 새 테이블을 만들지 않고 기존 `workspace_tool_connections`에 컬럼
   3개를 추가한다 — `access_token_id`, `encrypted_access_token`,
   `access_token_expires_at`. `external_oauth_tokens`는 건드리지 않는다.
3. **암호화**: 기존 `OAuthTokenCipher`(AES/GCM)를 재사용해 원문을 암호화 보관한다.
4. **발급 시점과 파라미터**: `WorkspaceSetupService.create`가 워크스페이스 생성과 같은
   트랜잭션에서 발급한다. 이름 `wassub-dashboard`, scope `["api", "self_rotate"]`,
   `access_level` 40(Maintainer).
5. **만료와 갱신**: 만료는 발급·rotate 시점부터 21일(`TOKEN_VALIDITY_DAYS`).
   갱신은 `POST /projects/:id/access_tokens/self/rotate`를 쓴다 — 회전 대상 토큰
   자신으로 인증하므로 token_id가 필요 없다.
6. **rotate 권한**: 워크스페이스 OWNER만 rotate할 수 있다. 조회(`getStatus`)는
   OWNER/MEMBER 모두 가능하다.
7. **응답에 원문 미포함**: 조회·rotate 응답은 `accessTokenId`, `expiresAt`,
   `active`/`rotated` 메타데이터만 담는다. 토큰 원문은 어떤 API로도 나가지 않는다.

## 검토한 대안들

### 사용자 OAuth access token을 DB에 영속화 (ADR-0005 뒤집기)

- 장점: 새 컬럼·암호화 경로 없이 기존 `external_oauth_tokens` 구조를 그대로 쓸 수 있다.
  refresh token으로 갱신되므로 만료 락아웃 위험이 없다.
- 단점: 장기 보관 대상이 **사용자 개인의 GitLab 전체 권한 토큰**이 된다. 토큰이 개인
  세션에 묶여 있어, 워크스페이스를 공유하는 팀원 각자가 GitLab 재인증을 거쳐야 자기
  토큰으로 대시보드를 볼 수 있다. 발급자가 팀을 떠나면 조회가 끊긴다.
- 기각 사유: ADR-0005의 핵심 관심사(개인 GitLab 장기 토큰을 DB에 두지 않는다)를
  정면으로 뒤집는다. 그리고 대시보드가 필요한 것은 "이 사용자의 권한"이 아니라
  "이 워크스페이스가 연동한 프로젝트를 읽을 권한"이므로, 개인 토큰은 범위가 과하다.

### PAT 전용 새 테이블 분리 (`workspace_access_tokens` 등)

- 장점: 토큰 수명주기(발급·rotate·폐기 이력)를 독립적으로 관리하기 쉽고, 워크스페이스당
  여러 개의 토큰을 두는 확장이 가능하다.
- 단점: 워크스페이스–GitLab 연동은 `workspace_tool_connections`의 유니크 제약
  `(provider, instance_id, external_project_id)`이 보장하는 **1:1** 관계이고, PAT도
  워크스페이스당 1개다. 1:1인 데이터를 나누면 조회마다 join이 붙고 두 행의 정합성을
  따로 지켜야 한다.
- 기각 사유: 지금 필요한 것은 "연동 하나에 딸린 토큰 하나"뿐이다. 여러 토큰이나 이력
  관리는 요구되지 않았으므로 테이블 분리는 과설계다.

## 이유

- 대시보드는 워크스페이스 공유 화면이므로 자격 증명의 수명도 **사용자 세션이 아니라
  워크스페이스에 맞춰야** 한다. PAT는 워크스페이스가 살아 있는 동안 유효하고 팀원
  전원이 공유하므로, 팀원별 재인증이 사라진다.
- PAT는 프로젝트 하나에만 유효하다. 개인 OAuth 토큰(사용자의 모든 프로젝트 접근
  가능)보다 권한 범위가 좁아, 저장되는 비밀값의 폭발 반경이 작다.
- `scope`에 `self_rotate`를 넣어 두면 만료 전 갱신이 GitLab 재인증 없이 가능하다.
  대신 만료 후에는 그 토큰 자신으로 인증할 수 없어 복구가 불가능해지는 트레이드오프를
  받아들인다(아래 결과 참조).
- 1:1 관계를 기존 연동 엔티티에 흡수하면 조회 경로가 하나로 유지된다 —
  `WorkspaceGitLabContextService`가 커넥션 한 번 조회로 프로젝트 ID와 토큰을 동시에 얻는다.

## 결과

- `WorkspaceGitLabContextService`의 의존성이 `GitLabTokenService` → `OAuthTokenCipher`로
  바뀌었다. `GitLabTokenService`는 다른 provider용 참조 구현으로 남는다.
- `external_oauth_tokens`에 GitLab 행은 계속 생기지 않는다. ADR-0005는 유지된다.
- `GitLabDashboardAccessException.Reason`에 `ACCESS_TOKEN_EXPIRED`(409)와
  `NOT_OWNER`(403)가 추가됐다. `GlobalExceptionHandler`의 switch가 exhaustive이므로
  Reason을 늘릴 때 핸들러도 함께 고쳐야 한다.
- **만료 후 복구가 불가능하다.** rotate는 회전 대상 토큰 자신으로 인증하므로, 21일을
  넘기면 해당 워크스페이스 대시보드를 되살릴 수 없다. MVP(3주 데모) 기간 내에는 만료가
  발생하지 않아 재인증 경로·스케줄러를 구현하지 않았다
  ([decisions-later.md](../decisions-later.md) 참조).
- **GitLab에 고아 PAT가 남을 수 있다.** `WorkspaceSetupService.create`는 PAT 생성과
  DB 저장을 한 트랜잭션에 두지만 GitLab 호출은 롤백되지 않는다. 생성 성공 후 트랜잭션이
  롤백되면 DB에 기록이 없고 GitLab에만 토큰이 남는다. 보상 트랜잭션(revoke)이 없어
  수동 정리가 필요하다 ([decisions-later.md](../decisions-later.md) 참조).
- **PAT를 발급할 때마다 GitLab 프로젝트 멤버에 봇 계정이 추가된다.** GitLab이 PAT마다
  `project_<id>_bot_<hash>` 사용자를 만들기 때문이다. 그 결과
  `GET /api/workspaces/{id}/gitlab/members` 응답에 사람이 아닌 멤버가 섞여 나온다
  (실측: 사람 6명 + 봇 8명). 멤버 목록을 사람에게 보여주는 화면은 이 계정들을 걸러야 한다.
- 워크스페이스를 만든 사람이 팀을 떠나도 대시보드는 계속 동작한다. PAT는 개인 계정이
  아니라 프로젝트에 묶여 있다.
