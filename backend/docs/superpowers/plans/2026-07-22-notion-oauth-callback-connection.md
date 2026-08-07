# Notion OAuth Callback과 암호화 연결 저장 구현 계획

> 실행 방식: `superpowers:subagent-driven-development`로 각 작업마다 구현 담당, 명세 검토, 코드 품질 검토를 순차 수행한다.

**목표:** 검증된 OAuth Attempt 쿠키를 소비해 Notion authorization code를 token으로 교환하고, token을 AES-256-GCM으로 암호화해 PostgreSQL에 연결 정보와 함께 저장한 뒤 안전한 프런트엔드 경로로 redirect한다.

**구조:** Callback Controller는 HTTP 입출력만 담당하고, Callback Service가 검증 순서를 조율한다. token 암호화와 JPA 저장은 Connection Service 경계에 두며 Entity에는 암호문만 전달한다. callback은 Notion에서 돌아오는 브라우저 요청이므로 정확한 경로만 `permitAll`로 열고, 일회성 암호화 쿠키와 state 일치 검증으로 요청을 보호한다.

**기술:** Java 21, Spring Boot 4.1, Spring Security, Spring Data JPA, PostgreSQL/H2, AES/GCM/NoPadding, JUnit 5, AssertJ, Mockito, MockMvc

## 공통 제약

- 티켓 번호는 `S15P11A502-64`를 사용한다.
- access token, refresh token, authorization code, state, Client Secret, 암호화 키를 로그·예외·`toString()`·HTTP 응답에 노출하지 않는다.
- 기존 사용자 문서 변경과 `.idea/`, `AGENTS.md` 등 관련 없는 파일은 수정하거나 커밋하지 않는다.
- 8단계 token 갱신과 9단계 실제 Notion API 호출은 구현하지 않는다.
- 각 작업은 실패 테스트 확인 → 최소 구현 → 대상 테스트 통과 → 검토 → 작은 커밋 순서로 진행한다.

---

## Task 1: token 암호화 설정과 AES-GCM 경계

**파일**

- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionTokenEncryptionProperties.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/security/NotionTokenPurpose.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/security/NotionTokenCipher.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/security/AesGcmNotionTokenCipher.java`
- 수정: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthConfiguration.java`
- 수정: `backend/src/main/resources/application.yml`
- 수정: `backend/src/test/resources/application.yml`
- 생성: 대응하는 Properties·Cipher 단위 테스트

**1. 실패 테스트 작성**

- Base64 해독 결과가 정확히 32바이트인 키만 허용한다.
- cookie 암호화 키와 같은 token 키를 거부한다.
- 설정 객체의 `toString()`과 설정 실패 예외에 키 원문이 나타나지 않는다.
- 같은 평문을 두 번 암호화하면 서로 다른 `v1.{iv}.{ciphertextAndTag}`가 생성된다.
- access/refresh 목적별 AAD가 달라 서로 바꾸어 복호화할 수 없다.
- 변조된 암호문, 버전·형식 오류를 안전한 고정 메시지 예외로 거부한다.

**2. 실패 확인**

`backend`에서 새 테스트 클래스만 지정해 실행하고 컴파일 실패 또는 기대 assertion 실패가 새 타입 부재/동작 부재 때문인지 확인한다.

**3. 최소 구현**

- prefix `integration.notion.token-encryption`, 필드 `keyBase64`를 바인딩한다.
- 환경변수 `NOTION_TOKEN_ENCRYPTION_KEY_BASE64`에는 기본값을 두지 않는다.
- AES/GCM/NoPadding, 새 12바이트 IV, 128비트 tag, URL-safe Base64 without padding을 사용한다.
- AAD에 버전과 `NotionTokenPurpose`를 포함한다.
- 암호화 설정과 Cipher를 기존 `NotionOAuthConfiguration`에서 Bean으로 조립한다.

**4. 검증과 커밋**

- 대상 테스트와 기존 Notion 설정·쿠키 codec 테스트를 실행한다.
- 커밋: `feat: [S15P11A502-64] Notion token 암호화 경계 추가`

---

## Task 2: NotionConnection JPA 모델과 저장 서비스

**파일**

- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/domain/NotionConnection.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/domain/NotionConnectionStatus.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/repository/NotionConnectionRepository.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionService.java`
- 생성: 저장 실패를 외부에 안전하게 전달할 전용 예외
- 생성: Entity·Repository·Service 단위/슬라이스 테스트

**1. 실패 테스트 작성**

- `serviceUserId`당 연결이 하나만 존재하고 최초 연결은 `ACTIVE`로 생성된다.
- 재연결은 같은 행을 갱신하며 Workspace·Bot·Owner 메타데이터와 암호문을 교체한다.
- nullable 필드와 refresh token 부재를 허용한다.
- Entity에 평문 token 필드나 평문 getter가 없고 `toString()`에 암호문도 노출하지 않는다.
- Service가 access/refresh 목적을 구분해 Cipher를 호출하고 암호문만 Entity에 전달한다.
- 암호화 또는 저장 실패 예외에 token이 포함되지 않는다.

**2. 실패 확인과 최소 구현**

- Entity에는 `id`, `serviceUserId`, Workspace 메타데이터, `botId`, `notionOwnerId`, `tokenType`, token 암호문, `duplicatedTemplateId`, 상태, 생성·수정 시각만 둔다.
- Repository는 `findByServiceUserId(Long)`를 제공한다.
- `@Transactional` Service가 신규 생성과 재연결 갱신을 한 경계에서 처리한다.

**3. 검증과 커밋**

- H2 기반 Repository 테스트와 Service 단위 테스트를 실행한다.
- 커밋: `feat: [S15P11A502-64] Notion 연결 암호화 저장 구현`

---

## Task 3: Callback 도메인 흐름과 안전한 redirect 생성

**파일**

- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionOAuthCallbackService.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionOAuthCallbackResult.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionOAuthCallbackFailureReason.java`
- 생성: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionOAuthCallbackRedirectFactory.java`
- 생성: callback 입력 오류 전용 예외
- 생성: 각 구성요소 단위 테스트

**1. 실패 테스트 작성**

- 반드시 쿠키 consume 후 state를 상수 시간 비교하고, 그 뒤 provider 오류 또는 code를 처리한다.
- 쿠키 없음·변조·만료 또는 state 불일치는 token 교환과 저장을 호출하지 않고 400 대상 예외가 된다.
- provider `error`는 state 검증 후 `ACCESS_DENIED` 실패 redirect를 반환한다.
- 정상 code는 token 교환 → 암호화 연결 저장 → 성공 redirect 순서로 처리한다.
- token 교환 실패와 저장 실패는 각각 안전한 실패 reason으로 redirect하며 원문 오류를 노출하지 않는다.
- redirect는 `frontendBaseUri + 허용된 returnPath`만 사용하며 쿼리는 `UriComponentsBuilder`로 생성한다.

**2. 실패 확인과 최소 구현**

- 성공: `?notion=connected`
- 실패: `?notion=failed&reason={ACCESS_DENIED|STATE_INVALID|TOKEN_EXCHANGE_FAILED|CONNECTION_SAVE_FAILED}`
- `MessageDigest.isEqual`과 UTF-8 byte 배열로 state를 비교한다.
- 신뢰할 returnPath가 없는 쿠키 오류는 redirect하지 않고 전용 400 예외로 유지한다.

**3. 검증과 커밋**

- Callback Service와 redirect factory 테스트를 실행한다.
- 커밋: `feat: [S15P11A502-64] Notion OAuth callback 흐름 구현`

---

## Task 4: Callback HTTP API와 정확한 보안 예외

**파일**

- 수정: `backend/src/main/java/com/sixmen/backend/integration/notion/controller/NotionOAuthController.java`
- 수정: 기존 SecurityFilterChain 설정 파일
- 수정: 기존 공통 예외 처리 클래스
- 생성: callback Controller·Security 통합 테스트

**1. 실패 테스트 작성**

- `GET /api/v1/notion/oauth/callback`은 JWT 없이 접근 가능하고 302 Location을 반환한다.
- 기존 `POST /api/v1/notion/oauth/authorize`는 계속 인증이 필요하다.
- callback 이외의 Notion API가 새로 공개되지 않는다.
- 성공과 안전한 실패 redirect 모두 Attempt 쿠키 삭제 `Set-Cookie`가 포함된다.
- 쿠키 없음·변조·만료는 400 공통 `ApiResponse`로 응답한다.
- 응답 body, Location, Set-Cookie에 token, code, Client Secret이 없다.

**2. 실패 확인과 최소 구현**

- Controller는 query parameter와 request/response만 Service에 전달하고 `ResponseEntity` 302를 구성한다.
- Security 설정은 callback의 정확한 method/path만 `permitAll`로 지정한다.
- 기존 공통 예외 봉투와 상태 코드 매핑 방식을 재사용한다.

**3. 검증과 커밋**

- Controller 및 Security 통합 테스트를 실행한다.
- 커밋: `feat: [S15P11A502-64] Notion OAuth callback API 추가`

---

## Task 5: PostgreSQL 스키마·ERD 동기화와 전체 검증

**파일**

- 수정: `backend/src/main/resources/schema.sql`
- 수정: `backend/docs/ERD.md`
- 필요 시 수정: 테스트 fixture의 필수 환경변수 설정

**1. 스키마 테스트/검증**

- `notion_connection` 테이블의 컬럼, nullable, unique 제약이 Entity와 일치하는지 확인한다.
- `service_user_id`에 unique 제약과 사용자 FK를 둔다.
- token 컬럼에는 암호문만 저장됨을 명확한 이름과 문서로 표현한다.

**2. 전체 검증**

`backend`에서 다음을 순서대로 실행한다.

```powershell
.\gradlew.bat test --console=plain --rerun-tasks
.\gradlew.bat build --console=plain
```

- 실제 PostgreSQL에 DDL을 적용하거나 실제 Notion과 통신하지 않는다.
- 테스트 개수, 성공/실패, 미검증 사항을 기록한다.

**3. 커밋과 최종 검토**

- 커밋: `docs: [S15P11A502-64] Notion 연결 저장 스키마 문서화`
- 전체 변경을 별도 최종 검토자에게 전달해 설계 일치, 보안, 테스트 누락을 확인한다.
- 지적 사항을 수정한 뒤 영향 테스트와 전체 테스트를 다시 실행한다.
