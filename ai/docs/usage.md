# 실행 방법

> 로컬에서 AI 서버(Python/FastAPI)만 독립적으로 기동하는 절차.
> 명령은 `ai/` 디렉터리에서 실행한다. backend를 함께 띄우는 절차는
> [`../../backend/docs/usage.md`](../../backend/docs/usage.md) 참조.

## 1. 사전 요구사항

- Python 3.12+
- [uv](https://docs.astral.sh/uv/)

```bash
python --version
uv --version
```

## 2. 의존성 설치

```bash
uv sync
```

`pyproject.toml` + `uv.lock`에 고정된 버전으로 가상환경(`.venv/`)을 만든다.

## 3. 환경 변수

`.env.example`을 복사해 `.env`를 만든다.

```bash
cp .env.example .env
```

`.env`는 커밋하지 않는다. 각 변수의 의미는 `.env.example`의 주석을 참고한다.

- `INTERNAL_API_KEY`는 **`backend/.env`의 `INTEGRATION_AI_API_KEY`와 반드시 같은 값**이어야
  한다. 다르면 이 서버가 backend의 모든 요청을 401로 거부한다.
- `INTERNAL_AI_API_KEY`는 **`backend/.env`의 `INTERNAL_AI_API_KEY`와 반드시 같은 값**이어야
  한다. 다르면 backend가 이 서버의 `PATCH` 콜백을 401로 거부한다.
- `GMS_API_KEY`가 비어 있으면 GMS 호출이 전부 실패한다(공지 분석은 항상 `FAILED`로
  끝난다). backend 연동 자체는 이 값 없이도 확인할 수 있다.

## 4. 서버 실행

```bash
uv run uvicorn main:app --host 0.0.0.0 --port 8000
```

기본 주소는 `http://localhost:8000`. 별도 Docker 이미지는 아직 없다
([decisions-later.md](decisions-later.md)).

## 5. 실행 확인

```bash
curl http://localhost:8000/health
```

`{"status": "ok"}`가 나와야 한다.

분석 위탁 엔드포인트는 backend가 JSON으로 호출한다. 수동으로 확인할 때는 `.env`의
`INTERNAL_API_KEY` 값을 그대로 써야 한다.

```bash
curl -X POST http://localhost:8000/api/v1/notices/analyze \
  -H "Content-Type: application/json" \
  -H "X-Internal-Api-Key: $INTERNAL_API_KEY" \
  -d '{"noticeId": 1, "rawText": "이번주 금요일까지 제출해주세요.", "channelName": "town-square"}'
```

`noticeId`가 backend에 실제로 존재하지 않아도 200이 반환되고 `BackgroundTasks`가 등록된다 —
이후 `PATCH /api/ai/notices/{noticeId}`가 나갈 때 backend가 404를 반환할 뿐이다. backend가
함께 떠 있어야 이 PATCH 결과를 확인할 수 있다([`../../backend/docs/usage.md`](../../backend/docs/usage.md)).

## 6. 테스트

```bash
uv run pytest
```

전부 mock/monkeypatch 기반 단위 테스트라 GMS·backend가 떠 있지 않아도 통과해야 한다.

## 7. 자주 겪는 문제

### backend가 계속 401을 반환한다

`ai/.env`의 `INTERNAL_AI_API_KEY`와 `backend/.env`의 `INTERNAL_AI_API_KEY`가 다르다.
두 값을 동일하게 맞춘다.

### 이 서버가 backend의 분석 위탁 요청에 401을 반환한다

`backend/.env`의 `INTEGRATION_AI_API_KEY`와 `ai/.env`의 `INTERNAL_API_KEY`가 다르다.
두 값을 동일하게 맞춘다.

### `POST /api/v1/notices/analyze`가 200이지만 `PATCH` 콜백이 backend에 반영되지 않는다

backend가 떠 있지 않거나 `noticeId`가 backend에 존재하지 않는 경우다. 콘솔 로그
(`logger.error`, "backend 공지 분석 결과 반영 실패")를 먼저 확인한다.

### 공지가 항상 `FAILED`로 끝난다

`GMS_API_KEY`가 비어 있거나 잘못됐다. `core/gms_client.py`가 GMS 호출 시 남기는
에러 로그(`GMS 호출 실패`)를 확인한다.

### 포트 충돌

8000이 사용 중이면 `--port`를 바꿔 실행하고, `BACKEND_BASE_URL`이 가리키는 backend 포트와
헷갈리지 않도록 주의한다.
