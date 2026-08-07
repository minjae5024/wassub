# ADR-0008: Notion Database 생성 결과 불확실성 처리

- 상태: 폐기 — Workspace 기준 현재 계획으로 대체
- 일자: 2026-07-29
- 관련 티켓: S15P11A502-146
- 선행 결정: ADR-0007

> **Superseded (2026-07-31):** 결과 불확실성 원칙은 현재 구현에 흡수되었지만, 이 문서의
> NotionTeam 소유 모델과 독립 계약은 더 이상 권위 있는 기준이 아니다. 현재 소유·초기화 결정은
> [ADR-0009](0009-notion-workspace-owned-shared-connection.md),
> [ADR-0010](0010-reset-legacy-notion-team-data.md), 최종 구현은
> [현재 계획](../superpowers/plans/2026-07-31-notion-document-creation.md)을 따른다.
> 아래 내용은 이력으로만 보존한다.

## 배경

Notion의 Database 생성 요청이 실제로 성공했더라도 응답 수신이나 역직렬화가 실패할 수 있다. 이때 `databaseId`가 없다는 이유만으로 생성 요청을 다시 보내면 동일한 Database가 중복 생성될 수 있다. 또한 네 목적을 한 번에 `CREATING`으로 선점하면 프로세스 중단 후 사용하지 않은 매핑까지 복구할 수 없다.

## 결정

안전성을 우선하여 자동 재생성이 가능한 실패와 원격 결과를 확인할 수 없는 실패를 분리한다.

1. 매핑 상태를 `PENDING`, `CREATING`, `ACTIVE`, `FAILED`, `RECONCILIATION_REQUIRED`로 관리한다.
2. `prepare`는 누락된 매핑을 `PENDING`으로만 저장한다. 각 목적은 실제 외부 호출 직전에 짧은 트랜잭션으로 `CREATING`을 선점한다.
3. `CREATING`의 `updatedAt`을 선점 시각으로 사용하고 유효 시간은 10분으로 고정한다.
4. 10분 이내의 `CREATING`이 있으면 동시 실행으로 보고 409를 반환한다.
5. 만료된 `CREATING`에 `databaseId`가 있으면 생성 요청을 반복하지 않고 조회 단계부터 재개한다.
6. 만료된 `CREATING`에 `databaseId`가 없으면 `RECONCILIATION_REQUIRED`로 전환한다. 서버 중단 시 실제 POST 전인지 후인지 판별할 수 없으므로 자동 생성은 금지한다.
7. 생성 호출 중 `NETWORK_ERROR`, `PROVIDER_UNAVAILABLE`, `INVALID_RESPONSE`, `UNKNOWN_PROVIDER_ERROR`가 발생하면 `CREATE_OUTCOME_UNKNOWN`으로 기록하고 `RECONCILIATION_REQUIRED`로 전환한다.
8. 4xx 등 생성이 수행되지 않았다고 확정할 수 있는 실패는 기존 `FAILED`로 기록하여 다음 요청에서 재시도할 수 있다.
9. `RECONCILIATION_REQUIRED` 항목은 응답에서 `FAILED / CREATE_OUTCOME_UNKNOWN`으로 반환하되 다른 `PENDING`, `FAILED`, `ACTIVE` 목적은 계속 처리한다. 현재 범위에서는 자동 조정이나 수동 매핑 API를 추가하지 않는다.
10. 기존 `databaseId`로 조회부터 재개해 성공한 항목은 `EXISTING`으로 집계한다. 이번 요청에서 POST로 생성한 항목만 `CREATED`로 집계한다.

## 처리 흐름

```text
prepare
  -> 누락 매핑 PENDING 생성
  -> 유효한 CREATING 존재 시 409
  -> 만료 CREATING + databaseId 있음: 조회 재개 가능 상태로 복구
  -> 만료 CREATING + databaseId 없음: RECONCILIATION_REQUIRED

목적별 순차 처리
  -> ACTIVE: EXISTING
  -> RECONCILIATION_REQUIRED: FAILED 응답 후 다음 목적 처리
  -> PENDING/FAILED: CREATING 선점
  -> databaseId 없음: POST 생성
       -> 확정 실패: FAILED
       -> 결과 불확실: RECONCILIATION_REQUIRED, 자동 POST 금지
       -> 성공: databaseId 즉시 저장
  -> databaseId 있음: 조회부터 재개
  -> 활성화 성공: 신규 POST 여부에 따라 CREATED 또는 EXISTING
```

## 핵심 검증

- 생성 성공 후 응답 유실을 모사했을 때 다음 요청에서 두 번째 POST가 발생하지 않는다.
- 선점 직후 중단된 매핑은 10분 전에는 409이고, 만료 후에는 `RECONCILIATION_REQUIRED`가 된다.
- `databaseId` 저장 후 중단된 매핑은 만료 후 조회부터 재개한다.
- 처리하지 않은 다른 목적은 `PENDING`에 남아 다음 요청에서 정상 처리된다.
- 조회부터 재개한 항목은 `EXISTING`으로 집계된다.

## 후속 범위

Notion에서 생성 결과를 확인한 뒤 매핑을 확정하거나 다시 생성하도록 허용하는 운영자용 조정 API는 별도 티켓으로 분리한다.
