# 006. Notion 연동 API와 화면 경계

## Status

Accepted

## Context

Notion 연동은 OAuth 연결, 공용 페이지 분류, 기본 Database 생성, purpose별 로컬 Markdown 템플릿, 문서 생성과 페이지 Markdown 조회를 포함한다. 모든 공개 API가 구현되어 프론트 목업을 실제 Workspace API로 교체할 수 있게 됐다. Notion provider 응답과 로컬 설정 상태는 서로 다른 시점의 정보일 수 있으며, 외부 생성 요청은 결과 불명 상태를 만들 수 있다.

## Decision

- 첫 번째 활성 SSAGY 워크스페이스 하나를 사용한다.
- 모든 MEMBER는 페이지·Database 상태·템플릿·Markdown을 조회하고, 공지사항·즐겨찾기·템플릿을 변경하며 문서를 생성한다.
- OWNER만 OAuth 연결·재연결·해제와 Database 생성을 수행한다.
- 페이지 조회와 등록 페이지 조회는 `pageId`, `title`, `url`, 문자열 `icon`, `lastEditedTime`, `favorite`, `important`를 가진 동일 모델로 변환한다.
- `IMPORTANT`는 화면에서 `공지사항`, `FAVORITE`는 `즐겨찾기`로 표시한다.
- 공지사항은 Workspace 공용이고 즐겨찾기는 현재 인증 사용자의 개인 설정이다. 사용자 ID는 요청에 포함하지 않는다.
- 페이지 preference 변경은 `favorite` 또는 `important` 중 하나의 필드만 전송해 두 분류를 독립적으로 변경한다.
- Database 부모 페이지는 OWNER가 접근 가능한 일반 페이지 목록에서 선택한다.
- 템플릿 설정과 문서 생성은 목적별 Database 상태가 `ACTIVE`일 때만 활성화한다.
- 템플릿은 `(workspaceId, purpose)`별 하나이며 네 purpose를 독립된 설정 슬롯으로 표시한다.
- 문서 생성 요청은 `purpose`와 최대 128자의 `Idempotency-Key`만 사용한다. 한 논리 요청의 명시적 재시도에는 같은 key를 유지하며 `503`에 새 key로 자동 재시도하지 않는다.
- 생성 성공 후 브라우저 popup을 열지 않고 사용자가 선택할 수 있는 Notion 링크를 제공한다.
- 페이지 Markdown은 백엔드 API 응답을 프론트에서 sanitize한 뒤 렌더링한다. Notion 내부 파일 참조는 직접 열지 않는다.
- 연결 해제 성공 시 템플릿, Database 매핑, 페이지 분류와 연결은 삭제되고 문서 생성 이력은 보존된다고 안내한다.
- 같은 Notion Workspace 재연결은 설정을 보존하고, 다른 Workspace 재연결은 기존 파생 설정을 삭제한다.
- 진단 API와 제거 예정인 Database registered API에는 신규 의존하지 않는다.

## Rationale

- 백엔드의 최종 공개 계약과 프론트 권한·상태 표시를 일치시킨다.
- 개인 즐겨찾기와 공용 공지사항의 범위를 분리해 한 사용자의 즐겨찾기가 다른 사용자에게 노출되거나 공지사항 변경에 영향을 주지 않게 한다.
- Database 준비 전 템플릿 저장 또는 문서 생성을 막아 예측 가능한 `409`를 사전에 줄인다.
- 외부 POST 결과 불명 상황에서 중복 Notion 페이지 생성을 방지한다.
- Notion 자격 증명과 내부 파일 참조가 브라우저에 노출되는 것을 방지한다.

## Alternatives Considered

- Database 부모 페이지 자동 선택: 최종 API가 명시적 `parentPageId`를 요구하고 잘못된 위치에 팀 문서를 만들 위험이 있어 제외했다.
- purpose별 여러 템플릿: 백엔드 upsert와 일치하지 않아 제외했다.
- Markdown 및 Database 메모리 목업 유지: 실제 공개 API가 준비되어 제거했다.
- 연결 해제 후 파생 설정 보존: 최종 백엔드 삭제 계약과 달라 제외했다.
- 즐겨찾기와 공지사항을 하나의 공용 상태로 교체: 개인 즐겨찾기 계약과 단일 필드 preference 변경을 위반해 제외했다.
- API 완료 후 `window.open`: popup 차단 가능성이 있어 성공 링크 제공으로 대체했다.

## Agent Guidance

- Notion API 응답은 `src/features/notion/api/`에서 런타임 검증하고 화면 컴포넌트는 provider 원본을 직접 해석하지 않는다.
- `truncated=true`는 추가 조회 가능 상태로 취급하지 않고 일부만 표시된다는 안내를 제공한다.
- `RECONCILIATION_REQUIRED`에는 자동 재시도 기능을 추가하지 않는다.
- 문서 생성 `503` 후 새 idempotency key를 자동 발급하지 않는다.
- OAuth 연결 관리와 Database 생성은 UI 노출 제어와 별개로 백엔드 OWNER 인가를 필수로 유지한다.
- 사용자 또는 Workspace가 변경되면 등록 페이지를 다시 조회하고 이전 개인 즐겨찾기 상태를 재사용하지 않는다.
- `file://` 형태의 Notion 내부 참조를 브라우저 링크나 이미지 주소로 사용하지 않는다.
