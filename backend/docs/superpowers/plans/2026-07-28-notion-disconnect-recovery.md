# Notion Disconnect Recovery Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Notion revoke 성공 후 DB 삭제가 실패해도 다음 연결 해제 요청에서 외부 revoke를 반복하지 않고 로컬 연결 삭제를 복구한다.

**Architecture:** 연결 해제를 짧은 DB 트랜잭션과 트랜잭션 밖의 provider 호출로 분리한다. `DISCONNECTING`은 revoke 결과가 불확실한 상태, `REVOKED_PENDING_DELETE`는 revoke 성공 후 로컬 삭제만 남은 상태를 뜻하며, 별도 트랜잭션 서비스가 각 상태를 커밋한다.

**Tech Stack:** Java 21, Spring Boot, Spring Data JPA, JUnit 5, Mockito, AssertJ

## Global Constraints

- 대상 브랜치는 `feature/S15P11A502-77-notion-disconnect`의 최신 원격 HEAD다.
- ADR은 `backend/docs/adr/0005-notion-disconnect-recovery.md`에 작성한다.
- `NotionConnectionStatus`에 `DISCONNECTING`, `REVOKED_PENDING_DELETE`를 추가한다.
- `DISCONNECTING`에서는 revoke를 다시 시도하고, `REVOKED_PENDING_DELETE`에서는 revoke 없이 DB 삭제만 수행한다.
- revoke 성공과 `TOKEN_REJECTED`는 모두 provider 폐기 완료로 처리한다.
- provider revoke 호출 중에는 DB 트랜잭션과 비관적 잠금을 유지하지 않는다.
- revoke 성공 상태 기록과 DB 삭제는 서로 다른 트랜잭션으로 커밋되어야 한다.
- 진행 중인 연결의 token은 진단·refresh 등 후속 Notion API 호출에 사용할 수 없어야 한다.
- 백그라운드 스케줄러는 구현하지 않고 후속 작업으로 ADR에 기록한다.
- 테스트는 변경된 상태 전환과 연결 해제 복구 동작을 증명하는 최소 범위만 추가·실행한다.

---

### Task 1: Recoverable Notion disconnect state machine

**Files:**
- Create: `backend/docs/adr/0005-notion-disconnect-recovery.md`
- Create: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionDisconnectTransactionService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/domain/NotionConnectionStatus.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/domain/NotionConnection.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionConnectionDisconnectService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionAccessTokenService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/service/NotionTokenRefreshService.java`
- Modify: `backend/src/main/java/com/sixmen/backend/integration/notion/config/NotionOAuthCallbackConfiguration.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/domain/NotionConnectionTest.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionConnectionDisconnectServiceTest.java`
- Test: `backend/src/test/java/com/sixmen/backend/integration/notion/service/NotionAccessTokenServiceTest.java`
- Test: 관련 configuration test는 생성자/Bean 변경에 필요한 최소 수정만 한다.

**Interfaces:**
- `NotionConnection`은 연결 해제 시작, revoke 완료, 연결 사용 가능 여부를 상태 전환 메서드로 제공한다.
- `NotionConnectionDisconnectTransactionService`는 잠금 조회와 상태 변경/삭제만 담당하며 각 public 메서드가 짧은 `@Transactional` 경계다.
- `NotionConnectionDisconnectService`는 트랜잭션 annotation 없이 준비 → 복호화/revoke → revoke 완료 기록 → 삭제를 조율한다.

- [ ] **Step 1: Write failing domain and orchestration tests**

  최소 테스트로 다음 계약을 먼저 고정한다.
  - 활성 연결이 `DISCONNECTING`, 이후 `REVOKED_PENDING_DELETE`로 전환된다.
  - 진행 상태의 연결은 access token 사용이 거부된다.
  - 일반 연결 해제는 revoke 후 완료 상태 기록과 삭제를 순서대로 호출한다.
  - `REVOKED_PENDING_DELETE` 재요청은 cipher와 revoke client를 호출하지 않고 삭제만 한다.
  - provider 실패는 완료 상태 기록과 삭제를 호출하지 않고 `DISCONNECTING`을 남긴다.

- [ ] **Step 2: Run focused tests and verify RED**

  Run:
  `cd backend; .\gradlew.bat test --tests '*NotionConnectionTest' --tests '*NotionConnectionDisconnectServiceTest' --tests '*NotionAccessTokenServiceTest' --console=plain --rerun-tasks`

  Expected: 새 상태나 트랜잭션 서비스 API가 없어 컴파일 또는 assertion 실패.

- [ ] **Step 3: Implement the minimal state machine and transaction boundaries**

  별도 transaction service의 준비 결과는 최소한 `ALREADY_DISCONNECTED`, `REVOKE_REQUIRED`, `DELETE_ONLY`를 구분하고, revoke가 필요한 경우 연결 ID와 access token 암호문을 전달한다. 각 상태 변경은 잠금 조회 후 현재 상태를 검증하고, `markRevoked`가 커밋된 다음 별도 호출에서만 삭제한다. 재연결은 진행 상태를 ACTIVE로 덮어쓰지 못하게 한다.

- [ ] **Step 4: Write ADR**

  ADR에 현재 단일 트랜잭션의 실패 창, 두 상태가 필요한 이유, 단계별 트랜잭션 경계, 재시도 규칙, 동시성 영향, `TOKEN_REJECTED` 처리, 스케줄러 후속 작업을 명시한다.

- [ ] **Step 5: Run focused GREEN tests**

  Run:
  `cd backend; .\gradlew.bat test --tests '*NotionConnectionTest' --tests '*NotionConnectionDisconnectServiceTest' --tests '*NotionAccessTokenServiceTest' --tests '*NotionOAuthCallbackConfigurationTest' --console=plain --rerun-tasks`

  Expected: PASS.

- [ ] **Step 6: Run diff verification and commit**

  Run: `git diff --check`

  Commit: `fix: [S15P11A502-77] 연결 해제 실패 복구 상태 추가`
