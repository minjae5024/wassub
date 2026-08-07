# Jenkins 빌드 에러 AI 분석 연동 가이드 (Spring ↔ FastAPI)

이 문서는 Jenkins 빌드 에러 발생 시 Spring 백엔드가 FastAPI AI 서비스에 분석을 위탁하고, 결과를 콜백(Callback)으로 받는 연동 명세서다.

> **MR 리뷰와의 관계**: 본 문서는 Jenkins 빌드 에러 분석(`jobType: JENKINS_FAILURE_ANALYSIS`)만 다룬다. MR 코드 리뷰(`jobType: MR_REVIEW`)의 흐름은 `docs/review/README.md` 참조. 두 작업은 접수 API(`POST /internal/ai/jobs`)와 DB(`ai_review_jobs`)·DTO를 공유하지만, **콜백 엔드포인트와 후처리는 분리**된다 (§3·§5 참조).

---

## 1. 내부 API 키 인증 구조 (Security & Headers)

Spring과 FastAPI 간 내부 통신은 방향별로 지정된 2개의 내부 API 키를 헤더에 실어 인증합니다.

> ⚠️ **헤더명은 양방향 모두 `X-Internal-Api-Key` 하나다.** 방향을 가르는 것은 헤더 이름이 아니라
> **실리는 키 값**이다. `X-Internal-Ai-Api-Key`라는 헤더는 코드에 존재하지 않는다 — 그 이름으로
> 보내거나 검증하면 401이 된다.

```
[ Spring Backend ]                                   [ FastAPI AI Service ]
  (발신) INTERNAL_API_KEY     ─── X-Internal-Api-Key ───►  (검증) INTERNAL_API_KEY
  (검증) INTERNAL_AI_API_KEY  ◄── X-Internal-Api-Key ────  (발신) INTERNAL_AI_API_KEY
```

| 통신 방향 | HTTP 헤더명 | 실리는 키(환경변수) | 검증 주체 |
| :--- | :--- | :--- | :--- |
| **Spring ➔ FastAPI** | **`X-Internal-Api-Key`** | `INTERNAL_API_KEY` | FastAPI `core/security.py` `verify_internal_api_key` |
| **FastAPI ➔ Spring** | **`X-Internal-Api-Key`** | `INTERNAL_AI_API_KEY` | Spring `global/security/InternalApiKeyFilter` |

실제 호출 지점(2026-08-05 코드 확인):

* Spring 발신: `ai/review/client/AiReviewJobClient` → `.header("X-Internal-Api-Key", properties.getOutboundApiKey())`
* FastAPI 발신: `jobs/spring_client.py` `_headers()` → `{"X-Internal-Api-Key": job_settings.internal_ai_api_key}`

> Spring 수신측 프로퍼티 이름이 `app.internal-api-key`지만 값은 `INTERNAL_AI_API_KEY`다
> (`application.yml`: `internal-api-key: ${INTERNAL_AI_API_KEY:}`). 이름만 보고 Spring→FastAPI용으로
>오해하지 말 것.

---

## 2. 작업 접수 (Spring ➔ FastAPI)

Spring 백엔드가 Jenkins 빌드 실패 정보를 담아 FastAPI로 비동기 분석 작업을 요청합니다.

* **HTTP Method & Path:** `POST /internal/ai/jobs`
* **Base URL:** Spring의 `INTEGRATION_AI_BASE_URL` 환경변수를 그대로 쓴다(직접 하드코딩하지 말 것).
  * 로컬 개발: `http://localhost:8000`
  * 도커/EC2(DEV, 현재 운영값): `https://wassub.example.com:8000` — 내부 통신이지만 blue/green으로
    컨테이너 이름이 바뀌므로 nginx를 경유한다. nginx가 `/internal/ai/`를 `dev_ai` upstream으로 보낸다.

### Request Headers
```http
Content-Type: application/json
X-Internal-Api-Key: <backend/.env의 INTERNAL_API_KEY 값>
```

