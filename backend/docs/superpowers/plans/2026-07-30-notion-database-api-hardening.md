# Notion Database API Hardening Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add persisted database mapping reads and deterministic Notion bad-request handling to branch 146.

**Architecture:** A read-only query service authorizes membership and maps repository entities to the existing item response. Provider HTTP 400 receives a dedicated failure enum propagated through bootstrap state handling.

**Tech Stack:** Java 21, Spring Boot, Spring MVC, Spring Data JPA, JUnit 5, Mockito

## Global Constraints

- Do not modify authentication, OAuth, token, or general security behavior.
- Do not merge or rebase `develop`.
- Do not add document creation, existing-database discovery/mapping, manual reconciliation, or ACTIVE diagnosis.
- Preserve the existing POST bootstrap contract.
- Run only focused Notion database/client tests.

---

### Task 1: Database mapping query and deterministic bad-request classification

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/database/controller/NotionDatabaseController.java`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/database/service/NotionDatabaseQueryService.java`
- Modify: database repository, status/failure mapping, and Notion client exception classification files as required
- Test: focused database controller/query/bootstrap and RestClient tests

**Interfaces:**
- Produces: `GET /api/notion/teams/{notionTeamId}/databases`
- Produces: `List<NotionDatabaseItemResponse> NotionDatabaseQueryService.list(Long userId, Long notionTeamId)`
- Produces: deterministic `BAD_REQUEST` classification for Notion HTTP 400

- [ ] **Step 1: Write focused failing tests**

Cover MEMBER authorization and persisted response mapping, empty pre-bootstrap result, controller GET delegation/JSON, HTTP 400 classification, and bootstrap transition to retryable `FAILED` rather than `RECONCILIATION_REQUIRED`.

- [ ] **Step 2: Run the focused tests and confirm expected failures**

Run only the named test classes changed in Step 1.

- [ ] **Step 3: Implement the minimal API and failure mapping**

Reuse `NotionDatabaseItemResponse`; avoid provider calls in the GET path and preserve POST behavior.

- [ ] **Step 4: Re-run the same focused tests**

Expected: all selected tests pass with zero failures.

- [ ] **Step 5: Commit**

Commit only branch-146 implementation, tests, and these planning documents.
