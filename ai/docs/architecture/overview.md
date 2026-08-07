# 아키텍처 개요

> 코드를 **어디에** 넣을지에 대한 답.
> **어떻게** 짜는지는 [`../conventions/code.md`](../conventions/code.md) 참조.
> 요청이 어떤 순서로 흐르는지는 [`../flows/`](../flows/) 참조.
> 클래스 단위 구현 디테일은 코드가 진실이다. 이 문서는 경계와 배치만 다룬다.

Python 3.12 + FastAPI, uv로 의존성 관리. backend/frontend/infra와 별개로 저장소 루트에서
독립 실행되는 서버다. DB를 갖지 않는다 — 상태는 전부 backend(Java/Spring Boot)가 저장한다.

## 폴더 구조

```
ai/
├── main.py                — FastAPI app 진입점. 엔드포인트 정의 + 요청 단위 오케스트레이션
├── core/
│   ├── config.py          — .env 기반 설정 (dataclass Settings, 전역 싱글턴 settings)
│   ├── security.py        — backend → ai 호출 검증용 X-Internal-Api-Key Depends 함수
│   └── gms_client.py       — GMS 게이트웨이 공통 HTTP 클라이언트 (GmsClient, 전역 싱글턴 gms_client)
├── features/
│   └── notice_analysis.py — 공지 분석 기능: 프롬프트 + GMS 응답 파싱 (analyze())
├── schemas/
│   ├── requests.py        — backend에서 들어오는 요청 계약 (pydantic, camelCase alias)
│   └── responses.py        — GMS 응답 스키마 + backend로 나가는 DTO 계약 (pydantic, camelCase alias)
├── clients/
│   └── backend_client.py   — backend(Java) HTTP 클라이언트 (BackendClient, 전역 싱글턴 backend_client)
└── tests/                  — pytest
```

Mattermost 관련 코드(webhook 토큰 검증, 봇/채널 필터링)는 이 저장소에 없다 — backend가 전담한다
([ADR-0002](../adr/0002-backend-receives-mattermost-webhook.md)).

## 컴포넌트 경계

| 위치 | 책임 |
|---|---|
| `main.py` | 엔드포인트 노출(`POST /api/v1/notices/analyze`), `BackgroundTasks`로 비동기 위임 |
| `core/config.py` | 환경변수 읽기와 기본값. 다른 모듈은 `os.getenv`를 직접 쓰지 않고 `settings`를 통해서만 읽는다 |
| `core/security.py` | backend에서 들어오는 호출의 `X-Internal-Api-Key` 헤더 검증(FastAPI `Depends`) |
| `core/gms_client.py` | GMS 게이트웨이(OpenAI 호환 Chat Completions) 호출. `response_format: json_object`로 순수 JSON 응답을 강제하고, 방어적으로 마크다운 코드펜스 제거도 유지한다. 프롬프트 내용은 모른다 |
| `features/{기능}.py` | 기능별 프롬프트 작성 + GMS 원본 응답을 도메인 스키마로 파싱. `gms_client`를 통해서만 GMS를 호출한다 |
| `schemas/` | 요청/응답 데이터 계약. backend에서 들어오는 요청(`requests.py`)과 backend로 나가는 응답(`responses.py`)을 분리해서 둔다 |
| `clients/backend_client.py` | backend REST 호출과 `X-Internal-Api-Key` 인증 헤더 부착만. 실패해도 예외를 올리지 않고 로그만 남긴다 |

- 외부 HTTP 호출(GMS, backend)은 각각 `core/gms_client.py`, `clients/backend_client.py` **안에서만** 한다. `features/`와 `main.py`는 이 클라이언트를 통해서만 호출한다.
- RAG나 오케스트레이션 레이어는 없다 — 기능마다 프롬프트 하나 + 단발 GMS 호출로 끝난다.
- `core/gms_client.py`와 `clients/backend_client.py`는 모듈 전역 싱글턴(`gms_client`, `backend_client`)으로 두고 코드베이스 전체가 공유한다. 요청마다 새로 만들지 않는다.

## backend와의 경계

- **AI 서버는 DB가 없다.** 공지 분석 이력(`NoticeAnalysis`)의 저장·조회는 전부 backend
  `com.sixmen.backend.ai.notice` 패키지가 담당하고, 이 서버는 REST로만 그 상태를 읽고 쓴다.
- **인증은 방향마다 다른 내부 시크릿 헤더.** backend → ai 호출(`POST /api/v1/notices/analyze`)은
  `X-Internal-Api-Key` 헤더에 `INTERNAL_API_KEY`를 실어 `core/security.py`가 검증한다.
  ai → backend 호출(`PATCH /api/ai/notices/{id}`)은 같은 헤더 이름에 `INTERNAL_AI_API_KEY`를
  싣는다 — 두 키는 서로 다른 값이며 하나로 합치지 않는다. 프론트 → backend(`GET`)는 이 서버와
  무관하게 JWT를 쓴다.
- **backend 호출 실패는 이 서버를 막지 않는다.** `httpx` 5초 타임아웃 + 짧은 재시도(1회) 후
  실패하면 로그만 남기고 넘어간다. 재시도 큐는 두지 않는다.
- **Mattermost를 전혀 알지 못한다.** webhook 수신·토큰 검증·채널 필터링은 전부 backend가
  전담하고, 이 서버는 backend가 넘겨주는 순수 JSON만 받는다([ADR-0002](../adr/0002-backend-receives-mattermost-webhook.md)).
- **이름이 겹친다**: backend 패키지 `com.sixmen.backend.ai`와 이 저장소 루트 `ai/`는 서로
  다른 물건이다. 전자는 Spring Boot 안의 "분석 결과 저장소" 역할만 하고, 이 서버가 실제
  LLM 호출을 포함한 AI 어시스턴스 기능을 구현한다.

## 새 기능을 추가할 때

`features/`는 기능마다 파일(또는 하위 패키지)을 분리한다. 새 AI 기능을 추가할 때:

1. `features/{기능}.py`에 시스템/유저 프롬프트와 `analyze()` 같은 진입 함수를 둔다.
2. GMS 원본 응답 파싱용 스키마는 `schemas/responses.py`에 추가하거나, 기능이 늘어나
   섞이기 시작하면 `schemas/{기능}.py`로 분리한다 (지금은 기능이 하나라 한 파일로 충분).
3. GMS 호출은 `core/gms_client.py`의 `gms_client.ask()`만 쓴다 — 기능별로 별도 HTTP
   클라이언트를 만들지 않는다.
4. backend와 주고받을 상태가 있으면 `clients/backend_client.py`에 메서드를 추가한다.
5. `main.py`에 엔드포인트(또는 기존 엔드포인트 내 분기)를 추가하고 `BackgroundTasks`로
   무거운 처리를 위임한다.
