# Notion Markdown Template Settings Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace page-backed template settings with default or custom Markdown settings on branch 151.

**Architecture:** The existing purpose-scoped GET/PUT API remains, while its DTO and entity store Markdown instead of a Notion page reference. The update transaction locks the Notion team row before select-or-create, and malformed request bodies are mapped to HTTP 400 globally.

**Tech Stack:** Java 21, Spring Boot, Spring MVC, Spring Data JPA, JUnit 5, Mockito

## Global Constraints

- Do not modify authentication, OAuth, token, or general security behavior.
- Do not merge or rebase `develop`.
- Sources are exactly `DEFAULT` and `CUSTOM_MARKDOWN`.
- Custom Markdown requires a nonblank title and body; maximum body length is 100,000 characters.
- Store Markdown as a database TEXT value and return it from GET/PUT responses.
- Do not add document creation.
- Run only focused template and malformed-request tests.

---

### Task 1: Markdown template contract, persistence, concurrency, and request errors

**Files:**
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/template/**`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/team/repository/NotionTeamRepository.java`
- Modify: `backend/src/main/java/com/sixmen/backend/global/exception/GlobalExceptionHandler.java`
- Test: focused template and global exception-handler tests

**Interfaces:**
- Consumes: `DEFAULT` or `CUSTOM_MARKDOWN`
- Produces: request/response fields `source`, `title`, `markdownContent`, `usingServiceDefault`
- Produces: a pessimistic team-row lock before first setting creation
- Produces: HTTP 400 for malformed, empty, or unknown-enum JSON request bodies

- [ ] **Step 1: Replace existing expectations with focused failing tests**

Cover default settings, custom Markdown normalization/storage/length validation, GET/PUT JSON, first-write locking, and malformed/empty/unknown-source 400 responses.

- [ ] **Step 2: Run the focused tests and confirm expected failures**

Run only the named test classes changed in Step 1.

- [ ] **Step 3: Implement the minimal domain, DTO, persistence, locking, and exception changes**

Remove page-ID/URL fields and all `NOTION_PAGE` behavior. Do not introduce document creation or Markdown rendering.

- [ ] **Step 4: Re-run the same focused tests**

Expected: all selected tests pass with zero failures.

- [ ] **Step 5: Commit**

Commit only branch-151 implementation, tests, and these planning documents.
