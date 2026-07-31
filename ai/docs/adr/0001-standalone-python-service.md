# ADR-0001: AI 어시스트를 backend에 내장하지 않고 독립 Python/FastAPI 서비스로 분리

- 상태: 승인 (결정 3은 [ADR-0002](0002-backend-receives-mattermost-webhook.md)로 대체됨)
- 결정일: 2026-07-29
- 관련: 이슈 S15P11A502-95

## 문맥

AI 어시스트의 첫 기능인 공지 분석을 구현하는 중, Swagger를 확인하려고 로컬을 띄우다가
루트의 `merge-file-authors.md`를 통해 **이미 완성된 구현**이 원격 브랜치
`feature/S15P11A502-95-ai-assistant-integration`에 있다는 것을 발견했다. 그 브랜치는
별도 Python 서버가 아니라 **backend(Java) 안에 전부 내장된 구조**였다
(`integration/gms/`에 GMS 게이트웨이 클라이언트, `integration/mattermost/notice/`에
엔티티·리포지토리·서비스·컨트롤러, Mattermost outgoing webhook이 분석 후 채널에 결과를
동기로 재게시).

이 시점에 두 방향 중 하나를 골라야 했다: 이미 동작하는 Java 내장 구현을 그대로 살릴지,
아니면 처음 계획대로 backend/frontend/infra와 별개인 독립 `ai/` 폴더(Python/FastAPI)로
새로 만들지. 이 프로젝트의 AI 어시스트는 공지 분석 하나로 끝나지 않고 이후 Jenkins 빌드
에러 요약, GitLab MR 리뷰 제안 등 여러 기능이 추가될 예정이다
(`backend/docs/project-overview.md`).

## 결정

1. **AI 서버는 backend/frontend/infra와 별개로 독립 실행되는 저장소 루트 `ai/` 폴더
   (Python/FastAPI)로 만든다.** 기존 Java 내장 구현(`integration/gms/`,
   `integration/mattermost/notice/`)은 폐기한다.
2. **backend와는 REST로만 통신한다.** AI 서버는 자체 DB를 갖지 않는다 — 공지 분석
   이력(`NoticeAnalysis`)의 저장·조회는 backend가 전담하고, AI 서버는 분석 결과를
   `POST`/`PATCH`로 반영만 한다.
3. ~~**Mattermost Outgoing Webhook은 AI 서버가 직접 수신한다.** backend를 경유하지 않는다.~~
   **[ADR-0002](0002-backend-receives-mattermost-webhook.md)로 대체됨** — backend가 단일
   수신 접점이 되고, ai 서버는 REST(`POST /api/v1/notices/analyze`)로만 위탁받는다.
4. **옛 Java 구현에서 실제로 검증된 부분은 재사용한다.** GMS 게이트웨이 호출 계약
   (엔드포인트, 인증 헤더, 요청/응답 포맷)과 한국어 분석 프롬프트는 그 구현에서 이미
   동작이 확인된 내용이므로 새로 검증하지 않고 그대로 가져온다. 폐기하는 것은 "Java에
   내장된 구조"이지 "그 구현이 검증한 API 계약"이 아니다.

## 검토한 대안들

### backend(Java)에 내장 (`feature/S15P11A502-95-ai-assistant-integration`의 구조 채택)

- 장점: 이미 한 차례 구현되어 즉시 재사용 가능. 별도 서비스 배포·운영이 필요 없음.
  서비스 간 네트워크 홉이 없어 지연·장애 지점이 하나 줄어듦.
- 단점: AI 기능이 backend 도메인과 강하게 결합돼, 이후 다른 AI 기능을 추가할 때마다
  계속 backend를 건드려야 한다. Python 생태계 대비 Java 쪽은 LLM 관련 라이브러리·패턴이
  상대적으로 얕다. AI 부분만 독립적으로 배포·스케일하기 어렵다.
- 기각 사유: "backend/frontend/infra와 별개로 독립 실행 가능한 `ai/` 폴더"라는 요구사항이
  이미 정해져 있었고, AI 기능이 공지 분석 하나로 끝나지 않을 예정이라 지금 Java에
  결합시키면 다음 기능부터 비용이 커진다.

## 이유

- AI 어시스트는 앞으로 여러 기능(공지 분석, 빌드 에러 요약, MR 리뷰 제안)으로 늘어날
  예정이라, backend 도메인에 얹기보다 독립 서비스로 분리해 두는 편이 기능 추가마다
  backend를 건드리는 결합을 피한다.
- Python/FastAPI가 LLM 연동 생태계(pydantic, httpx 등 경량 조합만으로 충분)에서
  움직이기 더 가볍다.
- 독립 서비스로 두면 AI 기능 장애가 backend/frontend의 다른 기능에 전파되지 않는다.
- 옛 구현이 검증한 GMS 호출 계약과 프롬프트는 재사용해 "이미 확인된 부분을 다시
  확인하는" 비용은 피했다 — 버리는 것은 배치(어디에 두는가)이지 내용(무엇을 호출하는가)이
  아니다.

## 결과

- 서비스가 하나 늘어 배포·기동 절차가 하나 더 생긴다(현재는 Docker화하지 않고
  `uv run uvicorn`으로 직접 기동, [decisions-later.md](../decisions-later.md)).
- backend ↔ AI 서버 통신에 Spring Security 밖의 커스텀 인증(`X-Internal-Api-Key` 헤더,
  `InternalApiKeyFilter`)을 별도로 구현해야 했다.
- AI 서버 → backend 호출이 실패해도(네트워크/타임아웃) 재시도 큐 없이 로그만 남기고
  넘어간다 — 서비스 분리로 생긴 통신 실패 가능성을 감수하는 대신, 별도 인프라
  (메시지 큐 등)를 두지 않는 단순함을 택했다([flows/notice-analysis.md](../flows/notice-analysis.md#예외)).
- 옛 Java 내장 구현(`feature/S15P11A502-95-ai-assistant-integration`)은 폐기되었지만 Git
  히스토리에는 남아 있어, 향후 다른 AI 기능을 추가할 때 GMS 호출 계약을 다시 참고할 수
  있다.

## 후속 결정

- Docker화 여부·시점 → [decisions-later.md](../decisions-later.md)
- backend 호출 실패 시 재시도 큐 도입 여부 → [decisions-later.md](../decisions-later.md)
