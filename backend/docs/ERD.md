# ERD

> 엔티티 클래스가 진실이다. 이 문서는 시각화와 비즈니스 의미 보조만 담당한다.
> 스키마를 바꿀 때는 **코드 먼저**, 그다음 이 문서를 갱신한다.
> 설계 이유는 여기 쓰지 않는다 (→ [`adr/`](adr/)).

## 스키마 다이어그램

```mermaid
erDiagram
    USERS ||--o{ EXTERNAL_OAUTH_TOKENS : "외부 도구 연동"
    USERS ||--o| JIRA_CONNECTION_DETAILS : "Jira 상세"
    USERS ||--o{ USER_TOOL_ACCOUNTS : "외부 도구 계정 연결"
    USERS ||--o{ JIRA_ISSUE_EVENTS : "Jira 이슈 이벤트 로그"
    USERS ||--o{ WORKSPACE_MEMBERS : "워크스페이스 참여"
    WORKSPACES ||--o{ WORKSPACE_MEMBERS : "실제 참여자"
    WORKSPACES ||--o{ WORKSPACE_MEMBER_CANDIDATES : "GitLab 발견 후보"
    WORKSPACES ||--|| WORKSPACE_TOOL_CONNECTIONS : "GitLab 프로젝트 연결"
    WORKSPACES ||--o| JENKINS_CONNECTIONS : "Jenkins CI/CD 연동"
    WORKSPACES ||--o| NOTION_CONNECTION : "공동 Notion 연결"
    WORKSPACES ||--o{ NOTION_PAGE_PREFERENCES : "공용 페이지 분류"
    WORKSPACES ||--o{ NOTION_DATABASE_MAPPINGS : "기본 Database 매핑"
    WORKSPACES ||--o{ NOTION_TEMPLATE_SETTINGS : "저장 Markdown 템플릿"

    USERS {
        BIGSERIAL id PK "사용자 고유 ID"
        VARCHAR name "이름 (최대 50자)"
        VARCHAR email UK "로그인 이메일 (소문자 정규화)"
        VARCHAR password "BCrypt 해시"
        VARCHAR role "권한 문자열 (기본 USER)"
        TIMESTAMP created_at "생성 시각"
    }

    EXTERNAL_OAUTH_TOKENS {
        BIGSERIAL id PK "고유 ID"
        BIGINT user_id FK "서비스 사용자 ID"
        VARCHAR provider "외부 도구 식별자 (gitlab 등)"
        VARCHAR provider_id "외부 도구의 계정 ID, Jira는 null"
        TEXT encrypted_access_token "암호화된 AT"
        TEXT encrypted_refresh_token "암호화된 RT"
        VARCHAR token_type "토큰 타입"
        VARCHAR scope "승인된 scope"
        TIMESTAMP expires_at "AT 만료 시각"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP updated_at "갱신 시각"
    }

    JIRA_CONNECTION_DETAILS {
        BIGSERIAL id PK "고유 ID"
        BIGINT owner_id UK "서비스 사용자 ID"
        VARCHAR cloud_id "Jira Cloud 사이트 ID"
        VARCHAR site_url "Jira 사이트 URL"
        VARCHAR webhook_id "동적 웹훅 ID"
        TIMESTAMP webhook_expires_at "웹훅 만료 시각"
        VARCHAR webhook_status "웹훅 상태"
        VARCHAR webhook_token UK "수신 검증 토큰"
    }

    WORKSPACES {
        BIGSERIAL id PK "서비스 Workspace ID"
        VARCHAR name "Workspace 이름"
        VARCHAR status "ACTIVE 또는 ENDED"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP ended_at "종료 시각 (nullable)"
    }

    NOTION_CONNECTION {
        BIGSERIAL id PK "고유 ID"
        BIGINT service_workspace_id UK "SSAGY Workspace ID"
        VARCHAR workspace_id "provider Notion Workspace ID"
        VARCHAR workspace_name "provider Workspace 이름 (nullable)"
        VARCHAR workspace_icon "provider Workspace 아이콘 (nullable)"
        VARCHAR bot_id "Notion Bot ID"
        VARCHAR notion_owner_id "Notion 소유자 ID"
        VARCHAR token_type "bearer"
        VARCHAR access_token_ciphertext "암호화된 AT"
        VARCHAR refresh_token_ciphertext "암호화된 RT (nullable)"
        VARCHAR duplicated_template_id "provider 복제 템플릿 ID (nullable)"
        VARCHAR status "연결 상태 (enum)"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP updated_at "갱신 시각"
    }

    NOTION_PAGE_PREFERENCES {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "SSAGY Workspace ID"
        VARCHAR page_id "Notion 페이지 ID"
        VARCHAR title "검증 시점 페이지 제목"
        VARCHAR url "검증 시점 페이지 URL"
        VARCHAR icon "emoji 또는 icon URL (nullable)"
        VARCHAR last_edited_time "검증 시점 마지막 수정 시각"
        BOOLEAN favorite "즐겨찾기 여부"
        BOOLEAN important "중요 여부"
    }

    JENKINS_CONNECTIONS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id UK "워크스페이스 ID (워크스페이스당 1개)"
        VARCHAR jenkins_url "Jenkins base URL"
        VARCHAR jenkins_username "API Key 소유자 username"
        TEXT encrypted_api_key "AES-GCM 암호화된 Jenkins API Key"
        TEXT webhook_secret "AES-GCM 암호화된 웹훅 검증 토큰 (Jenkins → 우리 서버 호출 시)"
        VARCHAR jenkins_credential_id "Jenkins에 등록된 Credential ID (nullable)"
        VARCHAR connection_status "연동 상태 (PENDING_PLUGIN / ACTIVE / FAILED)"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP updated_at "갱신 시각"
    }

    USER_TOOL_ACCOUNTS {
        BIGSERIAL id PK "고유 ID"
        BIGINT user_id FK "SSAGY 내부 사용자 ID"
        VARCHAR provider "도구 식별자 (GITLAB 등)"
        VARCHAR instance_id "도구 인스턴스 (lab.ssafy.com 등)"
        VARCHAR provider_user_id "도구 쪽 사용자 ID (문자열로 보관)"
        VARCHAR username "도구 쪽 username 스냅샷"
        VARCHAR display_name "도구 쪽 표시 이름 스냅샷"
        VARCHAR email "도구 쪽 이메일 스냅샷"
        TEXT avatar_url "도구 쪽 아바타 URL 스냅샷"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP updated_at "프로필 스냅샷 갱신 시각"
    }

    WORKSPACE_MEMBERS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "워크스페이스 ID"
        BIGINT user_id "SSAGY 내부 사용자 ID"
        VARCHAR role "OWNER | MEMBER, 생성 후 불변"
        TIMESTAMP joined_at "참여 시각"
    }

    WORKSPACE_MEMBER_CANDIDATES {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "워크스페이스 ID"
        VARCHAR provider "도구 식별자 (GITLAB)"
        VARCHAR instance_id "도구 인스턴스 (lab.ssafy.com)"
        VARCHAR provider_user_id "GitLab 숫자 사용자 ID (문자열로 보관)"
        VARCHAR username "GitLab username 스냅샷"
        VARCHAR display_name "GitLab 표시 이름 스냅샷"
        TEXT avatar_url "GitLab 아바타 URL 스냅샷"
        INT gitlab_access_level "생성 시점 GitLab 프로젝트 access level 스냅샷"
    }

    WORKSPACE_TOOL_CONNECTIONS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "워크스페이스 ID"
        VARCHAR provider "도구 식별자 (GITLAB)"
        VARCHAR instance_id "도구 인스턴스 (lab.ssafy.com)"
        VARCHAR resource_type "PROJECT | BOARD | DATABASE | CHANNEL"
        VARCHAR external_project_id "연결한 리소스 ID (문자열로 보관)"
        VARCHAR namespace_id "GitLab namespace ID 스냅샷 (연결 키 아님)"
        VARCHAR namespace_path "GitLab namespace 전체 경로 스냅샷"
        VARCHAR project_name "GitLab 프로젝트 이름 스냅샷"
        BIGINT access_token_id "GitLab Project Access Token의 숫자 ID (nullable)"
        TEXT encrypted_access_token "AES/GCM으로 암호화된 PAT 원문 (nullable)"
        TIMESTAMP access_token_expires_at "PAT 만료 시각 (nullable)"
    }

    JIRA_ISSUE_EVENTS {
        BIGSERIAL id PK "고유 ID"
        BIGINT owner_id "서비스 사용자 ID (Jira 연동 소유자, FK 아님)"
        VARCHAR project_key "Jira 프로젝트 키"
        VARCHAR issue_key "Jira 이슈 키"
        VARCHAR issue_summary "이슈 제목 스냅샷 (nullable)"
        VARCHAR event_type "원본 웹훅 이벤트명 (jira:issue_updated 등)"
        VARCHAR actor_name "변경자 표시 이름 (nullable)"
        VARCHAR change_field "변경된 필드명 (nullable)"
        VARCHAR from_value "변경 전 값 (nullable)"
        VARCHAR to_value "변경 후 값 (nullable)"
        TIMESTAMP occurred_at "이벤트 발생 시각"
    }

    NOTION_TEMPLATE_SETTINGS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "SSAGY Workspace ID"
        VARCHAR purpose "문서 용도"
        BIGINT database_mapping_id "ACTIVE Database 매핑 ID"
        VARCHAR title "템플릿 제목"
        TEXT markdown "저장 Markdown 본문"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP updated_at "수정 시각"
    }

    NOTICE_ANALYSES {
        BIGSERIAL id PK "고유 ID"
        VARCHAR channel_id "공지가 올라온 Mattermost 채널 ID"
        VARCHAR channel_name "공지가 올라온 Mattermost 채널 이름 (nullable, ai 서버 프롬프트 참고용)"
        TEXT raw_text "공지 원문"
        VARCHAR status "PENDING | SUCCESS | FAILED"
        TEXT summary "AI 요약 (nullable, PENDING이면 비어있음)"
        TEXT[] keywords "AI가 뽑은 키워드 목록 (nullable)"
        BOOLEAN action_required "조치 필요 여부 (nullable)"
        DATE deadline "마감일 (nullable)"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP analyzed_at "분석 완료 시각 (nullable)"
    }

    NOTION_DATABASE_MAPPINGS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "SSAGY 워크스페이스 ID"
        VARCHAR purpose "고정 Database 용도"
        VARCHAR status "PENDING, CREATING, ACTIVE, FAILED, RECONCILIATION_REQUIRED"
        VARCHAR parent_page_id "부모 Notion 페이지 ID"
        VARCHAR title "고정 Database 제목"
        VARCHAR database_id "Notion Database ID (nullable)"
        VARCHAR data_source_id "최초 Data Source ID (nullable)"
        VARCHAR url "Notion Database URL (nullable)"
        VARCHAR failure_code "안전한 실패 분류 (nullable)"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP updated_at "갱신 시각"
    }
```

