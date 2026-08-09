# ERD

> 엔티티 클래스가 진실이다. 이 문서는 시각화와 비즈니스 의미 보조만 담당한다.
> 스키마를 바꿀 때는 **코드 먼저**, 그다음 이 문서를 갱신한다.
> 설계 이유는 여기 쓰지 않는다 (→ [`adr/`](adr/)).

## 스키마 다이어그램

```mermaid
erDiagram
    USERS ||--o{ USER_TOOL_ACCOUNTS : "외부 도구 계정 연결"
    USERS ||--o{ EXTERNAL_OAUTH_TOKENS : "외부 도구 연동"
    USERS ||--o| JIRA_CONNECTION_DETAILS : "Jira 상세"
    WORKSPACES ||--o{ JIRA_ISSUE_EVENTS : "Jira 이슈 이벤트 로그"
    USERS ||--o{ WORKSPACE_MEMBERS : "워크스페이스 참여"
    WORKSPACES ||--o{ WORKSPACE_MEMBERS : "실제 참여자"
    WORKSPACES ||--o{ WORKSPACE_MEMBER_CANDIDATES : "GitLab 발견 후보"
    WORKSPACES ||--|| WORKSPACE_TOOL_CONNECTIONS : "GitLab 프로젝트 연결"
    WORKSPACES ||--o| JENKINS_CONNECTIONS : "Jenkins CI/CD 연동"
    WORKSPACES ||--o{ JENKINS_JOB_INJECTIONS : "웹훅을 주입한 Jenkins job"
    WORKSPACES ||--o{ JENKINS_BUILD_STATUSES : "job별 최근 빌드 결과"
    WORKSPACES ||--o| NOTION_CONNECTION : "공동 Notion 연결"
    WORKSPACES ||--o{ NOTION_IMPORTANT_PAGES : "공용 중요문서"
    WORKSPACES ||--o{ NOTION_PAGE_FAVORITES : "개인 즐겨찾기"
    USERS ||--o{ NOTION_PAGE_FAVORITES : "사용자별 즐겨찾기"
    WORKSPACES ||--o{ NOTION_DATABASE_MAPPINGS : "기본 Database 매핑"
    WORKSPACES ||--o{ NOTION_TEMPLATE_SETTINGS : "저장 Markdown 템플릿"
    WORKSPACES ||--o{ WORKSPACE_LINKS : "대시보드 외부 링크"
    WORKSPACES ||--o{ WORKSPACE_TODOS : "팀 공용 할 일"
    WORKSPACES ||--o{ POLLS : "팀 투표"
    POLLS ||--o{ POLL_OPTIONS : "선택 항목"
    POLLS ||--o{ POLL_VOTES : "표"

    WORKSPACES ||--o{ AGENT_METRICS : "EC2 시스템 메트릭 시계열"
    USERS ||--o| MATTERMOST_PAIRING_CODES : "1회용 페어링 코드"

    WORKSPACES ||--o{ NOTION_DOCUMENT_CREATIONS : "Notion document creation"
    USERS ||--o{ NOTION_DOCUMENT_CREATIONS : "document creation request"
    NOTION_DATABASE_MAPPINGS ||--o{ NOTION_DOCUMENT_CREATIONS : "selected database"
    NOTION_TEMPLATE_SETTINGS ||--o{ NOTION_DOCUMENT_CREATIONS : "selected template"

    USERS {
        BIGSERIAL id PK "사용자 고유 ID, JWT sub"
        VARCHAR name "이름 (최대 50자)"
        VARCHAR email "표시·연락용 스냅샷 (nullable, 로그인 키 아님)"
        VARCHAR role "권한 문자열 (기본 USER)"
        TIMESTAMP created_at "생성 시각"
    }

    USER_TOOL_ACCOUNTS {
        BIGSERIAL id PK "고유 ID"
        BIGINT user_id FK "WASSUB 내부 사용자 ID"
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

    EXTERNAL_OAUTH_TOKENS {
        BIGSERIAL id PK "고유 ID"
        BIGINT user_id FK "서비스 사용자 ID"
        VARCHAR provider "외부 도구 식별자 (gitlab 등)"
        VARCHAR provider_id "외부 도구의 계정 ID"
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

    JIRA_ISSUE_EVENTS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "팀(workspace) 단위 그룹 키 (FK 아님)"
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

    NOTION_CONNECTION {
        BIGSERIAL id PK "고유 ID"
        BIGINT service_workspace_id UK "WASSUB 워크스페이스 ID"
        VARCHAR workspace_id "Notion 워크스페이스 ID"
        VARCHAR workspace_name "Notion 워크스페이스 이름 (nullable)"
        VARCHAR workspace_icon "Notion 워크스페이스 아이콘 (nullable)"
        VARCHAR bot_id "Notion Bot ID"
        VARCHAR notion_owner_id "Notion 소유자 ID"
        VARCHAR token_type "토큰 타입"
        VARCHAR access_token_ciphertext "암호화된 AT"
        VARCHAR refresh_token_ciphertext "암호화된 RT (nullable)"
        VARCHAR duplicated_template_id "템플릿 복제 연동 ID (nullable)"
        VARCHAR status "연결 상태 (enum)"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP updated_at "갱신 시각"
    }

    NOTION_IMPORTANT_PAGES {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "WASSUB Workspace ID"
        VARCHAR page_id "Notion 페이지 ID"
        VARCHAR title "검증 시점 페이지 제목"
        VARCHAR url "검증 시점 페이지 URL"
        VARCHAR icon "emoji 또는 icon URL (nullable)"
        VARCHAR last_edited_time "검증 시점 마지막 수정 시각"
    }

    NOTION_PAGE_FAVORITES {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "WASSUB Workspace ID"
        BIGINT user_id "WASSUB 사용자 ID"
        VARCHAR page_id "Notion 페이지 ID"
        VARCHAR title "검증 시점 페이지 제목"
        VARCHAR url "검증 시점 페이지 URL"
        VARCHAR icon "emoji 또는 icon URL (nullable)"
        VARCHAR last_edited_time "검증 시점 마지막 수정 시각"
    }

    NOTION_DATABASE_MAPPINGS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "WASSUB Workspace ID"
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

    NOTION_TEMPLATE_SETTINGS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "WASSUB Workspace ID"
        VARCHAR purpose "문서 용도"
        BIGINT database_mapping_id "ACTIVE Database 매핑 ID"
        VARCHAR title "템플릿 제목"
        TEXT markdown "저장 Markdown 본문"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP updated_at "수정 시각"
    }

    NOTION_DOCUMENT_CREATIONS {
        BIGSERIAL id PK "durable creation ID"
        BIGINT workspace_id "request Workspace ID"
        BIGINT requested_by_user_id "requesting user ID"
        VARCHAR purpose "MEETING | DAILY_SCRUM | DECISION | TROUBLESHOOTING"
        BIGINT database_mapping_id "ACTIVE database mapping ID at request time"
        BIGINT template_setting_id "template setting ID at request time"
        VARCHAR idempotency_key "Workspace-scoped idempotency key; max 128; UK with workspace_id"
        VARCHAR title "date-qualified title sent to Notion"
        VARCHAR status "PROCESSING | COMPLETED | FAILED | RECONCILIATION_REQUIRED"
        VARCHAR notion_page_id "completed Notion page ID (nullable)"
        VARCHAR url "completed Notion page URL (nullable)"
        VARCHAR failure_code "latest failure classification (nullable)"
        TIMESTAMP created_at "creation time"
        TIMESTAMP updated_at "latest state-transition time"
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

    JENKINS_JOB_INJECTIONS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "워크스페이스 ID (job_full_name과 복합 UK)"
        VARCHAR job_full_name "Jenkins job fullName (폴더 안이면 folder/job)"
        VARCHAR item_type "아이템 종류 (FREESTYLE / PIPELINE / MATRIX / MAVEN / OTHER)"
        TIMESTAMP injected_at "주입·재주입 시각"
    }

    JENKINS_BUILD_STATUSES {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id UK "워크스페이스 ID (job_full_name과 복합 유니크)"
        VARCHAR job_full_name UK "Jenkins job full name (폴더 포함, 예: my-folder/be-ci)"
        INT build_number "최근 빌드 번호 (역행 수신 무시 기준)"
        VARCHAR build_status "SUCCESS | FAILURE | UNSTABLE | NOT_BUILT | ABORTED (Jenkins 값 그대로)"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP updated_at "갱신 시각"
    }

    WORKSPACES {
        BIGSERIAL id PK "워크스페이스 고유 ID"
        VARCHAR name "워크스페이스 이름 (GitLab 프로젝트 이름 스냅샷)"
        VARCHAR status "ACTIVE | ENDED"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP ended_at "종료 시각 (nullable)"
        VARCHAR agent_token "EC2 에이전트 전송 토큰 (평문, unique, nullable)"
        TIMESTAMP agent_last_seen_at "마지막 메트릭 수신 시각 (연결 상태 판정, nullable)"
        JSONB agent_containers "실행 중 컨테이너 최신 스냅샷 (nullable)"
        JSONB agent_host_info "호스트 사양·신원 최신 스냅샷 (nullable)"
        INT class_number "반 번호 1~7, GitLab 프로젝트명에서 생성 시점 1회 파싱 (nullable = 전체공지만)"
        VARCHAR mattermost_channel_name "MR 알림을 게시할 Mattermost 채널명. /on 입력 시 갱신 (nullable = 미설정, 알림 스킵)"
    }

    AGENT_METRICS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id FK "워크스페이스 ID"
        VARCHAR sample_id "에이전트 생성 샘플 ID (중복 전송 판별)"
        TIMESTAMP collected_at "에이전트의 수집 시각"
        DOUBLE cpu_percent "CPU 사용률"
        INTEGER logical_cpu_count "논리 코어 수"
        DOUBLE memory_used_percent "메모리 사용률"
        DOUBLE disk_used_percent "루트 파티션 사용률"
        BIGINT network_rx_bytes_total "부팅 후 누적 수신 바이트 (속도 아님)"
        BIGINT network_tx_bytes_total "부팅 후 누적 송신 바이트 (속도 아님)"
        DOUBLE load1 "1분 평균 load"
        DOUBLE load5 "5분 평균 load"
        DOUBLE load15 "15분 평균 load"
        BIGINT uptime_seconds "부팅 후 경과 초"
        INTEGER health_status_code "헬스체크 HTTP 상태 (nullable)"
        INTEGER health_latency_ms "헬스체크 응답 시간 (nullable)"
        VARCHAR agent_version "에이전트 버전"
    }

    WORKSPACE_MEMBERS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "워크스페이스 ID"
        BIGINT user_id "WASSUB 내부 사용자 ID"
        VARCHAR role "OWNER | MEMBER, 생성 후 불변"
        TIMESTAMP joined_at "참여 시각"
    }

    WORKSPACE_LINKS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "워크스페이스 ID (FK 아님)"
        VARCHAR label "표시 이름 (최대 100자)"
        VARCHAR url "외부 URL, http/https (최대 2048자)"
        INT sort_order "표시 순서 (오름차순)"
        TIMESTAMP created_at "생성 시각"
    }

    WORKSPACE_TODOS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "워크스페이스 ID (FK 아님)"
        VARCHAR content "할 일 내용 (최대 500자)"
        BOOLEAN done "완료 여부"
        DATE due_date "마감일 (선택, nullable)"
        INT sort_order "표시 순서 (오름차순)"
    }

    POLLS {
        BIGSERIAL id PK "고유 ID"
        BIGINT workspace_id "워크스페이스 ID (FK 아님)"
        BIGINT creator_user_id "생성자 사용자 ID"
        VARCHAR title "투표 제목 (최대 200자)"
        BOOLEAN multi_select "복수 선택 허용 여부"
        BOOLEAN is_anonymous "익명 투표 여부"
        TIMESTAMP closes_at "종료 시각 (지나면 결과만)"
    }

    POLL_OPTIONS {
        BIGSERIAL id PK "고유 ID"
        BIGINT poll_id "소속 투표 ID (FK 아님)"
        VARCHAR content "항목 내용 (최대 100자)"
        INT sort_order "표시 순서"
    }

    POLL_VOTES {
        BIGSERIAL id PK "고유 ID"
        BIGINT poll_id "소속 투표 ID (FK 아님)"
        BIGINT option_id "선택 항목 ID"
        BIGINT user_id "투표자 사용자 ID"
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

    NOTICE_ANALYSES {
        BIGSERIAL id PK "고유 ID"
        VARCHAR channel_id "공지가 올라온 Mattermost 채널 ID"
        VARCHAR channel_name "공지가 올라온 Mattermost 채널 이름 (nullable, ai 서버 프롬프트 참고용)"
        INT class_number "저장 시점 채널의 반 번호 스냅샷 (nullable = 전체공지). mattermost_team_channels와 join하지 않는다"
        TEXT raw_text "공지 원문"
        VARCHAR source_url "웹훅 payload teamDomain+postId로 조립한 게시물 permalink (nullable)"
        VARCHAR status "PENDING | SUCCESS | FAILED"
        TEXT summary "AI 요약 (nullable, PENDING이면 비어있음)"
        TEXT[] keywords "AI가 뽑은 키워드 목록 (nullable)"
        BOOLEAN action_required "조치 필요 여부 (nullable)"
        DATE deadline "마감일 (nullable)"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP analyzed_at "분석 완료 시각 (nullable)"
    }

    MATTERMOST_TEAM_CHANNELS {
        BIGSERIAL id PK "고유 ID"
        VARCHAR channel_name "채널 표시 이름 (전체공지, 1반 공지 등)"
        INT class_number "1~7 (unique, nullable). null이면 전체공지 채널"
        VARCHAR team_id "Mattermost team_id, 슬래시커맨드/웹훅 payload 매칭 키 (unique)"
        VARCHAR outgoing_webhook_token_hash "공지 수신 인증 및 반 판별용 SHA-256 해시"
        TEXT incoming_webhook_id_encrypted "이슈 알림 발신용 AES-GCM 암호문 (nullable, 현재 어떤 코드도 읽지 않는 예약 컬럼)"
        VARCHAR slash_command_token_hash "슬래시커맨드(/on 페어링) 인증용 SHA-256 해시 (nullable)"
    }

    MATTERMOST_PAIRING_CODES {
        BIGSERIAL id PK "고유 ID"
        BIGINT user_id "WASSUB 내부 사용자 ID (사용자당 최대 1행, unique)"
        VARCHAR code_hash "페어링 코드 SHA-256 해시 (unique). 평문은 발급 응답에만 담기고 저장하지 않는다"
    }
```

