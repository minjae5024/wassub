# Notion 통합 API 5일 전체 관통형 설계

## 목표

백엔드 개발자 1명이 2026년 7월 27일부터 7월 31일까지 기존 Notion OAuth 및 연결 관리 기능 위에 리소스 검색, 등록, Mapping, 문서 조회, 수동 동기화, 기본 Data Source 생성, Draft 발행, Property 수정, Webhook 수신, 전체 E2E 검증을 연결한다.

이번 주 완료 기준은 모든 운영 고도화를 끝내는 것이 아니라 아래 핵심 흐름이 실제 Notion Workspace를 대상으로 한 번 끝까지 성공하는 것이다.

```text
OAuth 연결
→ Page·Data Source 검색
→ 리소스 등록과 Property Mapping
→ 문서 조회와 수동 동기화
→ Draft 작성
→ Notion Page 발행
→ Property 수정
→ Webhook 수신과 변경 반영
→ 최근 변경 조회
```

## 현재 기준선

다음 기능은 이미 구현되어 있으므로 새 범위에서 재구현하지 않는다.

- OAuth 승인 시작과 Callback
- Token 교환, 암호화 저장 및 갱신
- 401 발생 시 Token 갱신 후 재시도
- 연결 진단을 위한 `/v1/users/me` 호출
- 연결 해제와 Token revoke
- OAuth 단위·통합 테스트 및 Postman 가이드

현재 `NotionApiClient`는 `retrieveCurrentBot()`만 제공하므로 리소스 API를 위한 공통 실행 경계와 메서드는 확장해야 한다.

## 범위와 우선순위

### P0: 주간 완료에 필수

- 사용자와 `connectionId` 소유권 검증
- Notion API 공통 설정, 인증, 오류 변환
- Page·Data Source 검색 및 상세 조회
- 리소스 등록과 Property Mapping 검증·저장
- Data Source 문서 목록, Page 상세 및 Markdown 조회
- FULL 수동 동기화
- 기본 Data Source 비동기 생성과 Job 조회
- Draft CRUD 및 Notion Page 발행
- Mapping 기반 Property 수정
- Webhook 검증, 중복 방지 및 최신 데이터 재조회
- 전체 정상 흐름 E2E 1개
- Postman Collection과 구현 차이 문서

### P1: 시간이 허용되면 포함

- INCREMENTAL 수동 동기화
- Block 계층 재귀 조회
- Preview 생성 품질 개선
- Webhook 이벤트 종류 확대
- 부분 성공 Job 상태와 단계별 실패 원인

### 후속 범위

- 자동 재시도와 Dead Letter 처리
- Job 취소와 재개
- Webhook 상세 모니터링 대시보드
- 대량 리소스 성능 최적화
- 모든 Notion Block 및 Property 종류 지원
- 정교한 장애 복구 자동화

## 아키텍처

기존 `notion` 패키지의 Controller, Service, Client, Domain, Repository 경계를 유지한다. 외부 HTTP 호출은 `NotionApiClient` 구현체로 집중시키고 각 기능 Service가 Client와 Repository를 조합한다. Notion 원본 응답은 Controller까지 노출하지 않고 서비스 DTO로 변환한다.

리소스 등록, Mapping, Draft, Job, 변경 이벤트는 로컬 DB에 저장한다. 비동기 동작은 하나의 공통 `NotionJob` 모델을 사용하며 기본 Data Source 생성, 수동 동기화, Draft 발행이 같은 상태 전이를 공유한다.

```text
Controller
  → 소유권 검증 Service
  → 기능별 Service
      ├─ NotionApiClient
      ├─ RegisteredResource Repository
      ├─ Mapping Repository
      ├─ Draft Repository
      ├─ Job Repository
      └─ ChangeEvent Repository
```

## 주요 모델

### NotionRegisteredResource

- 사용자 연결과 Notion Page 또는 Data Source의 관계를 저장한다.
- 동일 연결과 동일 Notion 리소스의 중복 등록을 금지한다.
- `usageType`, `status`, `syncStatus`, `lastSyncedAt`을 가진다.

### NotionPropertyMapping

- 서비스 필드와 Notion Property ID·Type의 대응을 저장한다.
- 저장 전에 현재 Data Source Schema와 비교한다.
- 필수 Mapping 누락, Property 부재, Type 불일치를 거부한다.

### NotionJob

- `RESOURCE_PRESET`, `MANUAL_SYNC`, `DRAFT_PUBLISH` 작업을 표현한다.
- 상태는 `QUEUED`, `RUNNING`, `COMPLETED`, `PARTIALLY_COMPLETED`, `FAILED`이다.
- 동일 사용자·작업·Idempotency Key 조합은 기존 Job을 반환한다.

### NotionDraft

- 등록 리소스, 제목, Property 값, Markdown 내용, 상태와 낙관적 잠금용 version을 저장한다.
- 수정 시 `expectedVersion`이 현재 version과 다르면 409로 응답한다.

### NotionChangeEvent

- Webhook 또는 수동 동기화에서 감지한 변경을 저장한다.
- 제공자 event ID에 고유 제약을 두어 중복 처리를 방지한다.

## 데이터 흐름

### 검색과 등록

인증 사용자가 자신의 연결 ID로 검색을 요청하면 Service가 연결 소유권과 Token 상태를 확인하고 `NotionApiClient.search()`를 호출한다. 선택한 리소스를 등록할 때 Notion API로 접근 가능 여부와 현재 Schema를 다시 검증한 뒤 등록 리소스와 Mapping을 저장한다.

