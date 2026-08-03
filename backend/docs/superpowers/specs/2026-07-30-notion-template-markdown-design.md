# Notion Markdown Template Settings Design

## Scope

Align template settings with the approved flow while leaving document creation to another branch.

- Replace `NOTION_PAGE` with `CUSTOM_MARKDOWN`; keep `DEFAULT`.
- Store one optional custom title and Markdown body per team and database purpose.
- Return saved Markdown from GET so the settings screen can edit it.
- Serialize first-time concurrent PUT requests by locking the owning Notion team before reading or inserting the setting.
- Return HTTP 400 for malformed JSON, empty bodies, and unknown enum values.
- Do not change authentication/OAuth or add document creation.

## Contract

`PUT /api/notion/teams/{teamId}/templates/{purpose}` accepts either `{ "source": "DEFAULT" }` or `{ "source": "CUSTOM_MARKDOWN", "title": "...", "markdownContent": "..." }`. Custom title and Markdown must be nonblank; Markdown is limited to 100,000 characters and stored as TEXT.

`GET /api/notion/teams/{teamId}/templates` continues returning all four purposes, now with `title`, `markdownContent`, and `usingServiceDefault`.

## Deployment Assumption

The `NOTION_PAGE` contract was introduced only by this unmerged feature branch in commit `74203dc`; repository history shows that commit is contained only by the local and remote branch 151 refs, not `origin/develop`. This MR replaces that contract before its first deployment, so no persisted `NOTION_PAGE` rows exist and no data migration is required. If this branch is deployed outside the tracked MR workflow before merge, that assumption must be revisited before rollout.

## Verification

Use focused template controller/domain/repository/service tests plus the narrow global exception-handler test for malformed JSON. The deterministic service test verifies that the pessimistic team-row lock is acquired before the setting lookup/create, while the repository test verifies the unique team-purpose constraint. A threaded H2 first-write test is intentionally omitted because the test profile uses an in-memory `create-drop` database and thread scheduling/lock timing would make it dialect-specific and flaky rather than stronger evidence of the production PostgreSQL ordering contract.
