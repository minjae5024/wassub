# Explicit Notion Template Settings Design

## Scope

Template settings represent only user-saved Markdown templates attached to an existing ACTIVE database mapping. There is no service default template and no delete/unset transition in this scope.

## Contract

- `GET /api/notion/teams/{teamId}/templates` returns only persisted templates. No rows means `data: []`.
- Each item contains `purpose`, `databaseMappingId`, `title`, and `markdownContent`.
- `PUT /api/notion/teams/{teamId}/templates/{purpose}` accepts only `title` and `markdownContent`.
- PUT requires OWNER access and an ACTIVE database mapping for the same team and purpose; missing or non-ACTIVE mappings return `409 Conflict`.
- The setting stores the logical `databaseMappingId` without a physical FK and remains unique by `(notionTeamId, purpose)` and by `databaseMappingId`.
- Markdown is trimmed, nonblank, stored as TEXT, and limited to 100,000 characters.

## Out of Scope

Default templates, source enums, delete/unset APIs, document creation, Markdown-to-Notion rendering, authentication/OAuth changes, and develop integration.

## Verification

Focused template domain, repository, service, and controller tests cover empty/partial lists, response fields, ACTIVE mapping validation, invalid mapping states, update behavior, validation, locking, and malformed JSON.
