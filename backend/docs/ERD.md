# ERD

> 엔티티 클래스가 진실이다. 이 문서는 시각화와 비즈니스 의미 보조만 담당한다.
> 스키마를 바꿀 때는 **코드 먼저**, 그다음 이 문서를 갱신한다.
> 설계 이유는 여기 쓰지 않는다 (→ [`adr/`](adr/)).

## 스키마 다이어그램

```mermaid
erDiagram
    USERS ||--o{ EXTERNAL_OAUTH_TOKENS : "외부 도구 연동"
    USERS ||--o| JIRA_CONNECTION_DETAILS : "Jira 상세"
    USERS ||--o{ JIRA_ISSUE_EVENTS : "Jira 활동"
    USERS ||--o| NOTION_CONNECTION : "Notion 연동"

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

    JIRA_ISSUE_EVENTS {
        BIGSERIAL id PK "고유 ID"
        BIGINT owner_id "서비스 사용자 ID"
        VARCHAR project_key "Jira 프로젝트 키"
        VARCHAR issue_key "Jira 이슈 키"
        VARCHAR issue_summary "이슈 제목"
        VARCHAR event_type "원본 Jira 이벤트 이름"
        VARCHAR actor_name "변경 수행자 표시 이름"
        VARCHAR change_field "변경 필드"
        VARCHAR from_value "변경 전 값"
        VARCHAR to_value "변경 후 값"
        TIMESTAMP occurred_at "이벤트 발생 시각"
    }

    NOTION_CONNECTION {
        BIGSERIAL id PK "고유 ID"
        BIGINT service_user_id UK "서비스 사용자 ID"
        VARCHAR workspace_id "Notion 워크스페이스 ID"
        VARCHAR bot_id "Notion Bot ID"
        VARCHAR notion_owner_id "Notion 소유자 ID"
        VARCHAR access_token_ciphertext "암호화된 AT"
        VARCHAR refresh_token_ciphertext "암호화된 RT (nullable)"
        VARCHAR status "연결 상태 (enum)"
        TIMESTAMP created_at "생성 시각"
        TIMESTAMP updated_at "갱신 시각"
    }
```

> **연관관계는 DB FK 제약이 아니다.** 세 엔티티 모두 JPA 연관관계(`@ManyToOne` 등) 없이
> `user_id` / `service_user_id`를 **일반 컬럼으로** 보관한다. 위 다이어그램의 선은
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

### jira_issue_events

Jira 웹훅에서 받은 이슈 변경 이벤트를 활동 피드용으로 저장한다. 웹훅을 활성화한 뒤부터
쌓이며, 과거 이벤트는 자동으로 백필하지 않는다.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `owner_id` | 이벤트를 조회할 서비스 사용자 ID | `NOT NULL` |
| `project_key` | Jira 프로젝트 키 | `NOT NULL`, `VARCHAR(64)` |
| `issue_key` | Jira 이슈 키 | `NOT NULL`, `VARCHAR(64)` |
| `event_type` | `jira:issue_updated` 등 원본 이벤트 이름 | `NOT NULL`, `VARCHAR(64)` |
| `change_field` | 변경된 필드. changelog가 없으면 null | `VARCHAR(128)`, nullable |
| `occurred_at` | Jira 이벤트 발생 시각 | `NOT NULL` |

- 활동 피드 조회를 위해 `(owner_id, project_key, occurred_at)` 복합 인덱스를 둔다.

### notion_connection

Notion 연동은 `external_oauth_tokens`를 쓰지 않고 **별도 테이블**을 사용한다.
워크스페이스·Bot 등 Notion 고유 필드를 함께 보관하기 때문이다.

| 컬럼 | 비즈니스 의미 | 제약 |
|---|---|---|
| `service_user_id` | 서비스 사용자당 Notion 연결 1개. 재연동 시 같은 row를 갱신한다 | `uk_notion_connection_service_user` |
| `access_token_ciphertext` | 암호화된 AT. AAD가 `access-token`으로 고정 | `NOT NULL`, `VARCHAR(2048)` |
| `refresh_token_ciphertext` | 암호화된 RT. **nullable** — Notion이 RT를 주지 않는 경우가 있다. AAD가 `refresh-token` | `VARCHAR(2048)` |
| `status` | `ACTIVE` 또는 `REAUTH_REQUIRED`. 후속 API 호출 가능 여부 | `NOT NULL`, `EnumType.STRING` |
| `duplicated_template_id` | 템플릿 복제 연동 시 사용 | nullable |

- 암호화 저장 형식은 `v1.{URL-safe Base64 IV}.{URL-safe Base64 암호문}`이며
  **목적별 AAD**가 적용된다. 두 토큰 컬럼의 암호문을 서로 바꿔 넣으면 복호화가 실패한다.
- 동시 갱신은 `PESSIMISTIC_WRITE` 행 잠금으로 직렬화한다.
- 연동 흐름은 [`flows/notion-integration.md`](flows/notion-integration.md) 참조.

> 외부 도구 토큰 저장 방식이 두 갈래(`external_oauth_tokens` vs `notion_connection`)로
> 나뉘어 있다. 통합 여부는 미결정 — [`decisions-later.md`](decisions-later.md) 참조.

## Redis 키

RT는 DB가 아니라 Redis에 보관한다 ([ADR-0002](adr/0002-refresh-token-redis-storage.md)).

| 키 | 값 | TTL |
|---|---|---|
| `auth:refresh:{userId}` | 서비스 RT (JWT 문자열) | 14일 (`refresh-token-expiration`) |

- 사용자당 RT 1개. 재발급 시 rotation되며 TTL이 다시 14일로 리셋된다 (sliding).
