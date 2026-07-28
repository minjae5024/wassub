CREATE TABLE IF NOT EXISTS users (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(50)  NOT NULL,
    email           VARCHAR(255) NOT NULL UNIQUE,
    password        VARCHAR(255) NOT NULL,
    role            VARCHAR(50)  NOT NULL DEFAULT 'USER',
    created_at      TIMESTAMP    NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS external_oauth_tokens (
    id                      BIGSERIAL PRIMARY KEY,
    user_id                 BIGINT       NOT NULL,
    provider                VARCHAR(50)  NOT NULL,
    provider_id             VARCHAR(255),
    encrypted_access_token  TEXT         NOT NULL,
    encrypted_refresh_token TEXT         NOT NULL,
    token_type              VARCHAR(50)  NOT NULL,
    scope                   VARCHAR(500) NOT NULL,
    expires_at              TIMESTAMP    NOT NULL,
    created_at              TIMESTAMP    NOT NULL,
    updated_at              TIMESTAMP    NOT NULL,
    CONSTRAINT uq_external_oauth_user_provider UNIQUE (user_id, provider),
    CONSTRAINT uq_external_oauth_provider_account UNIQUE (provider, provider_id)
);

CREATE TABLE IF NOT EXISTS jira_connection_details (
    id                  BIGSERIAL PRIMARY KEY,
    owner_id            BIGINT       NOT NULL UNIQUE,
    cloud_id            VARCHAR(128),
    site_url            VARCHAR(512),
    webhook_id          VARCHAR(64),
    webhook_expires_at  TIMESTAMP,
    webhook_status      VARCHAR(32),
    webhook_token       VARCHAR(64) UNIQUE
);

CREATE TABLE IF NOT EXISTS jira_issue_events (
    id              BIGSERIAL PRIMARY KEY,
    owner_id        BIGINT       NOT NULL,
    project_key     VARCHAR(64)  NOT NULL,
    issue_key       VARCHAR(64)  NOT NULL,
    issue_summary   VARCHAR(512),
    event_type      VARCHAR(64)  NOT NULL,
    actor_name      VARCHAR(255),
    change_field    VARCHAR(128),
    from_value      VARCHAR(512),
    to_value        VARCHAR(512),
    occurred_at     TIMESTAMP    NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_jira_issue_events_owner_project_occurred
    ON jira_issue_events (owner_id, project_key, occurred_at);

CREATE TABLE IF NOT EXISTS notion_connection (
    id                         BIGSERIAL PRIMARY KEY,
    service_user_id            BIGINT        NOT NULL,
    workspace_id               VARCHAR(255)  NOT NULL,
    workspace_name             VARCHAR(255),
    workspace_icon             VARCHAR(255),
    bot_id                     VARCHAR(255)  NOT NULL,
    notion_owner_id            VARCHAR(255)  NOT NULL,
    token_type                 VARCHAR(255)  NOT NULL,
    access_token_ciphertext    VARCHAR(2048) NOT NULL,
    refresh_token_ciphertext   VARCHAR(2048),
    duplicated_template_id     VARCHAR(255),
    status                     VARCHAR(255)  NOT NULL,
    created_at                 TIMESTAMP     NOT NULL,
    updated_at                 TIMESTAMP     NOT NULL,
    CONSTRAINT uk_notion_connection_service_user UNIQUE (service_user_id)
);