> **연관관계는 DB FK 제약이 아니다.** Notion 리소스 엔티티는 JPA 연관관계(`@ManyToOne` 등) 없이
> 외래 식별자를 JPA 연관관계 없이 **일반 ID 컬럼으로** 보관한다. 위 다이어그램의 선은
> 논리적 관계이며 물리적 FK는 걸려 있지 않다.

## 컬럼 상세 설명

> Mermaid에 한 줄로 담기 어려운 제약과 비즈니스 의미만.

### users

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `email` | 로그인 식별자. 저장 전 `trim` + 소문자 정규화 | `UNIQUE`, `VARCHAR(255)` |
| `password` | BCrypt 해시만 저장 (strength=10). 평문은 어디에도 남기지 않는다 | `NOT NULL` |
| `role` | 권한 문자열. 인증 시 `ROLE_` 접두사를 붙여 사용 | `NOT NULL`, DB 기본값 `'USER'` |
| `created_at` | 생성 시각. 애플리케이션에서 `Instant`로 주입 | `NOT NULL`, `updatable = false` |

- `role`은 회원가입 요청으로 받지 않고 **항상 `USER`로 설정**한다.
- `passwordConfirm`과 약관 동의(`terms`)는 검증 전용이며 저장하지 않는다.
- `role`이 enum이 아니라 `String`이므로 값 집합 검증 지점이 없다
  ([`decisions-later.md`](decisions-later.md)).