> **연관관계는 DB FK 제약이 아니다** — `external_oauth_tokens`, `jira_connection_details`,
> `jira_issue_events`, `notion_connection`, `workspace_members`, `workspace_member_candidates`,
> `workspace_tool_connections`, `notion_document_creations`는 모두 JPA 연관관계(`@ManyToOne` 등) 없이
> `user_id` / `service_user_id` / `owner_id` / `workspace_id`를 **일반 컬럼으로** 보관한다.
> `user_tool_accounts`만 예외로 `user_id`에 실제 `REFERENCES users(id) ON DELETE CASCADE`
> FK가 걸려 있다. 다이어그램의 선은 논리적 관계이며, `user_tool_accounts`를 제외하면 물리적
> FK는 없다.
> 특히 `notion_document_creations.workspace_id`, `requested_by_user_id`,
> `database_mapping_id`, `template_setting_id`는 요청 당시의 scalar snapshot ID이며, 물리 FK를 추가하지 않는다.
> `mattermost_pairing_codes.user_id`도 물리 FK 없이 일반 컬럼이다. `mattermost_team_channels`는 워크스페이스나
> 사용자와 관계를 갖지 않는 독립 시드 테이블이라 다이어그램에 관계선이 없다.

## 컬럼 상세 설명

> Mermaid에 한 줄로 담기 어려운 제약과 비즈니스 의미만.

