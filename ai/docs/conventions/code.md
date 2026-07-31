# 코딩 컨벤션

> **어디에** 넣는지는 [`../architecture/overview.md`](../architecture/overview.md) 참조.
> 여기는 **어떻게** 짜는지만 다룬다.

## 스키마 (pydantic)

- GMS가 내려주는 원본 응답은 GMS가 쓰는 키(snake_case, `is_important`)를 그대로 받는
  전용 스키마(`GmsNoticeAnalysis`)로 파싱한다. backend와 주고받는 스키마와 섞지 않는다.
- backend로 나가는 요청 스키마는 `model_config = ConfigDict(populate_by_name=True)` +
  `Field(alias="camelCase이름")`으로 backend DTO 필드명과 1:1로 맞춘다. 전송 시
  `model_dump(by_alias=True)`를 반드시 쓴다 — 안 쓰면 snake_case로 나가서 backend가
  400을 낸다.
- 상태가 FAILED일 때 나머지 필드가 전부 `None`이어야 하는 경우처럼, "이 상태에서 이
  필드 조합만 유효하다"는 생성 로직은 일반 생성자 대신 스키마에 정적 팩토리
  (`NoticeAnalysisResultRequest.success()` / `.failed()`)로 만든다. 호출부가 필드를
  직접 조립하지 않게 한다.
- backend에서 **들어오는** 요청 스키마(예: `POST /api/v1/notices/analyze`)는 나가는 스키마와
  반대 방향이다 — 파이썬 필드명은 snake_case로 정의하되 `model_config =
  ConfigDict(populate_by_name=True)` + `Field(alias="camelCase이름")`으로 backend가 보내는
  camelCase JSON body를 그대로 파싱한다. FastAPI가 alias 기준으로 역직렬화하므로 코드 내부에서는
  계속 snake_case 필드로 접근한다. 나가는 스키마와 대칭되는 위치인 `schemas/requests.py`에
  모아두고, `schemas/responses.py`(나가는 방향)와 섞지 않는다.
- `POST /api/v1/notices/analyze`의 요청 스키마는 `NoticeAnalysisRequest`
  (`schemas/requests.py`)로 정의한다. 필드는 `notice_id`(alias `noticeId`),
  `raw_text`(alias `rawText`), `channel_name`(alias `channelName`, optional).

## LLM 클라이언트 구조

- RAG나 오케스트레이션 레이어는 두지 않는다. 공통 `GmsClient`(`core/gms_client.py`)
  하나 + 기능별 프롬프트 모듈(`features/{기능}.py`)로 충분하다는 판단이다.
- `GmsClient`는 OpenAI Chat Completions 호환 REST 호출과 마크다운 코드펜스 제거만
  안다. 프롬프트 내용, 도메인 파싱 로직은 절대 넣지 않는다.
- 프롬프트(system/user)와 GMS 원본 응답 → 도메인 스키마 파싱은 `features/{기능}.py`가
  전담한다. `analyze()`처럼 기능당 진입 함수 하나로 노출한다.
- GMS 호출/파싱 실패는 기능 모듈이 자체 예외(`NoticeAnalysisFailedError`)로 감싸서
  올린다. `GmsApiError`(클라이언트 레벨)를 호출부(`main.py`)까지 그대로 흘리지 않는다.

## 로깅

- Python 표준 `logging`만 쓴다. `print`는 쓰지 않는다.
- 모듈 상단에서 `logger = logging.getLogger(__name__)`로 모듈별 로거를 만든다.
- 예외를 삼키고 넘어가는 지점(backend 호출 실패 등)은 반드시
  `logger.error(메시지, exc_info=exc)`로 원인 예외를 남긴다.

## 외부 호출 (httpx)

- GMS·backend 호출 클라이언트는 각각 모듈 전역 싱글턴(`gms_client`, `backend_client`)
  하나만 두고 재사용한다. 요청마다 `httpx.Client`를 새로 만들지 않는다.
- 타임아웃은 항상 명시한다: GMS 15초, backend 5초. 클라이언트 목적에 맞는 값을 쓴다
  (LLM 응답은 오래 걸릴 수 있고, backend 저장 호출은 빨라야 한다).
- backend 호출처럼 "실패해도 이 서버가 죽으면 안 되는" 호출은 `httpx.HTTPTransport(retries=1)`로
  짧은 재시도만 걸고, 그래도 실패하면 예외를 올리지 않고 로그만 남기고 `None`을 반환한다.
  재시도 큐나 별도 인프라는 두지 않는다.
- GMS 호출처럼 실패가 곧 기능 실패인 호출은 예외를 그대로 올려 호출부가 FAILED 처리를
  하게 한다.

## 인증

- backend에서 들어오는 호출을 검증하는 `X-Internal-Api-Key` 같은 헤더 검증 로직은 FastAPI
  `Depends` 기반 함수로 만들어 `core/security.py`에 둔다. `main.py`에 인라인으로 검증 로직을
  두지 않는다 — `core/config.py`와 병렬 구조를 유지해 `core/`가 설정·인증 같은 횡단 관심사를
  전담하게 한다.

## 의존성 관리

- 패키지 관리는 `uv`. `pyproject.toml` + `uv.lock`을 커밋한다.
- GMS가 OpenAI 호환 REST이므로 `httpx` 직접 호출로 충분하다. `openai`,
  `google-generativeai` 같은 벤더 SDK는 추가하지 않는다.

## 테스트

- `pytest`. 테스트 함수명은 영어 `test_{동작}_{조건}_{결과}` (예:
  `test_receive_notice_wrong_token_returns_401`). 1 테스트 1 시나리오.
- 모듈 전역 싱글턴(`main.backend_client`, `notice_analysis.gms_client` 등)을
  `monkeypatch.setattr`로 교체해서 외부 호출 없이 단위 테스트한다. 실제 GMS/backend에
  네트워크 호출을 하지 않는다.
- FastAPI 엔드포인트는 `TestClient(main.app)`로 검증한다. 설정값이 필요하면
  `monkeypatch.setattr(main, "settings", fake)`로 `Settings` 전체를 가짜 값으로 바꾼다.
- pydantic 스키마는 `model_dump(by_alias=True)` 결과가 backend 계약(camelCase 키,
  `None` 처리)과 정확히 일치하는지 직접 assert한다.