### 스키마 생성 경로

| 환경 | 방식 |
|---|---|
| 로컬 Docker PostgreSQL | `db/init/01-schema.sql` (새 볼륨 최초 1회) + `02-test-user.sql` |
| 애플리케이션 | `spring.jpa.hibernate.ddl-auto=update` — 엔티티 기준으로 스키마를 보정한다 |
| 테스트 | H2, `ddl-auto=create-drop` |

> `ddl-auto=update`는 컬럼 삭제·타입 축소를 반영하지 않는다. 엔티티에서 컬럼을 제거해도
> DB에는 남는다. 마이그레이션 도구는 아직 도입하지 않았다.

> NotionTeam → Workspace 전환은 `ddl-auto=update`에 맡기지 않는다. 배포 전
> [`2026-07-31-reset-notion-to-workspace.sql`](../db/manual/2026-07-31-reset-notion-to-workspace.sql)을
> 한 번 실행하며, legacy `notion_teams`와 `notion_page_preferences.notion_team_id`가 모두 없으면
> preflight가 transaction을 abort해 Workspace 기반 신규 테이블을 보호한다
> ([ADR-0010](adr/0010-reset-legacy-notion-team-data.md)).

### external_oauth_tokens

외부 도구(GitLab, Jira) OAuth 토큰 보관. 사용자 1명이 도구별로 1개 연동을 갖는다.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `provider` | 외부 도구 식별자. 현재 `GITLAB`, `JIRA` (대문자) | `NOT NULL`, `VARCHAR(50)` |
| `provider_id` | 외부 도구의 계정 ID. GitLab은 user ID, Jira는 저장하지 않음 | nullable, `VARCHAR(255)` |
| `encrypted_access_token` | 외부 도구 API 호출용. **AES-GCM 암호문** | `NOT NULL`, `TEXT` |
| `encrypted_refresh_token` | AT 갱신용. **AES-GCM 암호문** | `NOT NULL`, `TEXT` |
| `user_id` + `provider` | 사용자당 도구별 연동 1개 | `uq_external_oauth_user_provider` |
| `provider` + `provider_id` | provider ID가 있는 GitLab 계정의 중복 연결을 차단. Jira의 null에는 적용되지 않음 | `uq_external_oauth_provider_account` |
| `expires_at` | AT 만료 시각. 갱신 판단 기준 | `NOT NULL` |

