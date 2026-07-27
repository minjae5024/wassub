# Decisions Later — 미결정 사항

> ADR이 아닌 것들의 거주지. 해결 시 → ADR 승격 또는 항목 삭제.
> 작성 형식은 [`templates/decisions-later.md`](templates/decisions-later.md) 참조.

## 🕐 고도화 백로그 (나중에 할 것)

방향은 합의됐고 시점만 미룬 것. MVP 범위 밖.

| 항목 | 배경 | 우선순위 | 관련 |
|---|---|---|---|
| OAuth2 state/authorization request Redis 이전 | 현재 Spring Security 세션(`IF_REQUIRED`)에 보관. 다중 인스턴스·오토스케일 **전에 반드시 선행**해야 함 | P1 | [ADR-0001](adr/0001-authentication-and-oauth-state.md) 1단계 |
| 세션 → 쿠키/STATELESS 전환 | state가 Redis로 넘어간 뒤에야 가능. 전환 조건 자체도 미정 | P2 | [ADR-0001](adr/0001-authentication-and-oauth-state.md) 2단계 |
| AT 블랙리스트 (즉각 로그아웃) | 현재 로그아웃 후에도 AT는 만료(1시간)까지 유효 | P2 | [ADR-0002](adr/0002-refresh-token-redis-storage.md) |
| 다중 디바이스 RT 지원 | 현재 userId당 RT 1개. deviceId 발급 방식과 key 설계가 별도로 필요 | P2 | [ADR-0002](adr/0002-refresh-token-redis-storage.md) |
| JWT 서명 키 교체(rotation) 정책 | 현재 단일 secret 고정 (`JWT_SECRET`) | P2 | [ADR-0001](adr/0001-authentication-and-oauth-state.md) |
| Redis 운영 설정 (AUTH, TLS, 클러스터/센티넬) | 로컬·개발 단계는 평문 단독 인스턴스 | P2 | [ADR-0002](adr/0002-refresh-token-redis-storage.md) |
| Actuator 도입 | health endpoint로 애플리케이션 상태를 확인할 수 없음 (의존성 미추가) | P2 | — |
| `JwtAuthenticationFilter` DB 재조회 | 현재 클레임만으로 Authentication 생성. 사용자 삭제/권한 즉시 회수가 필요해지면 DB 조회로 전환 | P2 | — |
| 대시보드/인프라/알림/스크럼/AI 모듈 분리 | 요구사항 확정 후 별도 모듈로 추가. 현재 모듈은 `global`, `auth`, `user`, `integration`, `notion` | P2 | [project-overview.md](project-overview.md) |
| DB 마이그레이션 도구 도입 | `ddl-auto=update`는 컬럼 삭제·타입 축소를 반영하지 않아 스키마가 조용히 어긋난다 | P2 | [erd.md](erd.md) |
| `users` 프로필 컬럼 확장 | 닉네임·아바타 등. `updated_at`도 없다 | P3 | — |
| 외부 도구 토큰 동시 갱신 조율 | `GitLabTokenService`가 같은 사용자에 대해 동시 갱신되면 마지막 쓰기가 이긴다. 코드에 "측정된 필요가 생길 때까지 미룬다"고 명시 | P2 | [flows/gitlab-integration.md](flows/gitlab-integration.md) |
| 연동 해제 API | `ExternalOAuthTokenRepository.deleteAllByUserId`는 있으나 호출하는 엔드포인트가 없다 | P2 | — |
| 외부 도구 토큰 암호화 키 교체 절차 | 키를 바꾸면 기존 암호문을 복호화할 수 없다. 재암호화 절차가 없다. Notion은 키 교체 시 `REAUTH_REQUIRED`로 떨어져 전원 재연동이 필요하다 | P1 | [flows/notion-integration.md](flows/notion-integration.md) |
| Notion 연동 해제 API | `NotionConnectionRepository`에 삭제 메서드도, 해제 엔드포인트도 없다. GitLab도 동일 | P2 | — |
| Notion 연결 진단 외 실사용 API | 현재 Notion 호출은 `/connection/diagnosis`(`/users/me`) 하나뿐이다. 실제 데이터 수집 API가 붙어야 갱신 경로가 검증된다 | P2 | — |

## ⚠️ 보류/조율 (지금 갈등이거나 미정인 것)

