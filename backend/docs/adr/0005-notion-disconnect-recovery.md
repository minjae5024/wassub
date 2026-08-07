# ADR 0005: Recoverable Notion disconnect

## Status

Accepted

## Context

A provider token revoke can succeed while the subsequent local database delete fails. Treating
disconnect as one transaction keeps database locks open during the provider call and cannot
recover the resulting partially-completed operation safely.

## Decision

Disconnect is a persisted state machine. A normal connection is first marked `DISCONNECTING` in
one transaction. The provider revoke then runs outside a database transaction. A successful revoke
or `TOKEN_REJECTED` is recorded as `REVOKED_PENDING_DELETE` in a second transaction; deletion runs
in a third transaction. A later disconnect request deletes `REVOKED_PENDING_DELETE` directly and
does not decrypt or revoke the token again. A provider failure leaves the connection in
`DISCONNECTING`, which permits a later request to retry revoke.

Only `ACTIVE` connections may supply tokens to Notion API calls or refresh flows. Reconnect uses
the same pessimistic user lock and may not overwrite `DISCONNECTING` or
`REVOKED_PENDING_DELETE`. Each database transition uses a locked lookup without holding a
transaction open for the provider call. Overlapping requests that both observe `DISCONNECTING`
may both retry revoke because its result is uncertain; completion is idempotent, so a caller that
finds the connection already marked or deleted returns successfully.

## Consequences

The operation is recoverable across local-delete failures, and `TOKEN_REJECTED` is idempotently
treated as a completed provider revoke. A disconnected-in-progress connection is unavailable to
normal API and refresh usage. This change intentionally does not add a background scheduler;
automatic recovery of abandoned `DISCONNECTING` connections is deferred work.
