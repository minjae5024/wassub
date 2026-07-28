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
└── docs/
    ├── README.md
    ├── project-overview.md
    ├── project-context.md
    ├── git-strategy.md
    ├── commit-convention.md
    ├── pull-request.md
    ├── code-conventions.md
    ├── documentation.md
    └── adr/
```

## 실행 방법

### 사전 줄비

- Java 21 (JDK)
- Redis (`REDIS_HOST`, `REDIS_PORT`로 지정 가능, 기본 `localhost:6379`)

### 환경 변수

`application.yml`은 `.env` 파일을 직접 읽지 않는다. IDE나 셸에서 `.env`의 값을 **환경 변수로 등록**한 뒤 실행한다.

| 변수 | 기본값 | 설명 |
| --- | --- | --- |
| `APP_NAME` | `backend` | 애플리케이션 이름 |
| `SERVER_PORT` | `8080` | 서버 포트 |
| `REDIS_HOST` | `localhost` | Redis 호스트 |
| `REDIS_PORT` | `6379` | Redis 포트 |
| `LOG_LEVEL` | `INFO` | `com.sixmen.backend` 패키지 로그 레벨 |

> 외부 도구 토큰, OAuth Secret, JWT Secret 등 민감정보는 저장소에 커밋하지 않고 환경 변수 또는 Secret 저장소로만 주입한다.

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

전체 문서는 [`docs/`](docs/) 디렉터리에서 관리한다. 문서 구조와 작성 규칙은 [`docs/documentation.md`](docs/documentation.md)를 참고한다.