### Request Body (JSON)
```json
{
  "jobId": "job-jk-123-abc456",
  "jobType": "JENKINS_FAILURE_ANALYSIS",
  "workspaceId": 2,
  "target": {
    "jobName": "be-ci",
    "buildNumber": 123,
    "logSnippet": "ERROR: [backend] Test com.sixmen.UserServiceTest.findUser_failed FAILED\njava.lang.NullPointerException: Cannot invoke getUser() because user is null\n\tat com.sixmen.UserService.java:42",
    "buildUrl": "https://jenkins.wassub.example.com/job/be-ci/123/",
    "gitCommit": "a1b2c3d4",
    "gitBranch": "feature/ai-review",
    "triggerUser": "hong_gildong"
  }
}
```

#### `target` 내부 필드 상세 설명
* **`jobName`** (`string`, **필수**): 젠킨스 파이프라인/잡 이름 (예: `"be-ci"`)
* **`buildNumber`** (`integer`, **필수**): 젠킨스 빌드 번호 (예: `123`)
* **`logSnippet`** (`string`, **필수**): **실패한 빌드 콘솔 로그 및 예외 스택트레이스 전문**
* **`buildUrl`** (`string`, 선택): 젠킨스 빌드 상세 결과 페이지 URL
* **`gitCommit`** (`string`, 선택): 빌드 대상 Git 커밋 해시 (앞 8자리)
* **`gitBranch`** (`string`, 선택): 빌드 대상 브랜치 이름
* **`triggerUser`** (`string`, 선택): 빌드를 유발한 사용자 이름

### Response (즉시 202 Accepted 반환)
* **HTTP Status:** `202 Accepted`
```json
{
  "jobId": "job-jk-123-abc456"
}
```

---

## 3.[2단계] 결과 콜백 수신 (FastAPI ➔ Spring)

FastAPI의 백그라운드 워커가 AI 모델(`pr_agent/settings/ssafy_settings.toml`의 `config.model`, OpenRouter 경유)로 로그 분석을 완료하면, 결과를 Spring 백엔드의 콜백 라우트로 전송합니다.

> **콜백 경로 분리**: Jenkins 분석 콜백은 MR 리뷰 콜백(`POST /internal/ai-review/callbacks`)과 **별도 엔드포인트**로 분리한다.

* **HTTP Method & Path:** `POST /internal/jenkins-analysis/callbacks`
* **Base URL:** FastAPI의 `BACKEND_BASE_URL` 환경변수를 그대로 쓴다(`jobs/config.py` `spring_base_url`).
  * 로컬 개발: `http://localhost:8080`
  * 도커/EC2(DEV, 현재 운영값): `https://wassub.example.com:8000` — nginx가
    `/internal/jenkins-analysis/`를 `dev_backend` upstream으로 보낸다(nginx 규칙 이미 존재, 수정 불필요).
* **수신 Controller (Spring)**: `integration/jenkins/internal/controller/JenkinsAnalysisInternalController` (MR 리뷰용 `AiReviewInternalController`와 분리)

### Request Headers (FastAPI가 보냄)
```http
Content-Type: application/json
X-Internal-Api-Key: <backend/.env의 INTERNAL_AI_API_KEY 값>
```

> 헤더명은 접수 요청과 동일한 `X-Internal-Api-Key`이고, **값만** `INTERNAL_AI_API_KEY`로 바뀐다 (§1 참조).

### Request Body (JSON)
```json
{
  "jobId": "job-jk-123-abc456",
  "jobType": "JENKINS_FAILURE_ANALYSIS",
  "target": {
    "jobName": "be-ci",
    "buildNumber": 123,
    "logSnippet": "..."
  },
  "status": "DONE",
  "skipReason": null,
  "errorCode": null,
  "result": {
    "markdown": "## 🚨 Jenkins 빌드 실패 원인 분석\n\n**요약**: UserServiceTest 유닛 테스트 수행 중 NullPointerException 발생\n\n**발생 위치**: `com/sixmen/UserService.java:L42`...\n",
    "data": {
      "summary": "UserServiceTest 유닛 테스트 수행 중 NullPointerException 발생",
      "failing_file": "com/sixmen/UserService.java:L42",
      "root_cause": "findUser() 메소드에서 DB 조회 결과가 null일 때 예외 처리 없이 객체 접근 시도",
      "suggested_fix": "userRepository.findById(id).orElseThrow(() -> new UserNotFoundException(id));"
    }
  }
}
```

