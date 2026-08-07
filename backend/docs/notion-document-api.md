# Notion document creation API

## Contract

`POST /api/workspaces/{workspaceId}/integrations/notion/documents` creates one Notion page from the active database mapping and stored Markdown template for the requested purpose. A valid `Authorization: Bearer <access-token>` is required. Both `OWNER` and `MEMBER` workspace members may call the endpoint; a user who is not a member is forbidden.

The request also requires `Idempotency-Key`. The server trims this value and rejects an empty key or a key longer than 128 characters. A client must reuse a key only for the same logical request: the same workspace and the same `purpose`. Reusing it with another purpose is a conflict. The current active mapping and its matching template are validated before the idempotency claim, so they remain required even when the key already has a stored outcome.

```http
POST /api/workspaces/10/integrations/notion/documents
Authorization: Bearer <access-token>
Idempotency-Key: meeting-2026-08-02-001
Content-Type: application/json

{
  "purpose": "MEETING"
}
```

`purpose` is required and accepts exactly these values. The title-property name is selected from the authoritative `NotionDatabasePurpose` definition, never hard-coded by the caller.

| Purpose | Notion title property |
|---|---|
| `MEETING` | `회의명` |
| `DAILY_SCRUM` | `스크럼 제목` |
| `DECISION` | `결정 사항` |
| `TROUBLESHOOTING` | `이슈명` |

## Successful responses

The first completed request returns `201 Created` and `replayed: false`.

```json
{
  "success": true,
  "status": 201,
  "message": "Created",
  "data": { "creationId": 100, "purpose": "MEETING", "title": "주간 회의록 - 2026-08-02", "status": "COMPLETED", "notionPageId": "page-1", "url": "https://www.notion.so/page-1", "replayed": false },
  "timestamp": "2026-08-02T00:00:00Z"
}
```

A completed request made again with the same workspace, purpose, and idempotency key returns `200 OK` after the current active mapping and matching template preconditions pass; it does not send another request to Notion. If either precondition is missing, inactive, or mismatched, the request returns `409` before the stored completion can replay.

```json
{
  "success": true,
  "status": 200,
  "message": "OK",
  "data": { "creationId": 100, "purpose": "MEETING", "title": "주간 회의록 - 2026-08-02", "status": "COMPLETED", "notionPageId": "page-1", "url": "https://www.notion.so/page-1", "replayed": true },
  "timestamp": "2026-08-02T00:01:00Z"
}
```

The title is computed as `<stored template title> - yyyy-MM-dd` using the date in `Asia/Seoul`. The template's stored Markdown is sent directly to Notion as `markdown`: it is not trimmed, rendered into blocks, or reconstructed by this endpoint.

## Failures and retry behavior

Errors use the shared error-response envelope. The public message is intentionally stable and does not expose Notion response bodies or credentials.

| HTTP | When it is returned | Client action |
|---:|---|---|
| `400` | Missing/invalid `Idempotency-Key`, malformed JSON, or missing/invalid `purpose` | Correct the request and use an appropriate key. |
| `401` | Missing, expired, or invalid bearer token | Authenticate again; do not treat this as a provider retry. |
| `403` | Authenticated user is not an `OWNER` or `MEMBER` of the workspace | Request workspace membership. |
| `409` | No current active mapping or matching template (including for an existing key), same key while processing, purpose mismatch for the same key, reconciliation-required key, or Notion reauthentication required | Restore the current configuration or resolve the stated precondition; keep the existing key when checking its stored outcome. |
| `502` | Notion conclusively rejects creation (for example 400, 403, or 404) | The record is `FAILED`; retrying the same logical request may claim it again. |
| `503` | Rate limit exhausted, provider/network/invalid-response uncertainty, or other unclassified provider outcome | Do not blindly create a new key. An uncertain result becomes `RECONCILIATION_REQUIRED`. |

A `PROCESSING` row owns a fixed 10-minute lease, measured from its `updatedAt`. The boundary is active at exactly 10 minutes; only a later request observes expiry. While the lease is active, the same key returns `409` and no duplicate Notion POST is issued. Once expired, the server marks the record `RECONCILIATION_REQUIRED` rather than retrying automatically, because the original provider request may already have created a page. `COMPLETED` rows replay only after current mapping/template validation; `FAILED` rows may retry only for the same purpose; reconciliation-required rows remain conflicts until an operational reconciliation process resolves them.

## Operational invariants

- Idempotency uniqueness is `(workspace_id, idempotency_key)`, not a global key namespace.
- `workspace_id`, `requested_by_user_id`, `database_mapping_id`, and `template_setting_id` are scalar snapshot IDs. The logical ERD lines are not physical JPA foreign keys.
- The persisted mapping ID, template ID, title, and requester are snapshots of the provider attempt; later configuration changes do not rewrite that evidence.
- The remote Notion call is outside the short database transactions. A completed HTTP response is returned only after the Notion page ID and URL are durably stored.