### users

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `email` | 표시·연락용 스냅샷. 로그인 키도 도구 간 join 키도 아니다 | `nullable`, `VARCHAR(255)`, unique 아님 |
| `role` | 권한 문자열. 인증 시 `ROLE_` 접두사를 붙여 사용 | `NOT NULL`, DB 기본값 `'USER'` |
| `created_at` | 생성 시각. 애플리케이션에서 `Instant`로 주입 | `NOT NULL`, `updatable = false` |

- `id`가 WASSUB 내부 사용자 식별자이자 JWT `sub`다. 이메일·비밀번호 인증은 제거됐다
  ([ADR-0005](adr/0005-gitlab-id-based-login-no-password.md)).
  흐름은 [`flows/service-authentication.md`](flows/service-authentication.md) 참조.
- `role`은 회원가입 요청으로 받지 않고 **항상 `USER`로 설정**한다.
- `role`이 enum이 아니라 `String`이므로 값 집합 검증 지점이 없다
  ([`decisions-later.md`](decisions-later.md)).

### user_tool_accounts

외부 도구(GitLab 등) 사용자를 WASSUB 내부 사용자(`users.id`)에 연결한다. 이메일이 아니라
**도구가 발급한 숫자 사용자 ID**로 연결하며, OAuth access/refresh token은 이 테이블에
저장하지 않는다 (token은 `external_oauth_tokens`가 별도 보관).

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `provider_user_id` | **그 도구가 부르는 사용자 ID.** 타입 통일을 위해 `String`으로 보관 (GitLab은 숫자 `id`, Jira는 `accountId` 문자열) | `NOT NULL`, `VARCHAR(100)` |
| `instance_id` | 도구가 여러 인스턴스로 존재할 수 있어 함께 유니크 키를 구성. **provider별 규칙은 아래 표 참조** | `NOT NULL`, `VARCHAR(120)` |
| `provider` + `instance_id` + `provider_user_id` | 같은 도구 계정이 두 내부 사용자에 연결되는 것을 차단. 재로그인 시 이 키로 기존 사용자를 찾는다 | `uk_tool_account_external` |
| `user_id` + `provider` + `instance_id` | 내부 사용자 1명이 같은 도구 인스턴스에 계정을 2개 연결하는 것을 차단 | `uk_tool_account_user_provider_instance` |
| `username`, `display_name`, `email`, `avatar_url` | 도구 쪽 프로필 **스냅샷**. 로그인마다 최신값으로 갱신되며 join 키로 쓰지 않는다 | 모두 nullable |