방향이 안 정해진 것. 해결되면 ADR로 승격.

| 항목 | 쟁점 | 옵션 | 상태 |
|---|---|---|---|
| 외부 도구 AT/RT 암호화 방식 | 구현은 `AES/GCM/NoPadding` + 환경변수 키로 확정됐으나 ADR 기록이 없다. 키 교체 절차도 미정 | — | **사후 ADR 필요** |
| 외부 refresh token 폐기 정책 | 연동 해제·만료 시 외부 RT를 어떻게 폐기할지 | — | 미정 |
| provider별 OAuth scope | provider마다 필요한 최소 scope가 다름. 과도한 scope 요청은 권한 리스크 | — | 미정 |
| 외부 도구 장애 격리 방식 | 한 도구 연동 실패가 대시보드 전체 장애로 전파되지 않아야 한다는 원칙만 있음 | A: 부분 응답 / B: 캐시 fallback / C: 서킷 브레이커 | 미정 |
| ADR-0001·0002 상태 승격 | 두 ADR이 `제안` 상태인데 코드는 이미 그 결정대로 구현됨 | `승인`으로 올릴지 팀 확인 | 미정 |
| 외부 도구 토큰 저장 구조 이원화 | GitLab은 `external_oauth_tokens`, Notion은 `notion_connections` 별도 테이블을 쓴다. Notion 고유 필드(workspace, bot) 때문이지만 provider가 늘면 판단 기준이 필요 | A: 공통 테이블 + provider별 확장 / B: 현행 유지 | 미정 |
| 연동 구현 방식 이원화 | GitLab은 Spring Security OAuth2 Client + 세션, Notion은 직접 구현 + 암호화 쿠키([ADR-0003](adr/0003-notion-oauth-cookie-based-flow.md)). 각 결정은 기록됐으나 **새 provider가 어느 쪽을 따를지** 기준이 없다 | A: Notion 방식으로 통일 / B: GitLab 방식으로 통일 / C: provider 특성에 따라 선택 | 미정 |
| 토큰 갱신 전략 이원화 | GitLab은 만료 5분 전 사전 갱신, Notion은 401 기반 사후 갱신([ADR-0004](adr/0004-notion-token-refresh-on-401.md)). Notion은 provider가 만료 시각을 주지 않아서였지만 통일 여부는 미정 | A: 통일 / B: provider 응답에 따라 선택 | 미정 |
| 토큰 암호화 구현 이원화 | `OAuthTokenCipher`(GitLab)와 `AesGcmNotionTokenCipher`(Notion)가 별개다. 후자만 목적별 AAD와 버전 접두사를 쓴다 | A: Notion 구현으로 통일 / B: 현행 유지 | 미정 |
| `/api/v1/notion/**` 경로 | `conventions/api.md`의 "버전 세그먼트 금지"와 어긋난다. `SecurityConfig`에도 callback 경로가 개별 permitAll로 등록돼 있다 | A: `/api/notion/**`로 변경 / B: 규칙 예외로 인정 | 미정 |
| `users.role` 타입 | `String`이라 값 집합 검증 지점이 없다. 권한이 늘면 오타가 런타임까지 통과 | A: enum 전환 / B: 현행 유지 | 미정 |
| 연동 예외의 HTTP 매핑 | `GitLabIntegrationException`·`OAuthTokenException`에 `GlobalExceptionHandler` 전용 핸들러가 없어 500으로 나간다. Notion 예외는 502/503/409로 매핑돼 있어 일관되지 않다 | A: GitLab도 502 매핑 / B: 공통 연동 예외 도입 | 미정 |
| GitLab 설정 경로 이원화 | `spring.security.oauth2.client`와 `integration.gitlab`이 client-id/secret을 각각 참조한다. 같은 환경변수지만 설정 지점이 둘이어서 한쪽만 바꾸면 어긋난다 | A: 통합 / B: 현행 유지 | 미정 |

## 📋 분류 필요

기존 `docs/`에서 새 구조로 옮길 때 소속이 애매한 것.

| 파일/내용 | 애매한 이유 |
|---|---|
| `notion/` 패키지 | `integration/` 하위가 아니라 최상위 패키지로 있다. `architecture/overview.md`의 배치 규칙과 맞는지 확인 필요 |