- 암호화는 `AES/GCM/NoPadding` (IV 12바이트, tag 128비트). 키는 Base64 32바이트여야 하며
  환경변수로 주입한다 (`.example.env` 참조). 저장 형식은 `{Base64 IV}.{Base64 암호문}`.
- GitLab은 만료 **5분 전**, Jira는 **2분 전**부터 갱신 대상이 된다. 갱신 후 **같은 row에 교체**한다 (`rotate()`).
  저장이 실패하면 연동 오류를 반환하며 재연동이 필요하다.
- 연동 흐름은 [`flows/gitlab-integration.md`](flows/gitlab-integration.md) 참조.
- Jira 연동 흐름은 [`flows/jira-integration.md`](flows/jira-integration.md) 참조.

### notion_connection

Notion 연동은 `external_oauth_tokens`를 쓰지 않고 **별도 테이블**을 사용한다.
워크스페이스·Bot 등 Notion 고유 필드를 함께 보관하기 때문이다.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `service_workspace_id` | 연결을 공유하는 SSAGY Workspace ID. Workspace당 연결 1개 | `uk_notion_connection_service_workspace` |
| `workspace_id` | provider Notion Workspace ID. 서비스 소유 키가 아니다 | `NOT NULL` |
| `access_token_ciphertext` | 암호화된 AT. AAD가 `access-token`으로 고정 | `NOT NULL`, `VARCHAR(2048)` |
| `refresh_token_ciphertext` | 암호화된 RT. **nullable** — Notion이 RT를 주지 않는 경우가 있다. AAD가 `refresh-token` | `VARCHAR(2048)` |
| `status` | `ACTIVE`, `REAUTH_REQUIRED`, `DISCONNECTING`, `REVOKED_PENDING_DELETE` | `NOT NULL`, `EnumType.STRING` |
| `duplicated_template_id` | 템플릿 복제 연동 시 사용 | nullable |

- 암호화 저장 형식은 `v1.{URL-safe Base64 IV}.{URL-safe Base64 암호문}`이며
  **목적별 AAD**가 적용된다. 두 토큰 컬럼의 암호문을 서로 바꿔 넣으면 복호화가 실패한다.
- 같은 Workspace의 동시 갱신은 `PESSIMISTIC_WRITE` 행 잠금으로 직렬화한다.
- 재연결한 provider Workspace ID가 달라지면 템플릿 → Database 매핑 → 페이지 snapshot을 bulk
  delete한 뒤 같은 연결 행을 갱신한다. 같은 provider Workspace 재승인은 파생 리소스를 보존한다.
- revoke 성공 후 최종 삭제 트랜잭션도 파생 리소스를 먼저 지운다. revoke 실패 시에는 아무것도
  지우지 않는다.
