# 백엔드 코드 컨벤션

> 코드를 **어떻게** 짜는지에 대한 규칙.
> **어디에** 넣는지(패키지/계층 구조)는 [`../architecture/overview.md`](../architecture/overview.md) 참조.

---

## 1. DTO & Record 설계 컨벤션

### 기본 원칙
- **Entity 직접 반환 금지**: Controller 응답에 Entity를 반환하지 않고, API 요청/응답에는 항상 DTO만 사용.
- **DTO 역할 분리**: 요청(Request)과 응답(Response) DTO 분리 및 역할이 드러나도록 명명 (예: `UserCreateRequest`, `UserResponse`).

### Class vs Record 선택 기준
- **Record 우선**: 변경이 필요 없는 불변 객체, 단순 요청/응답 DTO, 단순 조회 조건 DTO.
- **Class 사용**: 생성 후 상태 변경이 필요하거나 외부 라이브러리 연동 등 세부 설정이 필수적인 경우.

### 역직렬화되는 record에 원시 타입 금지
- **JSON에서 읽어들이는 record의 숫자·boolean은 박싱 타입(`Boolean`/`Integer`/`Long`)으로 받는다.**
  요청 본문(`@RequestBody`)과 외부 API 응답 매핑 모두 해당한다.
- **이유**: 본문 변환기가 Jackson 3(`tools.jackson`)이고, **record의 원시 타입에 값이 없으면 예외를
  던진다** (Jackson 2는 `0`/`false`로 채웠다). 필드를 생략한 요청은 `@Valid` 검증에 닿기도 전에
  `HttpMessageNotReadableException`으로 막혀 원인을 알 수 없는 400이 되고, 외부 API 응답은 조회가
  500이 된다. 둘 다 실측으로 확인했다.
- **생략을 기본값으로 다루려면 판정 메서드를 둔다** — 접근자는 재정의할 수 없으므로
  `Boolean.TRUE.equals(all)`처럼 감싼 메서드를 만들고 호출부가 그것을 쓴다. 원시 타입이 아닌 값을
  삼항 조건에 그대로 넣으면 `null` 언박싱으로 NPE가 된다.
- 예: `JenkinsJobInjectRequest.targetsAll()`, `JenkinsBuild.inProgress()`.

### 데이터 변환 (Data Mapping) 규칙
- **Request DTO → Entity**: 생성 요청 DTO 내 인스턴스 메서드로 `toEntity()` 작성.
- **Entity → Response DTO**: Response DTO 내 정적 팩토리 메서드로 `from()` 작성.
- **수정 요청 DTO**: DTO에서 변환하지 않고 Service 레이어에서 Entity 도메인 메서드로 상태 변경.
- **복잡한 변환**: 변환 로직이 복잡하거나 여러 DTO에서 재사용되는 경우 별도 Mapper 클래스(예: `UserMapper`)로 분리.
- `toDto`, `convert`, `map` 등 모호한 메서드명 사용 금지.

---

## 2. Entity & JPA 컨벤션

- **기본 생성자 제한**: `@NoArgsConstructor(access = AccessLevel.PROTECTED)` 적용.
- **상태 변경 캡슐화**: `@Setter` 사용 금지, `changeXxx()` 등 도메인 메서드로 제한.
- **지연 로딩**: 연관관계 기본 `FetchType.LAZY` 적용 (N+1 문제 방지를 위해 `fetch join` 또는 `@EntityGraph` 활용).
- **트랜잭션 관리**: Service 클래스 상단 `@Transactional(readOnly = true)` 기본 선언, CUD 메서드에만 `@Transactional` 개별 지정.

---

## 3. Lombok 및 Java 코드 스타일

- **금지**: `@Data`, 무분별한 `@Setter`
- **DI**: `@RequiredArgsConstructor` (생성자 주입)
- **조회**: `@Getter`
- **`@NoArgsConstructor`**: JPA Entity/프레임워크 필요 시 `access = AccessLevel.PROTECTED`로 제한적 사용
- **`@Builder`**: 생성 인자/선택 옵션이 많은 경우에만 제한적 사용 (기본은 생성자 사용)

---

## 4. 검증 및 예외 처리

- **검증 분리**: DTO 형식 검증(`@Valid` + Bean Validation)과 Service 비즈니스 검증(권한, 중복, 존재 여부 등) 분리.
- **Controller 내 try-catch 금지**: 전역 예외 처리 체계를 활용한다.
- **전역 예외 처리 체계**: 프로젝트 내 공통 예외 핸들러 및 세부 예외 클래스는 `com.sixmen.backend.global.exception` (`GlobalExceptionHandler` 등) 패키지를 참조한다.
- **정보 보안**: 외부 응답에 stack trace나 내부 구현 정보 노출 금지 (서버 로그에만 기록).
- **응답 체계**: HTTP 상태 코드 + `message` 기반으로 에러를 식별한다. 별도의 업무 오류 코드(`AUTH_001` 등) 필드는 두지 않는다.

---

## 5. 로깅 (Logging)

- **로거 사용**: `@Slf4j` 사용 (`System.out.println` 금지).
- **예외 로깅**: 예외 발생 시 원인 예외(Throwable) 객체를 마지막 인자로 전달.
  ```java
  log.error("Failed to process user request: {}", userId, e);
  ```
- **민감정보 보호**: 토큰, 비밀번호, Secret, SSH 키 등 민감정보 로깅 금지.

---

## 6. 응답 구조 (Response Structure)

- **성공 응답**: `success`, `status`, `message`, `data`, `timestamp` 사용.
- **실패 응답**: `success`, `status`, `message`, `errors`, `path`, `timestamp` 사용.
- **페이징 응답**: `content`, `page`, `size`, `totalElements`, `totalPages`, `hasNext` 사용.
- **공통 응답 구현 참조**: 공통 응답 객체 및 포맷은 `com.sixmen.backend.global.response` (`ApiResponse`, `ErrorResponse` 등) 패키지를 참조한다.

---

## 7. 인증과 외부 연동

- 서비스 인증은 JWT 기반으로 처리한다. API 인가 판단은 JWT(AT)를 기준으로 한다.
- Refresh Token(RT)은 Redis에 `auth:refresh:{userId}` 키로 보관한다 (TTL 14일, rotation).
- OAuth2 callback의 임시 상태(`state`, authorization request)는 Spring Security 세션(`IF_REQUIRED`)으로 유지한다. Redis 기반 state 저장소는 후속 이슈에서 도입한다 ([ADR-0001](../adr/0001-authentication-and-oauth-state.md) 1단계).



## 8. 비밀번호와 테스트 계정

- 평문 비밀번호와 BCrypt 해시를 문서 본문이나 로그에 함께 기록하지 않는다.
- 테스트 계정 정보는 로컬 전용임을 표시하고 운영 계정과 혼동하지 않도록 한다.
- 해시 문자열을 직접 비교하지 않고 `PasswordEncoder.matches(rawPassword, encodedPassword)`로 검증한다.
- BCrypt cost factor를 변경하면 `PasswordEncoderConfig`와 테스트 계정 seed 해시를 함께 검토한다.

---

## 9. 테스트 컨벤션

- **메서드명**: 영어 (`method_scenario_expected`)
- **`@DisplayName`**: 한글 "주제_상황_기대" 문장 (예: `@DisplayName("로그인 성공 시 AT/RT를 발급하고 Redis에 RT를 저장한다")`)
- **원칙**: 1 테스트 1 시나리오 검증
- **그룹화**: 필요시 `@Nested` 사용 (단순한 경우 생략)
