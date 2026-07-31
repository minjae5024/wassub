# ADR-0002: Mattermost Outgoing Webhook을 ai 서버가 아니라 backend가 단일 수신한다

- 상태: 승인
- 결정일: 2026-07-30
- 관련: 이슈 S15P11A502-95, [ADR-0001](0001-standalone-python-service.md)(결정 3을 대체)

## 문맥

[ADR-0001](0001-standalone-python-service.md)의 결정 3은 "Mattermost Outgoing Webhook은 AI 서버가
직접 수신한다. backend를 경유하지 않는다"였다. 실제로 `ai/main.py`가 `POST /mattermost/notice`로
Mattermost webhook을 직접 받아 HMAC 토큰 검증, 봇 자기 메시지·비허용 채널 필터링까지 전부
ai 서버 안에서 수행했다.

이 구조를 리팩터링 계획 단계에서 다시 검토한 결과 다음 문제가 확인됐다
(`mattermost-webhook-confirmed-decisions.md` §2 참고):

- backend에는 이미 `POST /api/mattermost/webhook/outgoing`(토큰 검증 후 로그만 남기는 스텁)이
  존재해, Mattermost outgoing webhook을 받는 지점이 backend 스텁과 ai 서버 두 곳으로
  파편화되어 있었다.
- 채널-웹훅 매핑 레지스트리(팀별 웹훅 사전 프로비저닝 + GUI 등록)를 이미 backend가 갖고 있는데도
  ai 서버가 별도로 `MATTERMOST_ALLOWED_CHANNEL_NAMES` 환경변수로 채널 필터링을 다시 구현하고
  있어 같은 관심사가 두 곳에 나뉘어 있었다.
- ai 서버가 Mattermost의 webhook 토큰·필터링 로직을 알아야 하는 것 자체가, "ai 서버는 backend와
  REST로만 통신하는 순수 AI 어시스턴스 서버"라는 ADR-0001의 원래 취지와 어긋났다.

## 결정

**Mattermost Outgoing Webhook은 backend가 유일한 수신 접점이 된다.** ai 서버는 더 이상
Mattermost를 알지 못한다.

1. `POST /api/mattermost/notices/receive`(backend)가 Mattermost webhook을 수신하고, 토큰
   검증·PENDING 저장·이벤트 발행까지 전담한다.
2. backend는 저장 커밋 이후 `POST /api/v1/notices/analyze`(ai 서버)를 호출해 분석을
   위탁한다. ai 서버는 순수 JSON(`noticeId`/`rawText`/`channelName`)만 받아 GMS를 호출하고,
   결과를 `PATCH /api/ai/notices/{id}`로 반환한다.
3. 봇 자기 메시지·비허용 채널 런타임 필터링은 완전히 제거한다. 채널-웹훅 매핑 레지스트리가
   등록 시점에 in/out 웹훅 동시 등록을 막아 구조적으로 동일한 문제를 해결하므로, 메시지 단위
   필터링이 더 이상 필요하지 않다.
4. ai 서버 `.env`에서 `MATTERMOST_OUTGOING_WEBHOOK_TOKEN`, `MATTERMOST_BOT_USERNAME`,
   `MATTERMOST_ALLOWED_CHANNEL_NAMES`를 제거한다.

상세 계약(엔드포인트 경로, 인증 헤더, 페이로드, 실패 시 상태값 등)은
[`mattermost-webhook-confirmed-decisions.md`](../mattermost-webhook-confirmed-decisions.md) 참조.

## 검토한 대안들

### 현행 유지 (ai 서버가 계속 직접 수신)

- 장점: 이미 동작하는 코드가 있어 변경 비용이 없음.
- 단점: webhook 수신 지점이 backend 스텁과 ai 서버 두 곳으로 파편화된 상태가 계속 남는다.
  채널-웹훅 레지스트리(backend 소유)와 별개로 ai 서버가 자체 채널 필터링을 유지해야 해
  같은 관심사가 두 군데서 따로 관리된다. ai 서버가 Mattermost 관련 인증·필터링을 계속 알아야
  하므로 ADR-0001이 의도한 "순수 AI 어시스턴스 서버" 경계가 흐려진다.
- 기각 사유: 위 문제들이 실제로 구현 중 리뷰에서 드러났고, 지금 바로잡지 않으면 이후 AI
  기능이 늘어날 때마다 같은 파편화가 반복된다.

## 이유

- Mattermost 관련 로직(토큰 검증, 채널-웹훅 레지스트리 조회)을 backend 한 곳에 모으면, 이후
  다른 AI 기능이 추가돼도 각 기능마다 Mattermost 인증·필터링을 다시 구현할 필요가 없다.
- ai 서버가 REST로만 순수 JSON을 받는 경계가 명확해져 ADR-0001이 원래 의도한 "backend와
  REST로만 통신하는 독립 서비스" 원칙에 더 가까워진다.
- 채널-웹훅 레지스트리가 이미 backend에 있으므로, 런타임 필터링 대신 등록 시점 검증으로
  대체하면 별도 인프라 없이 같은 문제(봇 메시지 무한루프, 비허용 채널 오분석)를 해결할 수 있다.

## 결과

- ai 서버의 `POST /mattermost/notice` 엔드포인트, HMAC 토큰 검증, 봇/채널 필터링 코드와
  관련 스키마(`schemas/mattermost.py`)는 전부 삭제됐다.
- ai 서버는 `POST /api/v1/notices/analyze` 하나만 노출하며, 인증은 `X-Internal-Api-Key`
  Depends 함수(`core/security.py`)로 처리한다.
- backend는 `NoticeSavedEvent` + `@TransactionalEventListener(AFTER_COMMIT)` + `@Async`로
  ai 서버 호출을 커밋 이후 비동기로 위탁하고, 호출 자체가 실패하면 `DISPATCH_FAILED`로 전이한다
  (`flows/notice-analysis.md`, `backend/docs/flows/notice-analysis.md` 참고).
- ADR-0001의 나머지 결정(독립 Python/FastAPI 서비스, backend와 REST로만 통신, DB 미보유)은
  그대로 유효하다 — 이 ADR은 결정 3(webhook 직접 수신 주체)만 대체한다.

## 후속 결정

- 없음(리팩터링 시점에 필요했던 미정 사항은 모두 확정됨 —
  [mattermost-webhook-pending-decisions.md](../mattermost-webhook-pending-decisions.md) 참고).