- 연동 흐름은 [`flows/notion-integration.md`](flows/notion-integration.md) 참조.

> 외부 도구 토큰 저장 방식이 두 갈래(`external_oauth_tokens` vs `notion_connection`)로
> 나뉘어 있다. 통합 여부는 미결정 — [`decisions-later.md`](decisions-later.md) 참조.

### notion_page_preferences

SSAGY Workspace가 검색한 페이지에 공용으로 부여한 favorite·important 상태와 OWNER 변경 시 Notion에서
검증한 canonical 페이지 snapshot을 저장한다. 등록 목록은 snapshot을 바로 반환해 페이지별 Notion 재조회를 피한다.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `workspace_id` | 분류를 공유하는 서비스 Workspace ID | `NOT NULL` |
| `page_id` | Notion provider의 페이지 식별자 | `NOT NULL`, `VARCHAR(255)` |
| `title` | OWNER 변경 시 검증한 전체 title 조각의 결합 결과 | `NOT NULL`, `VARCHAR(2000)` |
| `url` | 검증한 페이지 원문 URL | `NOT NULL`, `VARCHAR(2048)` |
| `icon` | emoji 문자 또는 `file`·`external`·`custom_emoji` URL | nullable, `VARCHAR(2048)` |
| `last_edited_time` | Notion이 반환한 마지막 수정 시각 문자열 | `NOT NULL`, `VARCHAR(64)` |
| `favorite` | 팀 공용 즐겨찾기 상태 | `NOT NULL` |
| `important` | 팀 공용 중요 상태 | `NOT NULL` |
| `workspace_id` + `page_id` | Workspace별 페이지 분류 상태는 하나만 존재 | `uk_notion_page_preference_workspace_page` |

- MEMBER는 조회만 가능하고, OWNER만 상태를 변경한다.
- `favorite`, `important`가 모두 `false`면 행을 삭제한다.


### notion_template_settings

Workspace의 문서 생성 용도별 Markdown 템플릿을 저장한다. 조회는 저장된 행만 반환하며 기본
템플릿이나 누락 목적을 합성하지 않는다.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `workspace_id` | 템플릿 설정을 소유하는 SSAGY Workspace ID | `NOT NULL` |
| `purpose` | `MEETING`, `DAILY_SCRUM`, `DECISION`, `TROUBLESHOOTING` | `NOT NULL`, `VARCHAR(64)` |
| `database_mapping_id` | 같은 Workspace·purpose의 ACTIVE Database 매핑 ID | `NOT NULL` |
| `title` | 문서 제목 | `NOT NULL`, `VARCHAR(200)` |
| `markdown` | 문서 생성에 사용할 저장 Markdown | `NOT NULL`, `TEXT`, 최대 100,000자 |
| `workspace_id` + `purpose` | Workspace별 용도 설정은 하나만 존재 | `uk_notion_template_setting_workspace_purpose` |

- MEMBER와 OWNER 모두 현재 설정을 조회할 수 있고, OWNER만 변경한다.
- 행이 없는 목적은 미설정이며 GET 목록에 나타나지 않는다.
- 최초 저장은 해당 Database 매핑을 잠근 뒤 수행해 동시 unique 충돌을 직렬화한다.

### notion_database_mappings

Workspace의 네 고정 용도와 provider Database 식별자를 연결하고, 외부 작업의 재개 지점을 보관한다.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `workspace_id` | 매핑을 소유하는 SSAGY Workspace ID | `NOT NULL` |
| `purpose` | `MEETING`, `DAILY_SCRUM`, `DECISION`, `TROUBLESHOOTING` | `NOT NULL`, `VARCHAR(64)` |
| `status` | 외부 작업 상태 `PENDING`, `CREATING`, `ACTIVE`, `FAILED`, `RECONCILIATION_REQUIRED` | `NOT NULL`, `VARCHAR(64)` |
| `parent_page_id` | 네 Database가 함께 속하는 검증된 부모 페이지 ID | `NOT NULL`, `VARCHAR(255)` |
| `database_id` | 생성 직후 저장하는 provider Database ID | nullable, `VARCHAR(255)` |
| `data_source_id` | 조회 응답에서 확인한 최초 Data Source ID | nullable, `VARCHAR(255)` |
| `url` | 조회 응답의 provider Database URL | nullable, `VARCHAR(2048)` |
| `failure_code` | provider 원문을 제외한 안전한 실패 분류 | nullable, `VARCHAR(64)` |
| `workspace_id` + `purpose` | Workspace마다 각 고정 용도의 매핑 하나만 허용 | `uk_notion_database_mapping_workspace_purpose` |

