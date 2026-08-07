# ADR-0003: Notion OAuth를 Spring Security 밖에서 직접 구현 (암호화 쿠키 기반)

- 상태: 제안
- 결정일: 2026-07-27
- 관련: [ADR-0001](0001-authentication-and-oauth-state.md) (세션 기반 OAuth2 전제를 Notion에 한해 뒤집음)

Notion 연동은 `spring-boot-starter-oauth2-client`를 사용하지 않고 OAuth 흐름을 직접 구현한다.
사용자 컨텍스트와 state는 세션이 아니라 **암호화된 HttpOnly 쿠키**로 전달한다.
GitLab 연동(세션 기반)과 구조가 달라지는 비용을 감수하고, 다중 인스턴스 확장성과
callback 검증 강도를 얻는다.

## 문맥

[ADR-0001](0001-authentication-and-oauth-state.md)은 "OAuth2(GitLab·Jira·Notion) 연동"을
전부 Spring Security OAuth2 Client + 세션(`IF_REQUIRED`)으로 가는 것을 전제했다.
GitLab 연동은 그 전제대로 구현됐다 — 세션에 `userId`를 넣고 콜백에서 꺼낸다.

그런데 세션 기반에는 ADR-0001이 이미 인식한 제약이 있다.

- **다중 인스턴스 불가.** ADR-0001 자체가 "다중 인스턴스/오토스케일 전에 1단계
  마이그레이션(OAuth state의 Redis 이관)을 반드시 선행해야 한다"고 못박았다.
  즉 세션 기반 연동이 늘어날수록 마이그레이션해야 할 지점도 늘어난다.
- Notion은 연동 결과를 프런트엔드로 되돌려야 한다. 승인 URL 발급과 복귀 경로(returnPath)
  관리가 필요한데, Spring Security의 기본 흐름은 서버 주도 redirect를 전제한다.

Notion 연동 시점에는 세션을 쓰지 않고도 같은 흐름을 만들 수 있는지 판단이 필요했다.

## 결정

Notion OAuth 흐름을 Spring Security OAuth2 Client 밖에서 직접 구현한다.

1. **컨텍스트 전달**: 세션 대신 암호화된 HttpOnly 쿠키(`notion_oauth_attempt`)에
   state·사용자 ID·복귀 경로·만료 시각을 담는다. `SameSite=Lax`, `Path`는 callback 경로로 한정.
2. **일회성 보장**: callback에서 쿠키를 **먼저 소비**한다. 검증 성공 여부와 무관하게 삭제
   응답을 먼저 추가한 뒤 복호화·만료 검증을 한다.
3. **state 비교**: `MessageDigest.isEqual`로 상수 시간 비교한다.
4. **키 분리**: 쿠키 암호화 키와 토큰 암호화 키를 **다른 값으로 강제**한다. 같으면 기동을 거부한다.
5. **토큰 암호화**: AES-256-GCM에 **목적별 AAD**(`access-token` / `refresh-token`)를 적용해
   두 컬럼 간 암호문 교체를 인증 실패로 만든다. 저장 형식에 버전 접두사(`v1`)를 둔다.
6. **실패 전달**: callback 실패는 예외를 던지지 않고 사전 정의된 enum 사유만 쿼리에 담아
   프런트로 302한다. provider 원문 오류는 노출하지 않는다.

GitLab 연동은 **그대로 세션 기반을 유지한다.** 이 결정은 Notion에만 적용된다.

## 검토한 대안들

### 대안 A — Spring Security OAuth2 Client + 세션 (GitLab과 동일)

- 장점: 두 연동의 구조가 같아진다. 검증된 스프링 기본 동작을 그대로 쓴다. 구현량이 적다.
- 단점: ADR-0001이 지적한 다중 인스턴스 제약을 Notion까지 확대한다.
  마이그레이션해야 할 지점이 하나 더 늘어난다. returnPath 관리를 위한 우회가 필요하다.
- 기각 사유: 세션 의존을 늘리는 방향이라 ADR-0001의 마이그레이션 부담을 키운다.

### 대안 B — OAuth state를 Redis에 저장 (ADR-0001의 1단계를 Notion에 먼저 적용)

- 장점: 다중 인스턴스 안전. ADR-0001이 예고한 방향과 일치한다.
- 단점: Redis 장애가 연동 시작을 막는다. 서버 상태를 늘린다.
  `OAuth2AuthorizationRequestRepository` 커스텀 구현이 필요하다.
- 기각 사유: 쿠키로 같은 목표(무상태)를 달성할 수 있고, 서버 저장소를 추가하지 않아도 된다.
  다만 GitLab의 state Redis 이관은 여전히 유효한 백로그다.

## 이유

- **무상태가 목적이다.** 쿠키에 컨텍스트를 담으면 서버가 상태를 갖지 않으므로
  다중 인스턴스에서 추가 작업 없이 동작한다. ADR-0001의 2단계(쿠키/STATELESS)가
  가리킨 방향을 Notion에서 먼저 실현한 셈이다.
- **검증 강도를 직접 통제할 수 있다.** 쿠키 선삭제, 상수 시간 state 비교, 허용 경로
  재검증, 목적별 AAD는 모두 표준 흐름에 없거나 기본값이 아니다. 직접 구현하면서 넣었다.
- **실패 정보 노출을 막는다.** 사유를 enum으로 제한하면 provider 오류 원문이나 내부
  예외가 프런트로 새지 않는다.
- GitLab을 같이 바꾸지 않은 것은 **동작하는 연동을 재작성하는 비용**을 피하기 위해서다.
  통일 여부는 provider가 늘어난 뒤 판단한다.

## 결과

- **두 연동의 구조가 갈린다.** OAuth 흐름, 컨텍스트 전달, 토큰 저장 테이블, 암호화 구현,
  예외 매핑이 모두 다르다. 새 provider를 붙일 때 어느 쪽을 따를지 기준이 없다
  ([decisions-later.md](../decisions-later.md)).
- Notion 연동은 세션에 의존하지 않으므로 **다중 인스턴스에서 그대로 동작한다.**
  GitLab 연동은 여전히 state의 Redis 이관이 선행되어야 한다.
- 암호화 키가 **두 개**로 늘어난다(`NOTION_TOKEN_ENCRYPTION_KEY_BASE64`,
  `NOTION_COOKIE_ENCRYPTION_KEY_BASE64`). 서로 달라야 하며 운영에서 함께 관리해야 한다.
- 쿠키를 쓰므로 운영 HTTPS 환경에서 `NOTION_COOKIE_SECURE=true`가 **필수**다.
  false로 배포되면 평문 전송된다.
- Spring Security가 검증하는 부분을 직접 구현했으므로, 검증 로직의 정확성은
  우리 테스트가 보장해야 한다.

## 후속 결정

- 새 provider의 구현 방식 기준 (Notion 방식 통일 / GitLab 방식 통일 / provider별 선택)
- 두 토큰 암호화 구현(`OAuthTokenCipher` / `AesGcmNotionTokenCipher`) 통합 여부
- 암호화 키 교체(rotation) 절차 — 현재 키를 바꾸면 기존 암호문을 복호화할 수 없다
