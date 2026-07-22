# Backend 실행 RUNBOOK

이 문서는 로컬 개발 환경에서 PostgreSQL·Redis를 Docker Compose로 실행한 뒤 Spring Boot 백엔드를 기동하는 절차를 설명한다.

## 1. 사전 요구사항

- Git
- Java 21
- Docker Desktop
- Docker Compose v2

Java와 Docker가 정상 설치되어 있는지 확인한다.

```powershell
java -version
docker --version
docker compose version
```

## 2. 환경 변수 파일 생성

회원가입·CORS·로컬 DB 실행에는 다음 환경변수를 사용한다.

```env
POSTGRES_DB=ssafydb
POSTGRES_USER=ssafy
POSTGRES_PASSWORD=dev_password123!
POSTGRES_PORT=5432
REDIS_PORT=6379
CORS_ALLOWED_ORIGINS=http://localhost:3000,http://127.0.0.1:3000
```

프로젝트 루트에서 `.example.env`를 복사해 `.env`를 만든다.

```powershell
Copy-Item .example.env .env
```

`.env`는 개인 환경 설정과 비밀값을 포함하므로 커밋하지 않는다. 로컬 개발에서는 기본 PostgreSQL 설정을 사용할 수 있으며, 실제 외부 연동을 사용할 때 GitLab·Jira·Notion OAuth 값을 입력한다.

## 3. PostgreSQL과 Redis 실행

새 PostgreSQL 볼륨을 처음 생성하면 다음 SQL이 자동 실행된다.

1. `db/init/01-schema.sql`: `users` 테이블 생성
2. `db/init/02-test-user.sql`: `test@example.com` 테스트 계정 삽입

테스트 계정 비밀번호는 `Test1234!`이며 DB에는 BCrypt 해시만 저장된다. 기존 volume에서는 init SQL이 재실행되지 않는다.

```powershell
docker compose --env-file .env -f compose.yml up -d
```

실행 상태를 확인한다.

```powershell
docker compose -f compose.yml ps
```

정상 상태 확인:

- PostgreSQL: `healthy`
- Redis: `healthy`

컨테이너 로그 확인:

```powershell
docker compose -f compose.yml logs -f postgres
docker compose -f compose.yml logs -f redis
```

## 4. Spring Boot 실행

Gradle Wrapper를 사용해 실행한다.

```powershell
.\gradlew.bat bootRun
```

또는 테스트를 먼저 실행한다.

```powershell
.\gradlew.bat test
.\gradlew.bat bootRun
```

기본 서버 주소:

```text
http://localhost:8080
```

Spring Boot는 `application.yml`의 다음 설정을 통해 프로젝트 루트의 `.env`를 읽는다.

```yaml
spring:
  config:
    import: "optional:file:.env[.properties]"
```

## 5. 실행 확인

Actuator health endpoint를 사용해 애플리케이션 상태를 확인한다.

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

현재 Actuator 의존성이 추가되기 전이라 endpoint가 제공되지 않을 수 있다. 이 경우 Spring Boot 실행 로그에 애플리케이션이 정상적으로 시작되었는지 확인한다.

Redis 연결 확인:

```powershell
docker exec sixmen-redis redis-cli ping
```

정상 결과:

```text
PONG
```

PostgreSQL 연결 확인:

```powershell
docker exec sixmen-postgres pg_isready -U ssafy -d ssafydb
```

정상 결과에는 `accepting connections`가 포함된다.

## 6. 종료 및 데이터 초기화

컨테이너만 종료한다. named volume의 데이터는 유지된다.

```powershell
docker compose -f compose.yml down
```

컨테이너와 데이터를 모두 삭제해야 할 때만 다음 명령을 사용한다.

```powershell
docker compose -f compose.yml down -v
```

`down -v`는 로컬 PostgreSQL과 Redis 데이터를 삭제하므로 주의한다.

## 7. 주요 장애 대응

### 포트 충돌

5432 또는 6379 포트를 이미 다른 프로그램이 사용 중이면 `.env`에서 포트를 변경한다.

```env
POSTGRES_PORT=15432
REDIS_PORT=16379
```

Spring Boot가 Docker가 아닌 호스트에서 실행되는 경우 `REDIS_HOST=localhost`를 유지한다.

### PostgreSQL 또는 Redis가 unhealthy인 경우

```powershell
docker compose -f compose.yml ps
docker compose -f compose.yml logs postgres
docker compose -f compose.yml logs redis
```

`.env`의 계정·비밀번호·포트가 변경된 뒤 기존 volume을 사용하고 있다면, 초기화가 필요한 로컬 환경에서만 다음 명령을 실행한다.

```powershell
docker compose -f compose.yml down -v
docker compose --env-file .env -f compose.yml up -d
```

### Spring Boot가 환경 변수를 읽지 못하는 경우

- 명령을 프로젝트 루트에서 실행했는지 확인한다.
- 파일명이 정확히 `.env`인지 확인한다.
- `.env`가 `.example.env`와 동일한 properties 형식인지 확인한다.
- YAML의 `spring.config.import` 설정을 확인한다.

### 애플리케이션이 시작되지 않는 경우

```powershell
.\gradlew.bat clean test
```

이후 Gradle 오류와 Spring Boot 시작 로그를 확인한다. 외부 OAuth provider 설정이 아직 없는 경우 OAuth 기능을 호출하지 않는 기본 애플리케이션 기동부터 확인한다.

## 8. 기본 개발 순서

회원가입 API 확인:

```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:8080/auth/signup -ContentType 'application/json' -Body '{"name":"New User","email":"new@example.com","password":"Test1234!","passwordConfirm":"Test1234!","terms":true}'
```

```text
1. Docker Desktop 실행
2. .env 생성 및 값 확인
3. docker compose up -d
4. PostgreSQL·Redis health 확인
5. gradlew test
6. gradlew bootRun
7. 기능 개발 및 API 테스트
8. 작업 종료 후 docker compose down
```