- 신규 매핑은 `PENDING`으로 저장하고 외부 호출 직전에만 `CREATING`으로 선점한다. `CREATING` lease는 `updated_at`부터 10분이다.
- 만료된 `CREATING`은 `database_id`가 있으면 `FAILED`로 풀어 조회부터 재개하고, 없으면 `CREATE_OUTCOME_UNKNOWN`을 기록한 `RECONCILIATION_REQUIRED`로 전환해 자동 POST를 금지한다.
- `ACTIVE`는 외부 호출 없이 재사용한다. `FAILED`는 기존 `database_id`를 보존하며, ID 유무에 따라 조회 또는 생성 단계부터 재개한다.
- MEMBER 상태 GET은 provider 호출 없이 항상 네 purpose를 선언 순서로 반환한다. 누락 목적은 응답
  전용 `NOT_CONFIGURED`와 null 식별자를 사용하고 네 목적이 모두 `ACTIVE`일 때만 `COMPLETED`다.
- `prepare`는 Workspace 행 다음에 기존 매핑 전체를 purpose 순서의 `PESSIMISTIC_WRITE`로 잠가
  `recordDatabaseId`·`activate`와 겹친 stale overwrite를 막는다.
- JPA 연관관계와 물리 FK 없이 `workspace_id` 일반 컬럼으로 논리적으로 연결한다.

### notice_analyses

Mattermost 특정 채널에 올라오는 메시지를 전부 공지로 간주해, AI 서버(Python/FastAPI)가
분석한 요약·키워드를 담는 이력 테이블. backend가 Mattermost webhook을 직접 수신해 이 행을
`PENDING`으로 저장하고, ai 서버는 DB를 갖지 않고 분석 결과만 `PATCH`로 반영한다
([`../../ai/docs/mattermost-webhook-confirmed-decisions.md`](../../ai/docs/mattermost-webhook-confirmed-decisions.md) 참조).

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `channel_id` | 공지가 올라온 Mattermost 채널 ID | `NOT NULL` |
| `channel_name` | 공지가 올라온 Mattermost 채널 이름. ai 서버에 분석을 위탁할 때 프롬프트 참고용으로 함께 전달된다 | nullable |
| `status` | `PENDING`\|`SUCCESS`\|`FAILED`\|`DISPATCH_FAILED`. backend가 webhook 수신 즉시 `PENDING`으로 저장하고, ai 서버 호출 자체가 실패하면 `DISPATCH_FAILED`, 호출은 성공했지만 GMS 분석이 실패하면 `FAILED`, 성공하면 `PATCH`로 `SUCCESS`를 반영한다 | `NOT NULL`, `EnumType.STRING` |
| `keywords` | Postgres 배열 컬럼(`text[]`, `@JdbcTypeCode(SqlTypes.ARRAY)`). 키워드 검색이 요구사항이 아니라 표시 목적이라 정규화 테이블을 두지 않는다 | nullable |
| `deadline` | 마감일. 값은 없을 수 있지만 응답 DTO의 키 자체는 항상 존재한다(Jackson 기본 직렬화, `NON_NULL` 미적용) | nullable |

- `user_id`/`workspace_id`를 포함한 어떤 연관관계 컬럼도 없다 — 공지는 특정 사용자가 아니라
  채널 단위로 조회되며, 워크스페이스와 묶을 요구사항이 아직 없다.
- ai 서버가 분석 결과를 반영하는 `PATCH /api/ai/notices/{id}`는 `X-Internal-Api-Key` 헤더(내부
  시크릿, `InternalApiKeyFilter`)로 검증하고, `external_oauth_tokens` 같은 OAuth 토큰 저장소를
  쓰지 않는다. backend → ai 방향 호출은 별도의 `INTEGRATION_AI_API_KEY`를 쓴다.

### notice_analyses