### 조회와 동기화

Data Source 등록 리소스는 Query API로 Page 목록을 조회한다. Page 상세와 Markdown은 별도 API로 가져온다. 수동 동기화는 Job을 만들고 최신 Page 메타데이터, Mapping Property, Markdown 요약을 로컬 상태에 반영한다.

### 기본 Data Source 생성

부모 Page와 UsageType을 입력받아 Job을 생성한다. 기본 Property Schema로 Data Source를 만들고 생성 결과를 재조회한 뒤 등록 리소스와 기본 Mapping을 저장한다. 같은 Idempotency Key 요청은 동일 Job을 반환한다.

### Draft와 발행

Draft는 로컬 DB에서 작성·수정한다. 발행 요청은 Job을 만들고 Draft와 Mapping을 검증한 뒤 Notion Page를 생성한다. 생성 결과를 재조회하여 Page ID와 최종 Property를 확인하고 Draft를 `PUBLISHED`로 변경한다.

### Webhook

Webhook은 검증 Token 또는 `X-Notion-Signature`를 검증하고 event ID 중복을 제거한다. Payload는 변경 신호로만 사용하고 실제 Page·Data Source 상태는 `NotionApiClient`로 재조회한다. 지원하지 않는 이벤트는 성공 응답 후 기록만 남긴다.

## 오류 처리

- 입력 형식과 Mapping 검증 실패: 400 `INVALID_REQUEST`
- 인증 또는 Token 만료: 401 `NOTION_CONNECTION_ACTION_REQUIRED`
- 다른 사용자의 연결·등록 리소스 접근: 403 `FORBIDDEN`
- Notion 접근 불가 또는 미공유 리소스: 404 `NOTION_RESOURCE_INACCESSIBLE`
- Draft version 충돌: 409 `CONCURRENT_MODIFICATION`
- 중복 등록: 409 `NOTION_RESOURCE_ALREADY_REGISTERED`
- Notion Rate Limit: 429 `RATE_LIMITED`
- Notion 5xx 또는 잘못된 응답: 502 `NOTION_API_ERROR`

Access Token, Refresh Token, Authorization Code, Webhook 검증 Token은 응답과 로그에 기록하지 않는다. Notion `request_id`와 서비스 `requestId`는 함께 추적할 수 있게 기록한다.

## 테스트 전략

각 기능은 실패하는 테스트를 먼저 작성하고 최소 구현으로 통과시킨다.

- Domain 단위 테스트: 상태 전이, version 충돌, Mapping 호환성, 중복 판정
- Service 단위 테스트: 소유권, Client·Repository 조합, Job 결과
- Client 계약 테스트: 정상 응답과 400/401/403/404/409/429/5xx/timeout
- Controller 테스트: 요청 검증, 상태 코드와 서비스 오류 응답
- Repository 테스트: 고유 제약과 사용자 격리
- 통합 테스트: 검색부터 Webhook 변경 조회까지 핵심 정상 흐름 1개
- 실제 API Smoke Test: 개인 검증 Workspace에서 검색, 조회, 생성, 수정, 발행 수행

## 5일 일정

### 7월 27일 — 공통 Client와 검색

- 공통 오류 응답과 `request_id` 처리
- `search`, `retrievePage`, `retrieveDataSource` Client 구현
- 리소스 검색, URL·ID resolve, 상세 조회 API
- Client 계약 테스트와 검색 통합 테스트

### 7월 28일 — 등록과 Mapping

- 등록 리소스와 Mapping Migration·도메인 모델
- 등록 리소스 CRUD
- Mapping 후보 계산, 검증과 저장
- 소유권·중복·Schema 불일치 테스트

### 7월 29일 — 조회·동기화와 기본 생성

- 공통 Job 모델과 Idempotency 처리
- Data Source 문서 목록, Page 상세와 Markdown 조회
- FULL 수동 동기화
- UsageType별 기본 Data Source 생성, 자동 등록과 Mapping
- Job 상태와 실패 처리 테스트

### 7월 30일 — Draft와 발행

- Draft 모델과 CRUD
- version 충돌 처리
- Workspace 사용자와 Template 목록 조회
- Draft 발행 Job, 결과 재조회와 Draft 상태 변경
- Mapping 기반 Property 수정
- Draft 작성부터 발행까지 통합 테스트

### 7월 31일 — Webhook과 전체 검증

- Webhook 검증, 서명과 event ID 중복 방지
- Page·Data Source 이벤트별 최신 상태 재조회
- 최근 변경 저장과 조회
- 전체 E2E 정상 흐름
- Postman Collection, 구현 차이와 운영 제한 문서

## 완료 조건

- 명세에 정의된 P0 API가 호출 가능하다.
- 다른 사용자의 연결과 등록 리소스에 접근할 수 없다.
- Notion Token과 Webhook Secret이 응답과 로그에 노출되지 않는다.
- 검색부터 최근 변경 조회까지 전체 정상 흐름 E2E가 통과한다.
- 전체 Gradle 테스트가 통과한다.
- 실제 Notion 검증 Workspace에서 검색, 등록, 조회, 발행, 수정이 성공한다.
- 미완료 P1 항목은 구현 완료로 표시하지 않고 후속 Jira 항목으로 분리한다.