- `user_id`는 `REFERENCES users(id) ON DELETE CASCADE`로 실제 FK가 걸려 있다
  (다른 두 테이블과 다름 — 위 "연관관계" 안내 참조).
- **컬럼명이 `external_user_id`에서 `provider_user_id`로 바뀌었다.** 같은 행의 `provider`와
  짝을 이뤄 "이 provider가 부르는 사용자 ID"로 읽히게 하기 위한 이름 변경이다. DB 컬럼명·엔티티
  필드·리포지토리 메서드명이 모두 함께 바뀌었다. `workspace_member_candidates`도 동일하다.
- 신규 계정 생성과 기존 계정 프로필 갱신은 각각 독립 transaction(`REQUIRES_NEW`)으로 처리한다.
  동시에 같은 `provider_user_id`로 로그인하면 한쪽이 `uk_tool_account_external` 위반으로
  rollback되고, 승자의 계정을 다시 조회해 반환한다 (동시성 테스트로 검증됨).

### 스키마 생성 경로

| 환경 | 방식 |
|---|---|
| 로컬 Docker PostgreSQL | 없음 — `db/init/01-schema.sql`은 현재 비어 있다. 새 볼륨도 전 테이블을 애플리케이션의 `ddl-auto=update`가 생성한다 |
| 애플리케이션 | `spring.jpa.hibernate.ddl-auto=update` — 엔티티 기준으로 스키마를 보정한다 |
| 테스트 | H2, `ddl-auto=create-drop` |

> `ddl-auto=update`는 컬럼 삭제·타입 축소를 반영하지 않는다. 엔티티에서 컬럼을 제거해도
> DB에는 남는다. 마이그레이션 도구는 아직 도입하지 않았다.
> `db/init/01-schema.sql`은 `compose.yml`에 여전히 마운트돼 있으나 내용이 없다 — 초기 데이터
> 시딩 등으로 다시 쓰일 수 있어 파일 자체는 남겨뒀다.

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
- **현재 `GITLAB` 행은 생기지 않는다.** GitLab은 로그인 수단이 되어 장기 토큰을 저장하지
  않는다 ([ADR-0005](adr/0005-gitlab-id-based-login-no-password.md)) — GitLab access token은
  setup ticket으로 Redis에만 잠깐 머문다 (아래 "Redis 키" 참조). 갱신 로직(`GitLabTokenService`)은
  현재 호출부가 없는 참조 구현으로 남아 있다. `JIRA` 행은 이미 생성되며, 그 갱신은
  별도의 `JiraTokenService`가 담당한다.
- GitLab 연동 흐름은 [`flows/gitlab-integration.md`](flows/gitlab-integration.md) 참조.
- Jira 연동 흐름은 [`flows/jira-integration.md`](flows/jira-integration.md) 참조.

### jira_issue_events

Jira 웹훅으로 받은 이슈 변경 이벤트 1건을 그대로 적재한다. W4 활동 피드의 원천이며,
"무엇이 바뀌었는지"는 REST로 얻을 수 없고 웹훅 페이로드의 `changelog`에만 있어서
받는 즉시 이 테이블에 쌓아 둔다.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `workspace_id` | 팀(workspace) 단위 그룹 키. 웹훅도 workspaceId로 기록하고 활동 위젯도 workspaceId로 조회한다. FK 아님 | `NOT NULL` |
| `event_type` | 원본 웹훅 이벤트명 (`jira:issue_updated` 등) | `NOT NULL`, `VARCHAR(64)` |
| `change_field` / `from_value` / `to_value` | 웹훅 `changelog`에서 뽑은 변경 필드·전/후 값. 코멘트 등 changelog가 없는 이벤트는 모두 null | nullable |
| `actor_name` | 변경을 일으킨 사람 표시 이름. 시스템 변경이면 null 가능 | nullable |
| `(workspace_id, project_key, occurred_at)` | 활동 피드 조회용 복합 인덱스 | `idx_jira_issue_events_workspace_project_occurred` |

- 보드가 아니라 `project_key`로 묶는다 — 웹훅 페이로드에 boardId가 없고 프로젝트 정보만 있어서다.
  조회 시점에 boardId → projectKey로 바꿔 찾는다.
- **웹훅을 켠 날부터 축적된다.** 그 이전 이력은 없으므로, 필요하면 연동 시 `expand=changelog`로
  1회 백필해야 한다.

### notion_connection

> 실제 테이블명은 **단수** `notion_connection`이다 — `users`, `workspaces` 등 나머지 테이블과
> 달리 복수형이 아니다 (`NotionConnection` 엔티티의 `@Table(name = "notion_connection")`).
### jira_connection_details

