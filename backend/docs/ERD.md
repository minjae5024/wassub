# ERD 및 테이블 설명

## 개요

현재 인증 도메인에서 사용하는 테이블은 `users` 하나. 최소 스키마로 시작하고 회원가입(이슈 #11)에서 확장한다.

## 테이블

### `users`

사용자 계정. 자체 로그인 자격증명과 권한을 보관.

| 컬럼 | 타입 | 제약 | 설명 |
|---|---|---|---|
| `id` | `BIGSERIAL` | PK | 사용자 식별자. JPA `@GeneratedValue(IDENTITY)`. |
| `email` | `VARCHAR(255)` | NOT NULL, UNIQUE | 로그인 이메일. `UserRepository.findByEmail` 조회 키. |
| `password` | `VARCHAR(255)` | NOT NULL | BCrypt 해시 (strength=10). 평문 저장 금지. |
| `role` | `VARCHAR(50)` | NOT NULL, DEFAULT `'USER'` | 권한. 현재 문자열 (`USER`). enum화는 #11에서 검토. |
| `created_at` | `TIMESTAMP` | NOT NULL, DEFAULT `now()` | 생성 시각. 엔티티에선 `Instant`로 매핑. |

**DDL** (`src/main/resources/schema.sql`):

```sql
CREATE TABLE IF NOT EXISTS users (
    id              BIGSERIAL PRIMARY KEY,
    email           VARCHAR(255) NOT NULL UNIQUE,
    password        VARCHAR(255) NOT NULL,
    role            VARCHAR(50)  NOT NULL DEFAULT 'USER',
    created_at      TIMESTAMP    NOT NULL DEFAULT now()
);
```
- `ddl-auto=validate` — 엔티티와 `schema.sql`이 반드시 1:1로 일치해야 부팅 성공.
- `spring.sql.init.mode=never` — 앱이 스키마를 자동 생성하지 않는다. DB는 수동/컨테이너 init으로 생성.

## 비관계형 데이터 (Redis)

Refresh Token은 DB에 저장하지 않고 Redis에 `StringRedisTemplate`으로 보관:

| 키 | 값 |
|---|---|
| `auth:refresh:{userId}` | RT 문자열 (userId당 1개, rotation) |

- TTL은 `app.jwt.refresh-token-expiration` 설정값(기본 14일)이며 rotation 시 재설정된다.
- Redis 연결 실패 또는 타임아웃은 API에서 503 Service Unavailable로 처리한다.

## 향후 확장 (이슈 #11 회원가입)

- `updated_at` 컬럼 추가.
- `role` enum化 (`USER`, `ADMIN` 등).
- 소셜 계정 연동 테이블 (OAuth2 provider별 외부 ID).
- 사용자 프로필 컬럼 (닉네임, 아바타 등).
