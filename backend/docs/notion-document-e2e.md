# Notion document creation E2E verification

## Execution record

- Executed: 2026-08-02T16:53:38+09:00
- Environment: local Windows development workspace; no configured live Notion E2E environment.
- Tested commit: `d0b151d4f5790f8d31fd20a8dd4226027d23a00a`

## Automated verification

| Command | Result |
| --- | --- |
| `./gradlew.bat test --rerun-tasks --tests '*NotionDocument*' --tests '*RestClientNotionApiClientTest' --tests '*NotionApiServiceTest' --console=plain` | `BUILD SUCCESSFUL` (exit 0; 41 seconds) |
| `./gradlew.bat cleanTest test --no-daemon --max-workers=1 --console=plain` | `BUILD SUCCESSFUL` (exit 0; 918 tests, 0 failures, 0 errors, 0 skipped; 1 minute 50 seconds) |

## Live E2E result

The following required environment variables were absent at execution time: `NOTION_E2E_APP_ACCESS_TOKEN`, `NOTION_E2E_BACKEND_URL`, `NOTION_E2E_WORKSPACE_ID`, `NOTION_E2E_MEMBER_ACCESS_TOKEN`, and `NOTION_E2E_NON_MEMBER_ACCESS_TOKEN`.

| Check | Result |
| --- | --- |
| First creation | NOT EXECUTED — required environment configuration absent |
| Replay with the same idempotency key | NOT EXECUTED — required environment configuration absent |
| New-key creation | NOT EXECUTED — required environment configuration absent |
| Workspace-member creation | NOT EXECUTED — required environment configuration absent |
| Non-member rejection | NOT EXECUTED — required environment configuration absent |

No live request was sent. Therefore, this record does not confirm that exactly one Notion page exists for a replay key, and it records no creation or page identifiers.

## Production rollout gate

Production rollout of document creation is **blocked** until a separate, audited operator
reconciliation workflow is designed, implemented, reviewed, and exercised. That prerequisite must
lock the target creation row while an authorized operator compares durable request evidence with the
actual Notion workspace, records the decision in an audit trail, and applies at most one controlled
terminal or retry-eligible transition.

The prerequisite does not exist today. There is no supported API or approved operator procedure for
recovering a `RECONCILIATION_REQUIRED` document creation, and manual direct database mutation is
prohibited. The current endpoint therefore preserves that state and returns a conflict; it must not be
enabled for production traffic until the locked reconciliation workflow is available.

## Safe rerun procedure

1. Configure an isolated test workspace with an ACTIVE Notion database mapping and a saved template.
2. Provide the five required values only as environment variables listed above; never print them.
3. Generate a unique idempotency key, POST `{"purpose":"MEETING"}` twice to `$env:NOTION_E2E_BACKEND_URL/api/workspaces/$env:NOTION_E2E_WORKSPACE_ID/integrations/notion/documents` with the app token and that key, then verify `replayed` is `false` then `true` and both responses retain the same creation and page IDs.
4. Repeat with a new key and confirm different creation and page IDs; repeat with the member token and confirm creation; repeat with the non-member token and confirm `403` with no creation or page.
5. Inspect the test workspace to confirm the replay key created exactly one page and that its Markdown, title, and Seoul date match the saved template. Record only redacted last-six-character identifiers.

No token, full provider identifier, or provider response body is recorded in this document.