Jira의 사이트와 동적 웹훅 상태를 보관한다. 토큰은 `external_oauth_tokens`의
`provider=JIRA` 행에 저장하며, 두 테이블은 `owner_id`와 `user_id`로 논리적으로 연결된다.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `owner_id` | Jira 연동을 소유한 서비스 사용자 ID | `UNIQUE`, `NOT NULL` |
| `cloud_id` | Atlassian Cloud 사이트 ID | `VARCHAR(128)`, nullable |
| `site_url` | Jira 사이트 URL. 이슈 딥링크 조립에 사용 | `VARCHAR(512)`, nullable |
| `webhook_id` | Jira가 발급한 동적 웹훅 ID | `VARCHAR(64)`, nullable |
| `webhook_expires_at` | 동적 웹훅 만료 시각 | nullable |
| `webhook_status` | 웹훅 등록·실패 상태 | `VARCHAR(32)`, nullable |
| `webhook_token` | 수신 URL 경로의 검증 토큰 | `UNIQUE`, `VARCHAR(64)`, nullable |

### notion_connection

Notion 연동은 `external_oauth_tokens`를 쓰지 않고 **별도 테이블**을 사용한다.
워크스페이스·Bot 등 Notion 고유 필드를 함께 보관하기 때문이다.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `service_workspace_id` | WASSUB 워크스페이스당 공유 Notion 연결 1개. 재연동 시 같은 row를 갱신한다 | `uk_notion_connection_service_workspace` |
| `workspace_id` | provider가 발급한 Notion 워크스페이스 ID. `service_workspace_id`와 다른 외부 식별자 | `NOT NULL` |
| `workspace_name` / `workspace_icon` | Notion 워크스페이스 표시용 스냅샷 | nullable |
| `token_type` | Notion이 내려주는 토큰 타입. 갱신 시 `bearer`인지 검증한다 | `NOT NULL` |
| `access_token_ciphertext` | 암호화된 AT. AAD가 `access-token`으로 고정 | `NOT NULL`, `VARCHAR(2048)` |
| `refresh_token_ciphertext` | 암호화된 RT. **nullable** — Notion이 RT를 주지 않는 경우가 있다. AAD가 `refresh-token` | `VARCHAR(2048)` |
| `status` | `ACTIVE` 또는 `REAUTH_REQUIRED`. 후속 API 호출 가능 여부 | `NOT NULL`, `EnumType.STRING` |
| `duplicated_template_id` | 템플릿 복제 연동 시 사용 | nullable |

- 암호화 저장 형식은 `v1.{URL-safe Base64 IV}.{URL-safe Base64 암호문}`이며
  **목적별 AAD**가 적용된다. 두 토큰 컬럼의 암호문을 서로 바꿔 넣으면 복호화가 실패한다.
- 동시 갱신은 WASSUB 워크스페이스별 `PESSIMISTIC_WRITE` 행 잠금으로 직렬화한다.
- 연동 흐름은 [`flows/notion-integration.md`](flows/notion-integration.md) 참조.

### notion_important_pages / notion_page_favorites

중요문서는 Workspace 공용이고 즐겨찾기는 인증 사용자 개인 데이터다. 두 테이블 모두 등록 시점에
Notion에서 검증한 canonical 페이지 snapshot을 보관해 등록 목록 조회에서 provider N+1 호출을 만들지
않는다.

| 테이블·컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `notion_important_pages.(workspace_id, page_id)` | 같은 페이지는 Workspace 중요문서로 한 번만 등록 | `uk_notion_important_page_workspace_page` |
| `notion_page_favorites.(workspace_id, user_id, page_id)` | 같은 페이지도 사용자마다 독립적으로 즐겨찾기 가능 | `uk_notion_page_favorite_workspace_user_page` |
| `notion_page_favorites.(workspace_id, user_id)` | 현재 사용자의 즐겨찾기 목록 조회 | `idx_notion_page_favorite_workspace_user` |
| `title` / `url` / `icon` / `last_edited_time` | provider 검증 시점 표시 정보 | `icon`만 nullable |

기존 `notion_page_preferences`는
[`2026-08-05-migrate-notion-member-preferences.sql`](../db/manual/2026-08-05-migrate-notion-member-preferences.sql)이
신규 두 테이블로 복사한 뒤 rollback 확인을 위해 남긴다. 애플리케이션 엔티티는 더 이상 legacy 테이블을
사용하지 않으며, 삭제는 별도 contract 배포에서 수행한다.

> 외부 도구 토큰 저장 방식이 두 갈래(`external_oauth_tokens` vs `notion_connection`)로
> 나뉘어 있다. 통합 여부는 미결정 — [`decisions-later.md`](decisions-later.md) 참조.

### workspaces / workspace_members / workspace_member_candidates / workspace_tool_connections

