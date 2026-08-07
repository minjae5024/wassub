# ADR-0005: GitLab 숫자 ID 기반 로그인, 이메일·비밀번호 인증 제거

- 상태: 제안
- 결정일: 2026-07-27
- 관련: ADR-0001 (JWT + 세션 인증 틀 자체는 유지), 이슈 S15P11A502-80

## 문맥

기존 `users`는 이메일·BCrypt 비밀번호로 자체 회원가입/로그인을 했다(`/api/auth/signup`,
`/api/auth/login`). 그런데 실제 사용자는 SSAFY 내부 GitLab(`lab.ssafy.com`) 계정을
이미 갖고 있고, 서비스는 GitLab API 호출 권한이 필요해 어차피 GitLab OAuth 연동을
구현해야 했다. 두 개의 별도 자격 증명(WASSUB 비밀번호 + GitLab OAuth)을 사용자에게
요구할 이유가 없었고, 이메일은 사용자가 자유롭게 입력하는 값이라 GitLab 계정과의
연결점으로 신뢰할 수 없었다(오타, 이메일 변경, 대소문자 등으로 매칭이 깨진다).

## 결정

1. **로그인 자격 증명 전환**: 이메일·비밀번호 로그인/회원가입 API(`/api/auth/login`,
   `/api/auth/signup`)를 제거한다. 로그인은 GitLab OAuth를 통해서만 이루어진다.
2. **join 키는 숫자 ID**: GitLab이 발급하는 숫자 사용자 `id`를 WASSUB 내부 사용자와
   연결하는 유일한 키로 쓴다. `email`은 절대 join 키로 쓰지 않는다 — GitLab 쪽 이메일이
   바뀌거나 WASSUB `users.email`과 달라도 연결이 끊기지 않아야 한다.
3. **프로필은 스냅샷**: GitLab의 `username`/`name`/`email`/`avatar_url`은
   `user_tool_accounts`에 매 로그인마다 갱신되는 **스냅샷**으로만 저장한다. 이 값들은
   표시·연락용이며 어떤 조회의 키로도 쓰지 않는다.
4. **`users`와 `user_tool_accounts` 분리**: `users.id`가 WASSUB 내부 사용자 식별자이자
   JWT `sub`로 남는다. 외부 도구별 식별자와 프로필은 별도 `user_tool_accounts`
   테이블에 둬서, 이후 다른 도구가 로그인 수단으로 추가돼도 `users` 자체를 건드리지
   않는다.
5. **동시성은 DB 유니크 제약 + 재시도로 해결**: 같은 GitLab ID로 동시에 최초 로그인이
   들어오면 애플리케이션 레벨 락 대신 `(provider, instance_id, provider_user_id)`
   유니크 제약과 `REQUIRES_NEW` 트랜잭션 재조회로 정합성을 보장한다
   (`GitLabUserAccountService`/`GitLabUserAccountWriter`, [flows/service-authentication.md](../flows/service-authentication.md)).
6. **OAuth 토큰은 이 결정의 범위 밖**: GitLab access/refresh token 저장 여부·방식은
   이 ADR에서 정하지 않는다. 기존 `external_oauth_tokens`(연동용)는 그대로 둔다.

## 검토한 대안들

### 이메일을 join 키로 사용 (GitLab 이메일 == WASSUB 이메일이면 같은 사용자로 간주)

- 장점: 새 테이블(`user_tool_accounts`) 없이 기존 `users.email`만으로 연결 가능.
- 단점: 이메일은 GitLab·WASSUB 양쪽에서 각각 바뀔 수 있는 값이라 연결이 조용히
  끊기거나, 두 사람이 같은 이메일을 잘못 입력해 계정이 병합되는 위험이 있다.
- 기각 사유: "같은 사람"을 판단하는 키가 두 시스템이 독립적으로 바꿀 수 있는 값이면
  안 된다. GitLab이 발급하고 절대 바뀌지 않는 숫자 `id`가 유일하게 안전한 키다.

### `users`에 GitLab 식별자 컬럼을 직접 추가 (`gitlab_id` 등)

- 장점: 테이블을 하나 안 늘려도 된다.
- 단점: 도구가 하나 더 늘어나면(`jira_id`, `notion_id`...) `users`가 계속 넓어지고,
  프로필 스냅샷 필드까지 얹으면 `users`의 책임이 "내부 사용자 정체성"과 "외부
  프로필 캐시"로 섞인다.
- 기각 사유: `user_tool_accounts`로 분리하면 `users`는 내부 정체성만 책임지고,
  이후 다른 도구가 로그인 수단으로 추가돼도 스키마 확장이 새 row 추가로 끝난다.

## 이유

- GitLab 숫자 ID는 SSAFY GitLab 인스턴스가 발급하고 변경되지 않는 값이므로, 이메일보다
  훨씬 안정적인 연결 키다.
- 사용자 입장에서 서비스 자체 비밀번호를 따로 만들 이유가 없다 — 어차피 GitLab
  OAuth로 도구 연동 인증을 거친다.
- `user_tool_accounts` 분리는 "내부 사용자 정체성"과 "외부 도구 프로필 스냅샷"의
  책임을 나눠, 이후 다른 도구가 로그인 수단으로 추가돼도 `users` 스키마를 건드리지
  않는다.
- DB 유니크 제약 기반 동시성 처리는 별도 분산 락 없이 정합성을 보장하면서 구현이
  단순하다.

## 결과

- `POST /api/auth/login`, `POST /api/auth/signup`는 더 이상 존재하지 않는다.
  `users.password` 컬럼도 삭제됐다.
- `AuthService.issueTokens(User)`가 `public`으로 노출되어, GitLab OAuth 콜백 처리부가
  내부 사용자를 확보한 뒤 호출하는 서버 내부 API가 됐다. JWT 발급·검증
  자체(ADR-0001)는 변경되지 않는다.
- GitLab OAuth 콜백(`GitLabOAuthSuccessHandler`)이 실제로 `GitLabUserAccountService.findOrCreate`
  → 로그인 code 발급 → `AuthService.issueTokens`를 호출하도록 연결됐다
  ([flows/service-authentication.md](../flows/service-authentication.md) 참조).
- `users.email`은 nullable·non-unique로 바뀌어 표시용 값일 뿐, 어떤 조회 조건으로도
  쓰이지 않는다.
- 기존 가입 사용자가 없다는 전제로 진행했다 — 데이터 마이그레이션(기존 사용자를
  GitLab 계정에 매핑하는 절차)은 필요하지 않았다.

## 후속 결정

- GitLab access/refresh token 저장 여부와 방식 — **해결**: 저장하지 않는다. GitLab 로그인은
  code 교환 방식으로 끝나고, 워크스페이스 생성용 access token은 setup ticket으로 Redis에만
  잠깐 머문다 ([flows/gitlab-integration.md](../flows/gitlab-integration.md)). 기존
  `external_oauth_tokens`(연동용)는 GitLab 행이 생기지 않을 뿐 스키마 자체는 남겨뒀다.
- 다른 도구(Jira 등)가 로그인 수단으로 추가될 때 `user_tool_accounts`를 그대로
  재사용할지 여부.
