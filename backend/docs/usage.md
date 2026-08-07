# 실행 방법

> 로컬 개발 환경에서 PostgreSQL·Redis를 Docker Compose로 띄우고 Spring Boot를 기동하는 절차.
> 명령은 `backend/` 디렉터리에서 실행한다.

## 1. 사전 요구사항

- Git
- Java 21 (JDK)
- Docker Desktop / Docker Compose v2

```bash
java -version
docker compose version
```

## 2. 환경 변수

`.example.env`를 복사해 `.env`를 만든다.

```bash
cp .example.env .env
```

`.env`는 커밋하지 않는다. 로컬 개발은 기본값으로 동작하며, 외부 도구 연동을 사용할 때
GitLab·Jira·Notion OAuth 값과 암호화 키를 채운다.

각 변수의 의미는 `.example.env`의 주석을 참고한다.
설정값을 `.env`와 `application.yml` 중 어디에 둘지는
[`conventions/environment.md`](conventions/environment.md) 참조.

## 3. PostgreSQL·Redis 실행

```bash
docker compose --env-file .env -f compose.yml up -d
```

상태 확인 — PostgreSQL과 Redis가 모두 `healthy`여야 한다.

```bash
docker compose -f compose.yml ps
```

> **새 PostgreSQL 볼륨을 처음 생성할 때만** init SQL이 순서대로 실행된다.
> 1. `db/init/01-schema.sql` — 모든 현재 애플리케이션 테이블과 인덱스 생성
> 2. `db/init/02-test-user.sql` — `test@example.com` 테스트 계정 삽입 (BCrypt 해시만 저장)
>
> **기존 볼륨에서는 재실행되지 않는다.** 스키마를 바꿨다면 볼륨을 삭제해야 반영된다 (아래 6번).

## 4. 애플리케이션 실행

```bash
./gradlew test
./gradlew bootRun
```

기본 주소는 `http://localhost:8080`, Swagger UI는 `http://localhost:8080/swagger-ui.html`.

## 5. 실행 확인

```bash
docker exec sixmen-redis redis-cli ping
```

```bash
docker exec sixmen-postgres pg_isready -U ssafy -d ssafydb
```

Redis는 `PONG`, PostgreSQL은 `accepting connections`가 나와야 한다.
애플리케이션 자체는 Spring Boot 시작 로그로 확인한다 (Actuator 의존성 미추가 —
[`decisions-later.md`](decisions-later.md)).

## 6. 종료 및 초기화

컨테이너만 종료한다. 데이터는 유지된다.

```bash
docker compose -f compose.yml down
```

**데이터까지 삭제**한다. 로컬 PostgreSQL·Redis 데이터가 사라지므로 주의한다.
스키마 변경을 반영하거나 `.env`의 DB 계정·포트를 바꾼 뒤 필요하다.

```bash
docker compose -f compose.yml down -v
```

## 7. 자주 겪는 문제

### 포트 충돌

5432 또는 6379가 사용 중이면 `.env`에서 포트를 바꾼다. Spring Boot를 호스트에서 실행하는 경우
`REDIS_HOST=localhost`를 유지한다.

```env
POSTGRES_PORT=15432
REDIS_PORT=16379
```

### 환경 변수를 읽지 못하는 경우

- 명령을 `backend/`에서 실행했는지 확인
- 파일명이 정확히 `.env`인지 확인
- `.env`가 `.example.env`와 동일한 properties 형식인지 확인

### PostgreSQL·Redis가 unhealthy인 경우

로그를 먼저 확인한다. `.env`의 계정·비밀번호·포트를 바꾼 뒤 기존 볼륨을 쓰고 있으면
볼륨 삭제가 필요하다 (6번).

```bash
docker compose -f compose.yml logs postgres
docker compose -f compose.yml logs redis
```
