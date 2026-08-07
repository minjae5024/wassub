# Decisions Later — 미결정 사항

> ADR이 아닌 것들의 거주지. 해결 시 → ADR 승격 또는 항목 삭제.

## 🕐 고도화 백로그 (나중에 할 것)

방향은 합의됐고 시점만 미룬 것. MVP 범위 밖.

| 항목 | 배경 | 우선순위 | 관련 |
|---|---|---|---|
| GMS 실제 연동 검증 | `GMS_API_KEY`에 실제 값이 채워졌다(2026-07-29 기준). 다만 GMS 실호출 자체가 검증됐는지는 아직 확인되지 않았다 — 값이 채워졌다는 것과 실제로 동작을 확인했다는 것은 별개다. Mattermost Outgoing Webhook 실연동(채널 설정, 채널-웹훅 레지스트리 등록)은 backend가 전담하므로 이 서버의 관심사가 아니다([ADR-0002](adr/0002-backend-receives-mattermost-webhook.md)) | P1 | [usage.md](usage.md) |
| AI 서버 Docker화 | 현재 `uv run uvicorn`으로 직접 기동한다. backend는 Docker Compose로 인프라를 관리하는데 AI 서버는 아직 컨테이너 이미지가 없다 | P2 | [adr/0001-standalone-python-service.md](adr/0001-standalone-python-service.md) |
| backend 호출 실패 시 재시도 전략 | 지금은 `httpx` 짧은 재시도(1회) 후 로그만 남기고 포기한다. 실패가 잦아지면 별도 재시도 큐(실패 요청 임시 저장 후 배치 재처리 등) 도입을 검토한다 | P3 | [adr/0001-standalone-python-service.md](adr/0001-standalone-python-service.md), [flows/notice-analysis.md](flows/notice-analysis.md#예외) |
