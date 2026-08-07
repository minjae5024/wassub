# ADR-0010: Legacy NotionTeam 데이터는 Workspace 전환 시 초기화한다

- 상태: 승인
- 결정일: 2026-07-31
- 관련: [ADR-0009](0009-notion-workspace-owned-shared-connection.md), [ERD](../ERD.md), 이슈 S15P11A502-152

## 문제

Notion 페이지·Database·템플릿과 OAuth 연결의 소유 기준을 `NotionTeam`에서 서비스
`Workspace`로 전환한다. `NotionPagePreference`만 보더라도 non-null 소유 컬럼이
`notion_team_id`에서 `workspace_id`로 바뀐다. 운영 환경의 `ddl-auto=update`는 기존 행의
소유자를 추론할 수 없고, non-null 컬럼과 unique key 변경을 안전하게 수행하는 데이터
마이그레이션 도구도 아니다.

`NotionTeam`과 `Workspace` 사이에는 기존 데이터를 자동으로 대응시킬 직접 관계가 없다.
잘못 추론한 매핑은 다른 팀의 Notion 페이지, Database, 템플릿 또는 토큰을 노출할 수 있다.
따라서 최종 Workspace 코드가 기동되기 전에 legacy 스키마를 어떻게 전환할지 명시해야 한다.

## 고려한 선택지

### 자동 매핑

이름, 멤버 또는 외부 Notion workspace ID를 근거로 `NotionTeam`을 `Workspace`에 대응시켜
기존 행을 이관한다. 사용자의 재설정 비용은 작지만 일대일 관계를 보장할 키가 없어 오매핑과
교차 Workspace 데이터 노출 위험이 가장 크다.

### Dual-read

일정 기간 기존 `notion_team_id`와 신규 `workspace_id`를 함께 읽고 쓰며 점진적으로 전환한다.
서비스 중단을 줄일 수 있지만 두 권한 모델과 스키마를 동시에 유지해야 한다. 충돌 해결,
삭제, 재연결 규칙이 복잡해지고 임시 코드가 운영 데이터 경계를 오래 지배한다.

### Clean reset

기존 Notion 관련 리소스와 연결 테이블을 한 번 삭제하고 Workspace 기반 JPA 모델로 새로
생성한다. 기존 페이지 분류와 Database·템플릿 설정은 잃지만 소유자를 추측하지 않으며,
OWNER 재연결을 통해 올바른 Workspace 경계에서 모든 상태를 다시 만든다.

## 트레이드오프

Clean reset은 배포 절차가 단순하고 권한 경계가 명확하며 legacy 스키마를 남기지 않는다.
반면 기존 Notion 설정과 연결은 복구되지 않으므로 사전 백업, 서비스 중지, OWNER 재연결과
네 개 용도 Database 및 템플릿 재생성이 필요하다. 이 데이터 손실은 사용자에게 고지된
의도적인 전환 비용이다.

## 결정

Legacy NotionTeam 데이터는 자동 매핑하거나 dual-read하지 않고 clean reset한다. 수동 실행
전용 [`2026-07-31-reset-notion-to-workspace.sql`](../../db/manual/2026-07-31-reset-notion-to-workspace.sql)을
사용해 의존 리소스, NotionTeam 멤버십과 팀, OAuth 연결을 transaction 안에서 삭제한다.
스크립트는 애플리케이션 startup/init에 연결하지 않으며 배포 담당자가 한 번만 실행한다.

## 이유

- `NotionTeam`과 `Workspace`를 안전하게 연결할 기준이 없다.
- 잘못된 자동 이관은 설정 손실보다 심각한 교차 Workspace 데이터 노출을 만들 수 있다.
- 사용자가 legacy 데이터 보존보다 깨끗한 Workspace 전환을 선택했다.
- OWNER가 OAuth를 다시 연결하면 신규 리소스를 올바른 Workspace 소유로 재생성할 수 있다.

## 배포 순서

1. 운영 DB를 백업하고 복구 가능 여부를 확인한다.
2. 애플리케이션을 중지해 legacy 테이블에 새 쓰기가 발생하지 않게 한다.
3. reset 스크립트의 preflight가 현재 schema에서 여섯 DROP 대상
   (`notion_template_settings`, `notion_database_mappings`, `notion_page_preferences`,
   `notion_team_members`, `notion_teams`, `notion_connection`)이 모두 존재하고 각 legacy marker
   (`notion_team_id`, `notion_teams.id`)를 유지하는지 확인한다. 실제 legacy 템플릿 테이블명은
   `notion_templates`가 아니라 `notion_template_settings`다.
4. preflight는 동시에 신규 소유 marker인 resource 테이블의 `workspace_id`와 연결 테이블의
   `service_workspace_id`가 하나도 없어야 통과한다. legacy marker 누락, DROP 대상 누락 또는 신규
   marker 공존은 이미 전환했거나 혼합·부분 전환된 schema이므로 transaction을 즉시 abort한다.
5. 최종 Workspace 코드 배포 직전에 reset 스크립트를 한 번 실행한다. preflight가 실패하면 원인을
   확인하기 전에는 DROP 문을 따로 실행하지 않는다.
6. 최종 Task 4까지 반영된 애플리케이션을 기동해 Workspace 기반 테이블을 생성한다.
7. 각 Workspace OWNER가 Notion OAuth를 다시 연결한다.
8. 문서 용도 네 개의 Database와 필요한 템플릿 설정을 다시 생성한다.

> 이 스크립트는 멱등 reset이 아니다. Workspace 기반 테이블이 다시 생성된 뒤 재실행하면 preflight가
> 실패하는 것이 정상이며, 그 실패가 신규 데이터를 보호한다.

## 재검토 조건

정식 운영에서 삭제할 수 없는 Notion 설정이 생기거나, `NotionTeam`과 `Workspace`를 손실 없이
대응시키는 검증된 영구 키가 도입되면 이 결정을 재검토한다. 그 경우 reset 실행 전에 별도
버전 관리 migration과 검증·rollback 계획을 먼저 승인해야 한다.
