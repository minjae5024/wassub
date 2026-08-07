# 젠킨스 빌드 에러 AI 분석 기능 설계서

## 1. 개요 (Overview)
FastAPI 서비스는 Spring 백엔드로부터 `POST /internal/ai/jobs` 라우트를 통해 젠킨스 빌드 실패 분석 작업(`jobType: "JENKINS_FAILURE_ANALYSIS"`)을 비동기로 수신합니다. `target`에 담긴 콘솔 에러 로그 스니펫(`logSnippet`)을 추출하여 LLM(`pr_agent/settings/ssafy_settings.toml`의 `config.model`, OpenRouter 경유)으로 에러 원인을 분석하고, 해결 방안 코드를 작성한 뒤 기존 콜백 라우트(`POST /internal/ai-review/callbacks`)를 통해 Spring으로 전달합니다.

## 2. 전체 아키텍처 및 데이터 흐름 (Architecture & Data Flow)
1. **작업 수신 (`POST /internal/ai/jobs`)**:
   - Spring 백엔드가 DB에 `AiReviewJob`(`jobType: "JENKINS_FAILURE_ANALYSIS"`)을 생성하고 FastAPI로 작업 위탁 요청.
   - FastAPI는 작업 정보를 PostgreSQL `ai_jobs` 테이블에 저장하고 `HTTP 202 Accepted` 즉시 응답.
2. **워커 처리 (`jobs/worker.py`)**:
   - 백그라운드 워커가 `JENKINS_FAILURE_ANALYSIS` 작업을 획득.
   - `run_jenkins_analyzer(job)` 함수를 실행하여 분석 시작.
3. **LLM 에러 로그 분석 (`features/jenkins/`)**:
   - `JenkinsErrorAnalyzer`가 `job.target`에서 `logSnippet`, `jobName`, `buildNumber` 등을 추출.
   - 설정된 모델(`config.model`)에 전용 시스템 프롬프트를 전달해 분석 실행. `temperature`는 모델명에 `gpt-5`/`o1`/`o3`가 들어갈 때만 생략된다 (`openai_ai_handler`).
   - 구조화된 JSON 데이터(`summary`, `failingFile`, `rootCause`, `suggestedFix`) 생성.
4. **콜백 전송 (`SpringClient.send_callback`)**:
   - FastAPI가 Spring 백엔드의 `POST /internal/ai-review/callbacks` 라우트로 분석 결과 전송.

## 3. 데이터 스키마 및 API 계약 (Data Schemas & API Contracts)

### 3.1 작업 수신 요청 본문 (`POST /internal/ai/jobs`)
```json
{
  "jobId": "job-jk-123-abc456",
  "jobType": "JENKINS_FAILURE_ANALYSIS",
  "workspaceId": 2,
  "target": {
    "jobName": "be-ci",
    "buildNumber": 123,
    "logSnippet": "ERROR: [backend] Test com.sixmen.UserServiceTest.findUser_failed FAILED\njava.lang.NullPointerException...",
    "buildUrl": "https://jenkins.wassub.example.com/job/be-ci/123/",
    "gitCommit": "a1b2c3d4",
    "gitBranch": "feature/ai-review",
    "triggerUser": "hong_gildong"
  }
}
```

### 3.2 콜백 전송 본문 (`POST /internal/ai-review/callbacks`)
```json
{
  "jobId": "job-jk-123-abc456",
  "status": "COMPLETED",
  "result": {
    "summary": "UserServiceTest 유닛 테스트 수행 중 NullPointerException 발생",
    "failingFile": "com/sixmen/UserService.java:L42",
    "rootCause": "findUser() 메소드에서 DB 조회 결과가 null일 때 예외 처리 없이 객체 접근 시도",
    "suggestedFix": "```java\nUser user = userRepository.findById(id).orElseThrow(() -> new UserNotFoundException(id));\n```"
  }
}
```

## 4. 변경 및 신규 소스 파일 목록 (File Changes)
- `ai/jobs/worker.py`: `JENKINS_FAILURE_ANALYSIS` 분기 추가
- `ai/features/jenkins/__init__.py`: 패키지 초기화 파일
- `ai/features/jenkins/analyzer.py`: 젠킨스 에러 분석 메인 실행기
- `ai/features/jenkins/prompts.py`: 콘솔 에러 로그 분석 전용 LLM 프롬프트
- `ai/features/jenkins/schemas.py`: Pydantic 기반 분석 결과 스키마 (`JenkinsAnalysisResult`)
- `ai/tests/test_jenkins_analyzer.py`: LLM/GMS 모킹 기반 유닛 테스트
