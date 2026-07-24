-- ponytail: 최소 스키마. role enum화/타임스탬프는 #11 회원가입에서 확장.
CREATE TABLE IF NOT EXISTS users (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(50)  NOT NULL,
    email           VARCHAR(255) NOT NULL UNIQUE,
    password        VARCHAR(255) NOT NULL,
    role            VARCHAR(50)  NOT NULL DEFAULT 'USER',
    created_at      TIMESTAMP    NOT NULL DEFAULT now()
);

-- Notion token 원문은 저장하지 않고 애플리케이션 AES-GCM 암호문만 보관한다.
CREATE TABLE IF NOT EXISTS notion_connection (
    id                          BIGSERIAL PRIMARY KEY,
    service_user_id             BIGINT        NOT NULL,
    workspace_id                VARCHAR(255)  NOT NULL,
    workspace_name              VARCHAR(255),
    workspace_icon              VARCHAR(255),
    bot_id                      VARCHAR(255)  NOT NULL,
    notion_owner_id             VARCHAR(255)  NOT NULL,
    token_type                  VARCHAR(255)  NOT NULL,
    access_token_ciphertext     VARCHAR(2048) NOT NULL,
    refresh_token_ciphertext    VARCHAR(2048),
    duplicated_template_id      VARCHAR(255),
    status                      VARCHAR(255)  NOT NULL,
    created_at                  TIMESTAMP     NOT NULL,
    updated_at                  TIMESTAMP     NOT NULL,
    CONSTRAINT uk_notion_connection_service_user UNIQUE (service_user_id),
    CONSTRAINT fk_notion_connection_service_user
        FOREIGN KEY (service_user_id) REFERENCES users (id)
);