Mattermost 특정 채널에 올라오는 메시지를 전부 공지로 간주해, AI 서버(Python/FastAPI)가
분석한 요약·키워드를 담는 이력 테이블. backend가 Mattermost webhook을 직접 수신해 이 행을
`PENDING`으로 저장하고, ai 서버는 DB를 갖지 않고 분석 결과만 `PATCH`로 반영한다
([`../../ai/docs/mattermost-webhook-confirmed-decisions.md`](../../ai/docs/mattermost-webhook-confirmed-decisions.md) 참조).

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `channel_id` | 공지가 올라온 Mattermost 채널 ID | `NOT NULL` |
| `channel_name` | 공지가 올라온 Mattermost 채널 이름. ai 서버에 분석을 위탁할 때 프롬프트 참고용으로 함께 전달된다 | nullable |
| `status` | `PENDING`\|`SUCCESS`\|`FAILED`\|`DISPATCH_FAILED`. backend가 webhook 수신 즉시 `PENDING`으로 저장하고, ai 서버 호출 자체가 실패하면 `DISPATCH_FAILED`, 호출은 성공했지만 GMS 분석이 실패하면 `FAILED`, 성공하면 `PATCH`로 `SUCCESS`를 반영한다 | `NOT NULL`, `EnumType.STRING` |
| `keywords` | Postgres 배열 컬럼(`text[]`, `@JdbcTypeCode(SqlTypes.ARRAY)`). 키워드 검색이 요구사항이 아니라 표시 목적이라 정규화 테이블을 두지 않는다 | nullable |
| `deadline` | 마감일. 값은 없을 수 있지만 응답 DTO의 키 자체는 항상 존재한다(Jackson 기본 직렬화, `NON_NULL` 미적용) | nullable |

- `user_id`/`workspace_id`를 포함한 어떤 연관관계 컬럼도 없다 — 공지는 특정 사용자가 아니라
  채널 단위로 조회되며, 워크스페이스와 묶을 요구사항이 아직 없다.
- ai 서버가 분석 결과를 반영하는 `PATCH /api/ai/notices/{id}`는 `X-Internal-Api-Key` 헤더(내부
  시크릿, `InternalApiKeyFilter`)로 검증하고, `external_oauth_tokens` 같은 OAuth 토큰 저장소를
  쓰지 않는다. backend → ai 방향 호출은 별도의 `INTEGRATION_AI_API_KEY`를 쓴다.

## 도구별 데이터 연동 규약

> 각 도구(Jira/Notion/Mattermost) 담당자가 **자기 테이블을 만들 때** 지키는 규약이다.
> 이 규약을 지키면 도구가 달라도 같은 사람·같은 팀 기준으로 데이터를 묶을 수 있다.

### 연동 키는 `workspace_id` + `user_id` 두 개뿐

각 도구 테이블은 외부 도구 ID가 아니라 **내부 ID**를 저장한다.

```sql
CREATE TABLE jira_xxx (
    id                BIGSERIAL PRIMARY KEY,
    workspace_id      BIGINT NOT NULL,   -- 어느 팀 데이터인지
    user_id           BIGINT,            -- 누구 것인지 (nullable!)
    provider_user_id  VARCHAR(255),      -- 미매핑 대비 원본 보존
    ...
);
```

| 규칙 | 이유 |
|---|---|
| `workspace_id`는 `NOT NULL` | 워크스페이스 단위로 격리되지 않으면 남의 팀 데이터가 섞인다 |
| **`user_id`는 nullable** | 웹훅으로 들어온 사람이 아직 그 도구 계정을 연결하지 않았으면 매핑이 없다. 이벤트를 버리지 말고 null로 적재한 뒤 나중에 채운다 |
| `provider_user_id`도 함께 저장 | `user_id`가 null인 행을 나중에 backfill할 근거. 안 남기면 그 이벤트는 영구히 주인을 못 찾는다 |
| 외부 ID를 **유일한** 사용자 키로 쓰지 않는다 | 도구 간 조인이 매번 `user_tool_accounts` 경유 다단 조인이 된다 |

`user_id`가 공통 키이므로 "내 커밋 + 내 이슈"를 한 번에 묶을 수 있다:

```sql
SELECT ... FROM gitlab_xxx WHERE workspace_id = ? AND user_id = ?
UNION ALL
SELECT ... FROM jira_xxx   WHERE workspace_id = ? AND user_id = ?
```

### `WorkspaceToolContextService` — 도구 코드가 쓰는 진입점

멤버십 검증·토큰 만료·복호화를 각 도구가 따로 구현하면 제각각 달라지므로 한곳에 모았다.

