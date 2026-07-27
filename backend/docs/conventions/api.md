# API 작성 규칙

> 새 엔드포인트를 만들 때 지키는 규약.
> **개별 엔드포인트 명세는 여기에 쓰지 않는다** — Swagger(`springdoc-openapi`)가 단일 진실
> 응답 객체(`ApiResponse` / `ErrorResponse`) 사용 규칙은
> [`code.md`](code.md) §6 참조.

## 경로 규칙

- 모든 백엔드 API는 **`/api/`로 시작한다.**
- **URL에 버전 세그먼트를 두지 않는다.** `/api/v1/...`, `/api/v2/...` 형태를 만들지 않는다.
- 도메인 단위로 묶는다: `/api/{도메인}/{동작 또는 리소스}`

## 예외 경로

`/api/` 접두사를 쓰지 않는 경로는 프레임워크·운영 도구가 정한 것뿐이다.

| 경로 | 소유 |
|---|---|
| `/actuator/**` | Spring Boot Actuator |
| `/swagger-ui/**`, `/v3/api-docs/**` | springdoc-openapi |
| `/oauth2/authorization/**`, `/login/oauth2/code/**` | Spring Security OAuth2 Client |

새 엔드포인트를 이 목록에 추가하지 않는다.

## 에러 식별

- **HTTP 상태 코드 + `message`로 식별한다.** 별도 비즈니스 `code` 필드(`AUTH_001` 등)를 두지 않는다.
- 필드 검증 실패 시 `errors` 배열에 `{ field, rejectedValue, reason }`를 담는다.
- 상태 코드 사용 기준:

| status | 사용 상황 |
|---|---|
| 400 | 입력값 검증 실패 (`@Valid`) |
| 401 | 인증 실패 — 자격 증명 불일치, 토큰 무효/만료 |
| 403 | 인가 실패 |
| 409 | 중복 (예: 이메일 중복) |
| 502 | 외부 도구 연동 실패 |
| 503 | 인프라 일시 장애 (Redis 연결 실패·타임아웃) — 애플리케이션 버그(500)와 구분 |

- 사용자 존재 여부가 누출되지 않도록, 미존재 계정과 비밀번호 불일치는 **동일한 401**로 응답한다.
- 외부 응답에 stack trace나 내부 구현 정보를 노출하지 않는다.

## 인증

- 보호 엔드포인트는 `Authorization: Bearer <accessToken>` 헤더를 요구한다.
- 공개 엔드포인트는 `SecurityConfig`에서 경로를 **개별 명시**한다 (와일드카드로 열지 않는다).
- 외부 도구의 access/refresh token은 **응답 DTO에 포함하지 않는다.**


