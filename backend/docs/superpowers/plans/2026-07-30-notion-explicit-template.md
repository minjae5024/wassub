# Explicit Notion Template Settings Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make template settings exist only for user-saved Markdown attached to an ACTIVE Notion database mapping.

**Architecture:** The existing GET/PUT routes remain. Template persistence stores the selected logical database mapping ID, GET returns repository rows only, and PUT resolves and validates the matching ACTIVE mapping before creating or updating the template.

**Tech Stack:** Java 21, Spring Boot, Spring MVC, Spring Data JPA, JUnit 5, Mockito

## Global Constraints

- Do not modify authentication, OAuth, token, or general security behavior.
- Do not merge or rebase `develop` and do not modify branch 146.
- Remove all DEFAULT/CUSTOM_MARKDOWN source and usingServiceDefault concepts.
- GET returns only persisted templates and returns an empty list when none exist.
- Response fields are exactly purpose, databaseMappingId, title, and markdownContent.
- PUT accepts title and markdownContent only and requires an ACTIVE mapping for the same team and purpose.
- Store databaseMappingId as a non-null logical ID, unique per template, without a physical FK.
- Keep Markdown nonblank, TEXT-backed, and limited to 100,000 characters.
- Do not add delete/unset or document creation.
- Run only focused template and malformed-request tests.

---

### Task 1: Explicit template persistence and ACTIVE mapping validation

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/template/**`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/database/repository/NotionDatabaseMappingRepository.java`
- Modify: `backend/docs/ERD.md`
- Modify: `backend/docs/flows/notion-integration.md`
- Test: focused template and request-body tests

**Interfaces:**
- Produces: GET list items `(purpose, databaseMappingId, title, markdownContent)` for persisted settings only
- Produces: PUT request `(title, markdownContent)`
- Consumes: ACTIVE `NotionDatabaseMapping` for the same `(notionTeamId, purpose)`

- [ ] **Step 1: Write focused failing tests**

Cover empty and partial GET lists, databaseMappingId JSON, request without source, ACTIVE mapping save/update, missing and PENDING/CREATING/FAILED/RECONCILIATION_REQUIRED rejection, unique databaseMappingId persistence, validation, lock ordering, and malformed JSON 400.

- [ ] **Step 2: Run focused tests and verify expected RED failures**

Use only changed template/controller/global-handler classes.

- [ ] **Step 3: Implement the minimal domain, DTO, repository, service, and documentation changes**

Remove source/default behavior and delete the unused source enum. Persist databaseMappingId and return repository rows only.

- [ ] **Step 4: Re-run the same focused tests**

Expected: all selected tests pass with zero failures.

- [ ] **Step 5: Commit**

Commit only branch-151 implementation, tests, and synchronized documentation.
