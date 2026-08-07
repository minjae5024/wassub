-- ai_job: 수신부와 worker 사이의 유일한 통신 수단 (docs/review/README.md §4.0, §5).
-- 스키마 이름은 접속 search_path(AI_DB_SCHEMA)로 정해지므로 여기서는 한정하지 않는다.
-- 실행 주체: jobs/db.py open_pool()이 lifespan startup에서 1회 실행 (worker 스폰 전).

CREATE TABLE IF NOT EXISTS ai_job (
    job_id        TEXT PRIMARY KEY,          -- Spring이 생성. 멱등성 키
    job_type      TEXT NOT NULL,             -- MR_REVIEW (확장 지점: JENKINS_FAILURE_ANALYSIS 등)
    workspace_id  BIGINT NOT NULL,
    target        JSONB NOT NULL,            -- 작업별 식별자. MR: {projectId, mrIid, headSha}, Jenkins: {jobName, buildNumber}
    status        TEXT   NOT NULL,           -- PENDING | PROCESSING | DONE | FAILED | SUPERSEDED
    skip_reason   TEXT,                      -- no_files | empty_prediction
    error_code    TEXT,                      -- 정규화된 오류 코드 (README §6)
    result        JSONB,                     -- {markdown, data}
    lease_until   TIMESTAMPTZ,
    attempt       INT    NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_ai_job_claim
    ON ai_job (status, created_at);