GitLab 프로젝트 하나와 워크스페이스 하나를 연결하고, 실제 참여자와 GitLab에서 발견한
미참여 후보를 분리해 저장한다. 용어는 [`CONTEXT.md`](CONTEXT.md#워크스페이스) 참조,
흐름은 [`flows/workspace-setup.md`](flows/workspace-setup.md) 참조.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `workspaces.status` | `ACTIVE`\|`ENDED`. `ENDED`가 되면 참여(`join`)가 거부된다 | `NOT NULL` |
| `workspaces.mattermost_channel_name` | GitLab MR open 알림을 게시할 Mattermost **채널명**(channel_id 아님 — incoming webhook의 `channel` override가 채널명 기반이다). 워크스페이스 멤버가 `/on`을 입력할 때마다 그 채널로 덮어쓴다(last-write-wins). `null`이면 아무도 `/on`을 실행하지 않은 상태이며 MR 알림은 조용히 스킵된다(옵트인). 채널을 리네임하면 바인딩이 끊기지만, 올바른 채널에서 `/on`을 다시 치는 것이 곧 복구 수단이라 별도 재바인딩 UI를 두지 않는다 ([`flows/gitlab-mr-mattermost-notification.md`](flows/gitlab-mr-mattermost-notification.md)) | nullable |
| `workspace_members.role` | `OWNER`\|`MEMBER`. 최초 연결한 사용자만 `OWNER`이며, 생성 후 **변경하는 메서드가 없다** — GitLab 권한이 바뀌어도 WASSUB role은 자동으로 따라가지 않는다 ([ADR-0006](adr/0006-workspace-role-not-synced-with-gitlab.md)) | `NOT NULL` |
| `workspace_members.(workspace_id, user_id)` | 내부 사용자 1명이 같은 워크스페이스에 두 번 참여하는 것을 차단 | `uk_workspace_member_workspace_user` |
| `workspace_member_candidates` | 워크스페이스 **생성 시점**의 GitLab 프로젝트 멤버 스냅샷. 이후 GitLab 쪽 멤버 변경(추가/제거/권한 변경)과 재동기화되지 않는다 | — |
| `workspace_member_candidates.(workspace_id, provider, provider_user_id)` | 같은 워크스페이스에 같은 GitLab 사용자가 후보로 중복 등록되는 것을 차단 | `uk_workspace_candidate_external` |
| `workspace_member_candidates.gitlab_access_level` | 생성 시점 GitLab 프로젝트 access level 스냅샷. 실제 `workspace_members.role` 결정에는 쓰이지 않는다(참여는 후보 매칭 여부만 본다) | `NOT NULL` |
| `workspace_tool_connections.resource_type` | `PROJECT`\|`BOARD`\|`DATABASE`\|`CHANNEL`. provider마다 워크스페이스와 짝지어지는 대상의 단위가 달라, `external_project_id`가 무엇의 ID인지 이 컬럼과 함께 봐야 정해진다 | `NOT NULL`, `EnumType.STRING` |
| `workspace_tool_connections.(provider, instance_id, external_project_id)` | 같은 GitLab 프로젝트가 두 워크스페이스에 동시에 연결되는 것을 차단. 워크스페이스 생성 API가 이 제약 위반을 `WorkspaceAlreadyConnectedException`(409)으로 번역한다 | `uk_workspace_tool_connection_project` |
| `workspace_tool_connections.namespace_id` / `namespace_path` | GitLab namespace(그룹) 스냅샷일 뿐 **연결 키가 아니다** — 연결 키는 `external_project_id`뿐이다 | nullable |
| `workspace_tool_connections.encrypted_access_token` | 워크스페이스 GitLab Project Access Token 원문을 `OAuthTokenCipher`(AES/GCM)로 암호화해 보관. 대시보드 조회가 사용자 OAuth 토큰 대신 이 값을 쓴다 ([ADR-0007](adr/0007-gitlab-project-access-token-for-dashboard.md)) | nullable |
| `workspace_tool_connections.access_token_id` | GitLab 쪽 access token 숫자 ID. rotate는 `/access_tokens/self/rotate`를 쓰므로 회전에 필요하지 않고, 상태 조회·표시용이다 | nullable |
| `workspace_tool_connections.access_token_expires_at` | PAT 만료 시각(발급·rotate 시 21일 뒤). 만료되면 대시보드가 `ACCESS_TOKEN_EXPIRED`(409)로 거부한다 | nullable |

- `workspace_member_candidates`에는 `joined_at`이 없다 — 실제 참여 여부는 `workspace_members`
  테이블만 신뢰한다.
- PAT 관련 3개 컬럼은 **nullable**이다 — 기존 행(PAT 도입 전 생성된 연결)과 GitLab 외 provider를
  같은 테이블에 담기 때문이다. 대시보드는 `encrypted_access_token`이 없으면
  `GITLAB_NOT_CONNECTED`로 처리한다.

### agent_metrics (+ workspaces의 agent_* 컬럼)

EC2에 설치한 수집 에이전트가 60초 간격으로 보내는 시스템 메트릭이다. 실행·설치 절차는
[`agent-local-run.md`](../../docs/agent-local-run.md), 설계 근거는
[설계 문서](../../docs/superpowers/specs/2026-08-04-ec2-agent-metrics-design.md) 참조.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `workspaces.agent_token` | 에이전트가 메트릭을 보낼 때 쓰는 워크스페이스 전용 토큰. **JWT가 아니다** — EC2에는 로그인한 사용자가 없다. 권한은 "이 워크스페이스에 메트릭을 보낸다" 하나뿐이라 평문으로 저장하며, 비교는 `MessageDigest.isEqual`로 한다. 로그에 값을 남기지 않는다 | `unique`, nullable |
| `workspaces.agent_last_seen_at` | 마지막 메트릭 수신 시각. **연결 상태와 설치 여부를 이 값 하나로 판정한다** — `null`=설치 대기, 3분 이내=정상, 초과=연결 끊김. 별도 하트비트 엔드포인트를 두지 않는 이유는 60초 주기 메트릭 자체가 하트비트이기 때문이다 | nullable |
| `workspaces.agent_containers` | 실행 중 컨테이너 목록(`name`/`state`/`status`/`image`/`ports`/`createdAt`). **시계열로 쌓지 않고 최신 스냅샷만 UPDATE한다** — 하루 1,440번 중 대부분이 직전과 동일한 내용이라 누적하면 같은 JSON이 반복 적재된다. 수집 실패(`null`) 시에는 이전 스냅샷을 유지한다(Docker 미사용은 빈 배열이라 구분된다). `createdAt`(컨테이너 생성 = 배포 시각)은 차트의 배포 마커 근거다 | `jsonb`, nullable |
| `workspaces.agent_host_info` | 호스트 사양·신원(`hostname`/`platform`/`platformVersion`/`kernelVersion`/`kernelArch`/`virtualization`/`processCount`/`cpuModel`/`memoryTotalBytes`/`diskTotalBytes`/`diskFstype`). `agent_containers`와 같은 이유로 최신 값만 덮어쓴다. **총량을 저장하는 이유**: 메트릭은 퍼센트만 담아서 "디스크 82%"의 심각도를 판단할 수 없다 — 전체가 20GB인지 500GB인지에 따라 남은 여유가 다르다. 구버전 에이전트(0.2.x)는 보내지 않으므로 `null`이면 이전 값을 유지한다 | `jsonb`, nullable |
| `agent_metrics.collected_at` | **에이전트가 수집한 시각**이며 서버 수신 시각이 아니다. 조회 시 이 값으로 버킷을 나눈다 | `NOT NULL` |
| `agent_metrics.(workspace_id, collected_at DESC)` | range 조회와 최신 샘플 조회를 함께 커버하는 유일한 인덱스 | `idx_agent_metrics_workspace_collected` |
| `agent_metrics.network_*_bytes_total` | **누적값을 그대로 저장한다.** 초당 속도 환산은 조회 시 인접 버킷을 차분해서 한다 — 에이전트를 무상태로 유지해 재시작·전송 실패가 있어도 계산 기준점이 깨지지 않게 하기 위해서다. 재부팅으로 카운터가 0으로 돌아가 차분이 음수면 해당 구간을 `null`로 비운다 | nullable |
| `agent_metrics.health_status_code` | 에이전트가 EC2 **내부**에서 지정 URL에 GET한 결과. 검사 대상 URL은 설치 시 인자로 고정한다(서버가 내려주면 에이전트가 임의 URL을 때리는 SSRF 구조가 된다) | nullable |

- 개별 지표가 **모두 nullable**이다 — 에이전트가 항목별 부분 실패를 허용하므로(한 지표 수집이
  실패해도 나머지는 전송) 일부가 빈 샘플도 받아 저장한다. 조회 쪽은 코어 수·uptime·헬스체크를
  "뒤에서부터 처음 만나는 non-null 값"으로 읽어 화면에서 값이 사라지지 않게 한다.
- 수신 페이로드에 **`workspaceId`가 없다.** 워크스페이스는 `Authorization` 헤더의 토큰으로만
  판정한다 — body에 담게 하면 토큰 소유자가 남의 워크스페이스에 데이터를 밀어넣을 수 있다.
- **보존(삭제) 정책은 구현하지 않았다.** 워크스페이스 1개당 하루 1,440행(≈144KB)이라 한 달이
  4MB 수준이다. 필요해지면 위 인덱스를 그대로 쓰는
  `DELETE FROM agent_metrics WHERE collected_at < now() - interval '30 days'` 한 줄로 충분하다.
### workspace_links

워크스페이스가 저장해 대시보드 상단 바에 표시하는 팀 공용 외부 링크. 멤버 전원이 추가/수정/삭제한다.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `workspace_id` | 소속 워크스페이스 ID. FK 아님(관례) | `NOT NULL` |
| `label` | 대시보드 표시 이름 | `NOT NULL`, `VARCHAR(100)` |
| `url` | 이동할 외부 URL. **http/https만** 허용(서비스에서 scheme 검증) | `NOT NULL`, `VARCHAR(2048)` |
| `sort_order` | 표시 순서. 추가 시 맨 뒤, `PATCH /links/order`로 재정렬 | `NOT NULL` |

- 사용자 단위가 아니라 **워크스페이스 단위**라 `user_id`를 두지 않는다(팀 공용).
- 워크스페이스당 개수 상한(현재 20)을 서비스에서 강제한다.

### workspace_todos

Jira 이슈로 만들 정도가 아닌 가벼운 할 일을 담는 **팀 공용 To-Do 체크리스트**. 멤버 전원이
추가/완료 토글/삭제한다(`WorkspaceLink`와 동일한 팀 소유 모델, per-item 소유 없음).

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `workspace_id` | 소속 워크스페이스 ID. FK 아님(관례) | `NOT NULL` |
| `content` | 할 일 내용 | `NOT NULL`, `VARCHAR(500)` |
| `done` | 완료 여부 | `NOT NULL` |
| `due_date` | 마감일(선택). 날짜 그룹핑·이월 없음 | `nullable`, `DATE` |
| `sort_order` | 표시 순서. 추가 시 맨 뒤 | `NOT NULL` |

- 워크스페이스당 개수 상한(현재 50)을 서비스에서 강제한다. SSE는 발행하지 않는다(실시간 아님).

### workspace_polls / poll_options / poll_votes

팀 공용 투표. 조회·생성·투표는 멤버 전원, 삭제는 **생성자 또는 OWNER**. 투표는 1:N:M 구조라
세 테이블로 분리한다 — 표는 중복 방지·재투표 교체·집계·'내 선택'을 **행 단위**로 다뤄야 하기
때문이다. 부모 id는 다른 테이블과 동일하게 **물리 FK 없이 plain 컬럼**으로 보관한다.

| 테이블 | 컬럼 | 의미 · 제약 |
|---|---|---|
| `workspace_polls` | `workspace_id` | 소속 워크스페이스. `NOT NULL` |
| | `creator_user_id` | 생성자. 삭제 권한 판정에 쓴다. `NOT NULL` |
| | `title` | 제목. `NOT NULL`, `VARCHAR(200)` |
| | `multi_select` / `is_anonymous` | 복수 선택 / 익명 여부. `NOT NULL` |
| | `closes_at` | 종료 시각. 지나면 투표 불가(결과만). `NOT NULL` |
| `poll_options` | `poll_id` | 소속 투표. `NOT NULL`, `@Index` |
| | `content` | 항목 텍스트. `NOT NULL`, `VARCHAR(100)` |
| | `sort_order` | 표시 순서. `NOT NULL` |
| `poll_votes` | `poll_id` / `option_id` / `user_id` | 한 사용자가 한 항목에 던진 표. 복수 선택이면 여러 행. `NOT NULL`, `@Index(poll_id,user_id)` |

- **재투표**: `(poll_id, user_id)`의 표를 지우고 새 선택으로 교체한다.
- **익명**: `user_id`는 항상 저장(중복 방지·'내 선택'·비익명 투표자 표시). 익명이면 응답에서 투표자 신원만 생략한다.
- **비익명 투표자 이름**: `user_tool_accounts.display_name`(GitLab, provider=GITLAB)을 우선 쓰고, 없으면 `users.name`으로 보완한다.
- 항목 수 상한(2~10)은 요청 검증에서 강제한다. 워크스페이스 삭제 시 `WorkspaceDataEraser`가 세 테이블을 함께 지운다.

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

### ai_review_jobs

AI 위탁 작업 한 건. **표 이름은 MR 리뷰에서 왔지만 job type이 둘이다** — GitLab MR 코드 리뷰
(`MR_REVIEW`)와 Jenkins 빌드 로그 실패 분석(`JENKINS_FAILURE_ANALYSIS`, 사용자가 버튼을 눌러
시작한다. [ADR-0018](adr/0018-jenkins-build-log-ai-analysis.md)). MR 리뷰는 backend가 MR webhook에서
**코드가 실제로 바뀐** 이벤트만 골라 이 행을 `PENDING_DELIVERY`로 만들고 FastAPI에 위탁한다. FastAPI는 자기 DB
(`ai_job`)를 따로 갖고, 결과를 callback으로 돌려주면 backend가 GitLab MR note 작성까지 마친다
([`../../docs/superpowers/specs/2026-08-03-spring-fastapi-ai-review-integration-design.md`](../../docs/superpowers/specs/2026-08-03-spring-fastapi-ai-review-integration-design.md) 참조).

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `job_id` | 멱등 키(UUID). **backend가 생성**해 FastAPI에 넘기며, credential·callback이 이 값으로 작업을 찾는다 | `NOT NULL`, unique, `idx_ai_review_job_job_id` |
| `workspace_id` | PAT를 어느 워크스페이스에서 꺼낼지 결정한다. 조회 API의 권한 경계이기도 하다 | `NOT NULL` |
| `target` | 작업 대상 식별자를 담는 `jsonb`. MR 리뷰는 `{projectId, mrIid, headSha}`, Jenkins 분석은 `{jobName, buildNumber, buildUrl?, gitCommit?, gitBranch?, triggerUser?}`. **컬럼으로 펼치지 않는다** — 작업 타입이 늘어도 스키마가 바뀌지 않게 하기 위함이며 FastAPI `ai_job.target`과 같은 구조다. **Jenkins 분석의 콘솔 로그는 여기 넣지 않는다** — 전송 요청 사본에만 싣는다([ADR-0018](adr/0018-jenkins-build-log-ai-analysis.md) 결정 4) | `NOT NULL`, `jsonb` |
| `job_type` | `MR_REVIEW` \| `JENKINS_FAILURE_ANALYSIS`. FastAPI가 이 값으로 executor와 callback 경로를 고른다 — 문자열이 양쪽에서 일치해야 한다 | `NOT NULL` |
| `status` | `PENDING_DELIVERY`\|`SUBMITTED`\|`RESULT_RECEIVED`\|`COMPLETED`\|`SKIPPED`\|`FAILED`. `SKIPPED`는 리뷰할 파일이 없어 note를 쓰지 않고 끝난 경우로, 실패가 아니다 | `NOT NULL`, `EnumType.STRING` |
| `skip_reason` | `no_files` 등. FastAPI의 `DONE`은 skip을 포함하므로 이 값으로 갈린다 | nullable, `TEXT` |
| `error_code` | 정규화된 오류 코드(`CONTEXT_TOO_LONG`, `DISPATCH_FAILED` 등). **예외 원문이나 자격증명을 넣지 않는다** | nullable, `TEXT` |
| `review_result` | 리뷰 본문 `{markdown, data}`를 `jsonb`로 그대로 보관. 조회 API가 이 값을 반환한다 | nullable, `jsonb` |
| `gitlab_note_id` | 작성된 MR note ID. 중복 작성 방지의 1차 근거(2차는 본문의 `<!-- ssagy-ai-review:{jobId} -->` marker). **Jenkins 분석 작업에서는 항상 비어 있다** — note를 쓰지 않고 `COMPLETED`로 올린다([ADR-0018](adr/0018-jenkins-build-log-ai-analysis.md) 결정 7) | nullable |
| `submitted_at` / `result_received_at` / `completed_at` | 단계별 시각. 지연 구간 파악용 | 모두 nullable |

- **PAT 컬럼이 없다.** FastAPI worker가 작업을 점유한 직후 credential API로 받아 메모리에서만 쓴다.
- `jsonb` 두 컬럼은 테스트 H2(`MODE=PostgreSQL`)에서도 그대로 생성된다(실측 확인).
- `SUPERSEDED`/`CANCELLED` 상태와 `(project_id, mr_iid, head_sha)` 유니크 제약은 2단계 과제다 —
  전이 트리거(새 headSha 감지, MR close)가 아직 없다.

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

## Redis 키

RT는 DB가 아니라 Redis에 보관한다 ([ADR-0002](adr/0002-refresh-token-redis-storage.md)).

| 키 | 값 | TTL |
|---|---|---|
| `auth:refresh:{userId}` | 서비스 RT (JWT 문자열) | 14일 (`refresh-token-expiration`) |
| `auth:oauth-login-code:{hash(code)}` | `users.id` | 60초 |
| `auth:gitlab-setup:{hash(ticket)}` | `{userId}:{암호화된 GitLab AT}` | 5분 |

- 사용자당 RT 1개. 재발급 시 rotation되며 TTL이 다시 14일로 리셋된다 (sliding).
- `auth:oauth-login-code`는 GitLab 로그인 콜백이 발급하는 일회용 code다. `/api/auth/oauth/exchange`가
  Lua script로 원자적 GET+DEL해 WASSUB AT/RT로 교환한다 — 재사용·만료 시 401
  ([`flows/service-authentication.md`](flows/service-authentication.md)).
- `auth:gitlab-setup`은 워크스페이스 생성용 GitLab access token을 암호화해 담는 setup ticket이다.
  후보 목록 조회(`GET /api/workspaces/setup/projects`)는 반복 조회 가능하도록 삭제하지 않고
  읽기만 하며, 워크스페이스 생성(`POST /api/workspaces`)은 **조회 즉시 삭제**해 한 번만 쓰이게 한다
  ([`flows/workspace-setup.md`](flows/workspace-setup.md)).