```java
// 도구 API를 호출할 때
ToolCallContext ctx = toolContextService.resolve(userId, workspaceId, ToolProvider.JIRA);
ctx.resourceId();              // 이 워크스페이스가 연결한 리소스 ID
ctx.accessToken();             // 복호화된 워크스페이스 공용 토큰
ctx.callerProviderUserId();    // Optional — 비어 있으면 "내 것만" 필터 불가

// 웹훅을 적재할 때 (도구 ID → 내부 user_id)
Optional<Long> userId = toolContextService.resolveUserId(JIRA, cloudId, accountId);
```

- 실패는 모두 `ToolContextException`으로 나가며 `GlobalExceptionHandler`가 404/403/409로 번역한다.
- **GitLab은 이 서비스를 쓰지 않는다** — 기존 `WorkspaceGitLabContextService`가 PAT rotate·webhook
  등 GitLab 전용 상태까지 다루고 있어 그대로 뒀다 ([`decisions-later.md`](decisions-later.md)).

### provider별 `instance_id` / `resource_type` 값

**정하지 않으면 개발자별로 다른 값이 들어가 유니크 제약이 무의미해진다.**

| provider | `instance_id` | `resource_type` | `external_project_id` |
|---|---|---|---|
| `GITLAB` | `lab.ssafy.com` (호스트) | `PROJECT` | 프로젝트 숫자 ID |
| `JIRA` | `cloudId` (UUID) | `BOARD` | 보드 ID |
| `NOTION` | Notion workspace ID | `DATABASE` | database ID |
| `MATTERMOST` | team ID | `CHANNEL` | 채널 ID |

> `external_project_id`라는 이름은 GitLab에서 유래했으나 **모든 provider의 리소스 ID를 담는다.**
> 무엇의 ID인지는 `resource_type`이 알려준다. 컬럼명 변경은 이득이 낮아 미뤘다.

### notion_database_mappings

Workspace의 네 고정 용도와 provider Database 식별자를 연결하고, 외부 작업의 재개 지점을 보관한다.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `workspace_id` | 매핑을 소유하는 SSAGY 워크스페이스 ID | `NOT NULL` |
| `purpose` | `MEETING`, `DAILY_SCRUM`, `DECISION`, `TROUBLESHOOTING` | `NOT NULL`, `VARCHAR(64)` |
| `status` | 외부 작업 상태 `PENDING`, `CREATING`, `ACTIVE`, `FAILED`, `RECONCILIATION_REQUIRED` | `NOT NULL`, `VARCHAR(64)` |
| `parent_page_id` | 네 Database가 함께 속하는 검증된 부모 페이지 ID | `NOT NULL`, `VARCHAR(255)` |
| `database_id` | 생성 직후 저장하는 provider Database ID | nullable, `VARCHAR(255)` |
| `data_source_id` | 조회 응답에서 확인한 최초 Data Source ID | nullable, `VARCHAR(255)` |
| `url` | 조회 응답의 provider Database URL | nullable, `VARCHAR(2048)` |
| `failure_code` | provider 원문을 제외한 안전한 실패 분류 | nullable, `VARCHAR(64)` |
| `workspace_id` + `purpose` | 워크스페이스마다 각 고정 용도의 매핑 하나만 허용 | `uk_notion_database_mapping_workspace_purpose` |

- 신규 매핑은 `PENDING`으로 저장하고 외부 호출 직전에만 `CREATING`으로 선점한다. `CREATING` lease는 `updated_at`부터 10분이다.
- 만료된 `CREATING`은 `database_id`가 있으면 `FAILED`로 풀어 조회부터 재개하고, 없으면 `CREATE_OUTCOME_UNKNOWN`을 기록한 `RECONCILIATION_REQUIRED`로 전환해 자동 POST를 금지한다.
- `ACTIVE`는 외부 호출 없이 재사용한다. `FAILED`는 기존 `database_id`를 보존하며, ID 유무에 따라 조회 또는 생성 단계부터 재개한다.
- JPA 연관관계와 물리 FK 없이 `workspace_id` 일반 컬럼으로 논리적으로 연결한다.

## Redis 키

RT는 DB가 아니라 Redis에 보관한다 ([ADR-0002](adr/0002-refresh-token-redis-storage.md)).

| 키 | 값 | TTL |
|---|---|---|
| `auth:refresh:{userId}` | 서비스 RT (JWT 문자열) | 14일 (`refresh-token-expiration`) |

- 사용자당 RT 1개. 재발급 시 rotation되며 TTL이 다시 14일로 리셋된다 (sliding).
