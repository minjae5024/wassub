# Notion Database API Hardening Design

## Scope

Complete the current empty-parent-page bootstrap flow without changing authentication, OAuth, or merging `develop`.

- Add a MEMBER-readable endpoint that returns persisted mappings for all four database purposes after initialization and an empty list before initialization.
- Preserve the existing OWNER-only bootstrap endpoint and response contract.
- Classify Notion HTTP 400 as a deterministic `BAD_REQUEST` failure so it remains retryable instead of entering `RECONCILIATION_REQUIRED`.
- Keep existing-database discovery/mapping, manual reconciliation, ACTIVE resource diagnosis, and document creation out of scope.

## API

`GET /api/notion/teams/{notionTeamId}/databases` returns `ApiResponse<List<NotionDatabaseItemResponse>>`. It checks team membership and performs no Notion provider call. Items use the persisted mapping ID, purpose, title, provider IDs, URL, status, and failure code.

## Verification

Use focused controller, query-service, bootstrap-service, and RestClient tests. Do not run unrelated suites.
