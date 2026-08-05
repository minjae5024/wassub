# Jenkins 빌드 에러 AI 분석 연동 가이드 (Spring ↔ FastAPI)

이 문서는 Jenkins 빌드 에러 발생 시 Spring 백엔드가 FastAPI AI 서비스에 분석을 위탁하고, 결과를 콜백(Callback)으로 받는 연동 명세서다.

> **MR 리뷰와의 관계**: 본 문서는 Jenkins 빌드 에러 분석(`jobType: JENKINS_FAILURE_ANALYSIS`)만 다룬다. MR 코드 리뷰(`jobType: MR_REVIEW`)의 흐름은 `docs/review/README.md` 참조. 두 작업은 접수 API(`POST /internal/ai/jobs`)와 DB(`ai_review_jobs`)·DTO를 공유하지만, **콜백 엔드포인트와 후처리는 분리**된다 (§3·§5 참조).

---

## 1. 내부 API 키 인증 구조 (Security & Headers)

Spring과 FastAPI 간 내부 통신은 방향별로 지정된 2개의 내부 API 키를 헤더에 실어 인증합니다.

```
[ Spring Backend ]                                    [ FastAPI AI Service ]
  (발신) INTERNAL_API_KEY     ─── X-Internal-Api-Key ───►  (검증) INTERNAL_API_KEY
  (검증) INTERNAL_AI_API_KEY  ◄── X-Internal-Ai-Api-Key ── (발신) INTERNAL_AI_API_KEY
```

| 통신 방향 | HTTP 헤더명 | 사용 환경변수명 | 내용 |
| :--- | :--- | :--- | :--- |
| **Spring ➔ FastAPI** | **`X-Internal-Api-Key`** | `INTERNAL_API_KEY` | 작업 접수 요청 시 헤더에 필히 포함 |
| **FastAPI ➔ Spring** | **`X-Internal-Ai-Api-Key`** | `INTERNAL_AI_API_KEY` | 작업 결과 콜백 시 FastAPI가 헤더에 포함 |

---

## 2. 작업 접수 (Spring ➔ FastAPI)

Spring 백엔드가 Jenkins 빌드 실패 정보를 담아 FastAPI로 비동기 분석 작업을 요청합니다.

* **HTTP Method & Path:** `POST /internal/ai/jobs`
* **Base URL:**
  * 로컬 개발: `http://localhost:8000`
  * 도커/EC2: `http://project-dev-ai:8000`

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

FastAPI의 백그라운드 워커가 `gpt-5.4-mini` AI 모델로 로그 분석을 완료하면, 결과를 Spring 백엔드의 콜백 라우트로 전송합니다.

> **콜백 경로 분리**: Jenkins 분석 콜백은 MR 리뷰 콜백(`POST /internal/ai-review/callbacks`)과 **별도 엔드포인트**로 분리한다.

* **HTTP Method & Path:** `POST /internal/jenkins-analysis/callbacks`
* **Base URL:**
  * 로컬 개발: `http://localhost:8080`
  * 도커/EC2: `http://dev_backend` (또는 `http://project-dev-green-backend-1:8080`)
* **수신 Controller (Spring)**: `integration/jenkins/internal/controller/JenkinsAnalysisInternalController` (MR 리뷰용 `AiReviewInternalController`와 분리)

### Request Headers (FastAPI가 보냄)
```http
Content-Type: application/json
X-Internal-Ai-Api-Key: <backend/.env의 INTERNAL_AI_API_KEY 값>
```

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

Spring은 `jobType`별로 **controller를 분리**한다. 인증(`X-Internal-Ai-Api-Key`)과 DTO(`AiReviewCallbackRequest`)는 공유하지만, 후처리 로직은 각 controller가 독자적으로 갖는다.

| 도메인 | Controller | 경로 | 후처리 |
| :--- | :--- | :--- | :--- |
| **MR 리뷰** | `ai/review/controller/AiReviewInternalController` | `POST /internal/ai-review/callbacks` | GitLab note 작성 + `ai.review.completed` SSE |
| **Jenkins 분석** | `integration/jenkins/internal/controller/JenkinsAnalysisInternalController` | `POST /internal/jenkins-analysis/callbacks` | (프론트 알림/Mattermost — **Jenkins 담당자 결정**) |

### 공유 자원 (job_type 무관)
* **DTO**: `AiReviewCallbackRequest` (`jobType`, `target`, `status`, `result` 필드로 범용)
* **DB**: `ai_review_jobs` 테이블 + `AiReviewCallbackService.saveResult` / `isSettled`
* **인증**: `InternalApiKeyFilter` 가 `X-Internal-Ai-Api-Key`로 양쪽 경로 모두 검증 (필터에 새 path 패턴 추가 필요)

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

### Security 필터 수정 (필수)
`InternalApiKeyFilter`의 `CALLBACK_PATH` 정규식을 두 경로 모두 매칭하도록 확장해야 한다 — 그렇지 않으면 새 경로가 401로 막힌다.

```java
// 기존
private static final Pattern CALLBACK_PATH = Pattern.compile("^/internal/ai-review/callbacks$");

// 변경 — 두 경로 모두 매칭
private static final Pattern AI_REVIEW_CALLBACK_PATH = Pattern.compile("^/internal/ai-review/callbacks$");
private static final Pattern JENKINS_CALLBACK_PATH   = Pattern.compile("^/internal/jenkins-analysis/callbacks$");
```

---
