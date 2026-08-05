"""가짜 Spring — credential 발급(②) + callback 수신(③).

Spring이 이번 범위에서 하는 일이 이 두 개가 전부이며, 이 파일이 그대로
다음 작업(Spring 연동)의 구현 명세가 된다 (docs/review/README.md §8).

실행:
    uv run uvicorn tests.fake_spring:app --port 9000

- credential 응답의 PAT는 .env의 DEV_GITLAB_PAT다. FastAPI 본체는 이 값을
  읽지 않는다 — "PAT는 credential API로만 온다"는 계약을 지키기 위함.
- 수신한 callback은 stdout에 찍고 메모리(received)에 쌓는다.
  GET /received로 테스트·수동 확인이 가능하다.
"""
import json
import os

from dotenv import load_dotenv
from fastapi import FastAPI

load_dotenv()

app = FastAPI(title="fake Spring (MR 리뷰 계약 명세)")

received: list[dict] = []


@app.post("/internal/ai-review/jobs/{job_id}/gitlab-credential")
def credential(job_id: str) -> dict:
    """② PAT 발급. 응답은 PAT만 — GitLab URL은 보내지 않는다 (README §7.2)."""
    print(f"=== credential 요청 수신: job_id={job_id}")
    return {"pat": os.environ["DEV_GITLAB_PAT"]}


@app.post("/internal/ai-review/callbacks")
def callback(body: dict) -> dict:
    """③ 결과 수신. 2xx를 돌려주면 FastAPI의 전달 책임이 끝난다 (README §7.3)."""
    received.append(body)
    printable = dict(body)
    markdown = (printable.get("result") or {}).get("markdown", "")
    print(f"=== callback 수신: jobId={body.get('jobId')} status={body.get('status')} "
          f"skipReason={body.get('skipReason')} errorCode={body.get('errorCode')} "
          f"markdown {len(markdown)}자 ===")
    print(json.dumps(printable, ensure_ascii=False, indent=2)[:1500])
    return {}


@app.get("/received")
def get_received() -> list[dict]:
    """수동 확인용: 지금까지 받은 callback 목록."""
    return received