#### `result` 내부 구조 파악
* **`result.markdown`**: Mattermost 알림이나 GitLab 코멘트에 그대로 렌더링 가능한 **완성형 마크다운 서식 문구**
* **`result.data`**: 구조화된 JSON 데이터
  * `summary`: 한 줄 에러 요약
  * `failing_file`: 에러 발생 파일명 및 라인 번호 (없으면 `null`)
  * `root_cause`: 근본 원인 분석 텍스트
  * `suggested_fix`: 코드 수정안 및 조치 가이드

---

## 4. Spring 수신 측 (도메인 분리 원칙)

Spring은 `jobType`별로 **controller를 분리**한다. 인증(`X-Internal-Api-Key`)과 DTO(`AiReviewCallbackRequest`)는 공유하지만, 후처리 로직은 각 controller가 독자적으로 갖는다.

| 도메인 | Controller | 경로 | 후처리 |
| :--- | :--- | :--- | :--- |
| **MR 리뷰** | `ai/review/controller/AiReviewInternalController` | `POST /internal/ai-review/callbacks` | GitLab note 작성 + `ai.review.completed` SSE |
| **Jenkins 분석** | `integration/jenkins/internal/controller/JenkinsAnalysisInternalController` | `POST /internal/jenkins-analysis/callbacks` | (프론트 알림/Mattermost — **Jenkins 담당자 결정**) |

### 공유 자원 (job_type 무관)
* **DTO**: `AiReviewCallbackRequest` (`jobType`, `target`, `status`, `result` 필드로 범용)
* **DB**: `ai_review_jobs` 테이블 + `AiReviewCallbackService.saveResult` / `isSettled`
* **인증**: `InternalApiKeyFilter` 가 `X-Internal-Api-Key`(값은 `INTERNAL_AI_API_KEY`)로 양쪽 경로 모두 검증 — ✅ path 패턴 추가 완료

### 신규 controller 뼈대 (구현은 Jenkins 담당자)
```java
// integration/jenkins/internal/controller/JenkinsAnalysisInternalController.java
@RestController
@RequestMapping("/internal/jenkins-analysis")
@RequiredArgsConstructor
public class JenkinsAnalysisInternalController {

    private final AiReviewCallbackService callbackService;   // 공유
    private final JenkinsAnalysisPostProcessor postProcessor; // 신규 — 후처리는 담당자 구현

    @PostMapping("/callbacks")
    public ResponseEntity<Void> callback(@Valid @RequestBody AiReviewCallbackRequest request) {
        if (callbackService.isSettled(request.jobId())) {
            return ResponseEntity.ok().build();
        }
        AiReviewJob job = callbackService.saveResult(request);
        if (job.getStatus() != AiReviewJobStatus.RESULT_RECEIVED) {
            return ResponseEntity.ok().build();
        }
        postProcessor.handle(job);  // note 대신 Jenkins 전용 알림
        return ResponseEntity.ok().build();
    }
}
```

### Security 설정 (✅ 2026-08-05 적용 완료)

인증 통과에는 **두 곳이 모두** 필요하다. 한쪽만 하면 401이거나, 검증 없이 열린다.

**① `global/security/InternalApiKeyFilter` — 키 검증** (적용됨)

```java
private static final Pattern CALLBACK_PATH =
        Pattern.compile("^/internal/(ai-review|jenkins-analysis)/callbacks$");
```

**② `global/security/SecurityConfig` — JWT 필터 우회** (적용됨)

```java
auth.requestMatchers(HttpMethod.POST, "/internal/jenkins-analysis/callbacks").permitAll();
```

`permitAll`은 "인증 없이 열어라"가 아니라 "JWT 필터를 태우지 마라"는 뜻이다 — 실제 검증은 ①이 한다.

### nginx (수정 불필요)

`/internal/jenkins-analysis/`를 `dev_backend`/`prod_backend`로 보내는 규칙이 이미 존재한다(2026-08-05 서버 확인).
이 규칙이 없으면 `/internal/` 접두사를 공유하는 FastAPI 쪽으로 흘러가 404가 난다 —
**새 콜백 도메인을 추가할 때는 nginx 규칙도 함께 추가해야 한다.**

---
