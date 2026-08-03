-- 수동 배포 작업 전용 스크립트다. 애플리케이션 startup/init 경로에서 자동 실행하지 않는다.
-- 실행하면 기존 NotionTeam 기반 설정과 연결이 모두 삭제되며 복구하려면 사전 백업이 필요하다.
BEGIN;

-- 재실행으로 Workspace 기반 신규 테이블을 지우지 않도록 legacy schema를 먼저 확인한다.
-- 예외는 현재 transaction을 abort하므로 뒤의 DROP 문은 실행되지 않는다.
DO $preflight$
BEGIN
    -- ponytail: 실제 legacy 템플릿 테이블명은 notion_template_settings다.
    IF EXISTS (
        SELECT 1
        FROM unnest(ARRAY[
            'notion_template_settings',
            'notion_database_mappings',
            'notion_page_preferences',
            'notion_team_members',
            'notion_teams',
            'notion_connection'
        ]) AS expected(table_name)
        WHERE to_regclass(format('%I.%I', current_schema(), expected.table_name)) IS NULL
    ) THEN
        RAISE EXCEPTION 'reset aborted: one or more legacy Notion DROP target tables were not found';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM (VALUES
            ('notion_template_settings', 'notion_team_id'),
            ('notion_database_mappings', 'notion_team_id'),
            ('notion_page_preferences', 'notion_team_id'),
            ('notion_team_members', 'notion_team_id'),
            ('notion_teams', 'id'),
            ('notion_connection', 'notion_team_id')
        ) AS expected(table_name, column_name)
        WHERE NOT EXISTS (
            SELECT 1
            FROM information_schema.columns actual
            WHERE actual.table_schema = current_schema()
              AND actual.table_name = expected.table_name
              AND actual.column_name = expected.column_name
        )
    ) THEN
        RAISE EXCEPTION 'reset aborted: one or more legacy Notion schema markers were not found';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM (VALUES
            ('notion_template_settings', 'workspace_id'),
            ('notion_database_mappings', 'workspace_id'),
            ('notion_page_preferences', 'workspace_id'),
            ('notion_connection', 'service_workspace_id')
        ) AS current_marker(table_name, column_name)
        JOIN information_schema.columns actual
          ON actual.table_schema = current_schema()
         AND actual.table_name = current_marker.table_name
         AND actual.column_name = current_marker.column_name
    ) THEN
        RAISE EXCEPTION 'reset aborted: mixed or partially converted Workspace Notion schema was detected';
    END IF;
END
$preflight$;

-- 참조하는 리소스부터 삭제해 legacy NotionTeam 스키마를 깨끗하게 초기화한다.
DROP TABLE IF EXISTS notion_template_settings CASCADE;
DROP TABLE IF EXISTS notion_database_mappings CASCADE;
DROP TABLE IF EXISTS notion_page_preferences CASCADE;
DROP TABLE IF EXISTS notion_team_members CASCADE;
DROP TABLE IF EXISTS notion_teams CASCADE;

-- 기존 OAuth 연결도 제거해 각 Workspace OWNER가 명시적으로 다시 연결하도록 강제한다.
DROP TABLE IF EXISTS notion_connection CASCADE;

COMMIT;

-- 최종 Task 4의 Workspace 전환 코드까지 배포한 뒤 애플리케이션을 기동하면,
-- JPA가 Workspace 기반 Notion 테이블만 새로 생성한다.
