# 백엔드 코드 컨벤션

## DTO와 Entity

- Controller는 Entity를 직접 반환하지 않는다.
- 요청 DTO와 응답 DTO를 분리한다.
- DTO 이름은 역할과 행위를 드러내도록 작성한다. 예: `ProjectCreateRequest`, `IssueResponse`.
- 단순하고 변경되지 않는 요청·응답 DTO는 Java `record`를 우선한다.
- 생성 시 변환은 Request DTO의 `toEntity()`를 사용한다.
- Entity에서 응답 DTO로 변환할 때는 Response DTO의 `from()`을 사용한다.
- 수정 DTO는 DTO 내부에서 Entity를 변경하지 않고 Service가 도메인 메서드로 상태를 변경한다.
- 복잡한 변환 로직이 여러 곳에서 재사용되면 별도 Mapper 컴포넌트로 분리한다.

## Lombok

- `@Data`, 무분별한 `@Setter`는 사용하지 않는다.
- 의존성 주입은 `@RequiredArgsConstructor`를 사용한다.
- 조회용 접근자는 `@Getter`를 사용한다.
- Entity의 상태 변경은 `changeXxx()` 같은 도메인 메서드로 제한한다.
- `@Builder`는 생성 인자가 많거나 선택 값이 많은 경우에만 사용한다.

## 검증과 예외

- 형식 검증은 DTO에서 `@Valid`와 Bean Validation으로 처리한다.
- 권한, 중복, 존재 여부 등 업무 규칙은 Service에서 검증한다.
- Controller의 직접적인 `try-catch`는 지양하고 `@RestControllerAdvice`에서 공통 처리한다.
- HTTP 상태 코드와 `message`로 오류를 식별한다. 별도의 업무 오류 코드(`AUTH_001` 등) 필드는 두지 않는다.
- 외부 응답에는 stack trace나 내부 구현 정보를 포함하지 않는다.

## 응답과 로깅

- 성공 응답은 `success`, `status`, `message`, `data`, `timestamp`를 사용한다.
- 실패 응답은 `success`, `status`, `message`, `errors`, `path`, `timestamp`를 사용한다.
- 페이징은 `content`, `page`, `size`, `totalElements`, `totalPages`, `hasNext`를 사용한다.
- `System.out.println` 대신 `@Slf4j`를 사용한다.
- 예외 로그는 원인 예외를 마지막 인자로 전달한다.
- 토큰, 비밀번호, 웹훅 Secret, SSH 키와 같은 민감정보는 로그에 남기지 않는다.

## 인증과 외부 연동

- 서비스 인증은 JWT 기반으로 처리한다. API 인가 판단은 JWT(AT)를 기준으로 한다.
- Refresh Token(RT)은 Redis에 `auth:refresh:{userId}` 키로 보관한다 (TTL 14일, rotation).
- OAuth2 callback의 임시 상태(`state`, authorization request)는 Spring Security 세션(`IF_REQUIRED`)으로 유지한다. Redis 기반 state 저장소는 후속 이슈에서 도입한다 ([ADR-0001](adr/0001-authentication-and-oauth-state.md) 1단계).
- OAuth access token과 refresh token은 외부 응답 DTO에 포함하지 않는다.
- 외부 API 호출은 provider별 Adapter/Client 경계 안에서 수행하고 Controller에서 직접 호출하지 않는다.

## 테스트

- 테스트 메서드명은 영어(`method_scenario_expected`)로 작성하고, `@DisplayName`으로 한글 설명을 제공한다.
- `@DisplayName`은 "주제_상황_기대" 형태의 자연스러운 문장으로 작성한다. 예: `@DisplayName("로그인 성공 시 AT/RT를 발급하고 Redis에 RT를 저장한다")`.
- 하나의 테스트는 하나의 행동(시나리오)만 검증한다.
- 관련 테스트가 많아지면 `@Nested` 클래스로 시나리오별 그룹화를 고려한다 (단순한 경우 생략)

