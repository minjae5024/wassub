# Sixmen Backend

SSAFY 통합 워크스페이스 백엔드. GitLab·Jira·Mattermost·Jenkins·Notion의 데이터를 통합해 프로젝트의 현재 상태를 대시보드로 제공하고, 상세 작업은 원본 도구의 딥링크로 연결한다.

자세한 배경과 기능은 [`docs/project-overview.md`](docs/project-overview.md)를 참고한다.

## 기술 스택

| 영역 | 기술 |
| --- | --- |
| 언어 | Java 21 |
| 프레임워크 | Spring Boot 4.1 (Spring MVC) |
| 빌드 | Gradle Wrapper |
| 보안 | Spring Security, OAuth2 Client |
| 세션/상태 | Spring Data Redis |
| API 문서 | springdoc OpenAPI |
| 품질 | Bean Validation, Lombok |

## 프로젝트 구조

```
backend/
├── build.gradle
├── settings.gradle
├── gradlew
├── src/
│   ├── main/
│   │   ├── java/com/sixmen/backend/
│   │   └── resources/
│   │       └── application.yml
│   └── test/
├── AGENTS.md
└── docs/
    ├── README.md
    ├── project-overview.md
    ├── usage.md
    ├── decisions-later.md
    ├── ERD.md
    ├── architecture/
    │   └── overview.md
    ├── conventions/
    │   ├── code.md
    │   ├── api.md
    │   ├── git.md
    │   ├── environment.md
    │   └── documentation.md
    ├── templates/
    └── adr/
```

## 실행 방법

전체 절차(Docker Compose, 초기화, 장애 대응)는 [`docs/usage.md`](docs/usage.md) 참조.
환경변수는 `.example.env`의 주석을 참고한다.

### 사전 준비

- Java 21 (JDK)
- Docker Desktop / Docker Compose v2 (PostgreSQL·Redis)

```bash
cp .example.env .env
docker compose --env-file .env -f compose.yml up -d
```

### 빌드 및 실행

```bash
# Unix/macOS
./gradlew build

# Windows
gradlew.bat build
```

```bash
# 테스트
./gradlew test

# 애플리케이션 실행
./gradlew bootRun
```

실행 후 OpenAPI UI는 `http://localhost:8080/swagger-ui.html`에서 확인한다.

## 문서

전체 문서는 [`docs/`](docs/) 디렉터리에서 관리한다. 문서 인덱스는 [`docs/README.md`](docs/README.md),
문서 작성 규칙은 [`docs/conventions/documentation.md`](docs/conventions/documentation.md)를 참고한다.

AI 코딩 진입점은 [`AGENTS.md`](AGENTS.md)다.
