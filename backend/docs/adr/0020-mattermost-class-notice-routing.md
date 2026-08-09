# ADR-0020: 반별 Mattermost 공지는 Workspace.class_number로 라우팅하고, 기존 SSE 인프라를 재사용한다

- 상태: 승인
- 결정일: 2026-08-07
- 관련: [ADR-0009](0009-sse-notification-architecture.md) (SSE 인프라), [ADR-0019](0019-mattermost-user-mapping-by-pairing-code.md) (Mattermost 계정 페어링), 이슈 S15P11A502-157

## 문맥

Mattermost에는 전체공지 채널 1개와 1~7반 채널이 있다. 채널에 공지가 올라오면(outgoing
webhook) 해당 반에 속한 학생들의 대시보드에 실시간으로 표시돼야 한다. "이 사용자가 어느 반인가"를
판단할 기준이 필요하다.

이 프로젝트는 이미 "userId만 주어졌을 때 이 사용자가 속한 워크스페이스가 어디인지" 알아야 하는
코드를 여러 곳에 갖고 있고(Jira 연동 등), **사용자는 실질적으로 워크스페이스 1개에만 속한다**는
전제 위에서 `WorkspaceMemberRepository.findAllByUserId(userId)` + 첫 번째 선택 패턴을 재사용해왔다.
반 소속을 사용자 엔티티에 직접 저장하는 방법도 검토했지만, "최초 참여 워크스페이스 기준으로 한 번
배정되면 안 바뀌는 값"은 워크스페이스 자체의 반 소속을 항상 정확히 반영한다고 보장할 수 없다.

한편 실시간 알림 인프라(`notification/`)는 이미 워크스페이스 단위로 구축돼 있다 — `WorkspaceEvent`
sealed interface + `DashboardEventBus` + `SseEmitterRegistry`가 `workspaceId`를 라우팅 키로 쓴다
(ADR-0009). 반별 공지도 결국 "이 워크스페이스에 알려야 하는가"로 환원할 수 있다면 이 인프라를
그대로 쓸 수 있다.

## 결정

1. **`Workspace.class_number`를 반 소속의 신뢰 소스로 쓴다.** GitLab 프로젝트명(SSAFY 명명 규칙
   `S\d{2}P\d{2}[A-Z]\d{3}`의 트랙 문자 뒤 첫 자리)에서 워크스페이스 생성 시점에 1회 자동 파싱한다
   (`GitLabProjectDiscoveryService.parseClassNumber()`). 파싱에 실패하면(개인 레포 등) null —
   전체공지만 수신한다.
2. **"이 사용자의 반"이 필요한 코드는 기존 전제를 재사용한다.** `findAllByUserId(userId)`로 소속
   워크스페이스를 찾고 그 `classNumber`를 조회한다(`NoticeAnalysisService
   .resolveWorkspaceClassNumber()`). 매번 계산하며 별도로 저장하지 않는다.
3. **`mattermost_team_channels`(반↔채널 매핑, ADR-0019 부속 시드 테이블)로 outgoing webhook을
   반별로 구분한다.** 채널마다 다른 outgoing webhook token을 발급해 해시로 저장하고, 수신 시
   토큰으로 어느 반의 웹훅인지 역조회한다(`MattermostTeamChannelService.resolveByOutgoingToken()`).
   `notice_analyses.class_number`에 수신 시점 값을 스냅샷으로 박아둔다 — 채널-반 매핑이 나중에
   바뀌어도 과거 공지 분류는 보존된다.
4. **SSE 팬아웃은 새 이벤트 타입을 기존 `WorkspaceEvent`에 추가하는 것으로 해결한다.** `notice.posted`
   (`NoticePostedEvent`)를 sealed permits에 추가한다. 공지가 저장되면(`NoticeSavedEvent`) 별도
   리스너(`NoticePostedSseDispatchListener`)가 classNumber로 대상 워크스페이스를 찾아
   (`WorkspaceRepository.findAllByClassNumberAndStatus` / `findAllByStatus`) 워크스페이스마다
   `NoticePostedEvent`를 발행한다. **새 SSE 채널·컨트롤러·프론트 클라이언트를 만들지 않는다** —
   프론트는 이미 `WorkspaceSseProvider`/`useWorkspaceEvent`로 이 워크스페이스 채널을 구독 중이므로
   `notice.posted` 타입만 하나 더 처리하면 된다.
5. **알림 대상 결정은 DB 조회 결과 기준이다.** classNumber가 특정 반이면 그 반의 ACTIVE
   워크스페이스에만, null(전체공지)이면 ACTIVE 워크스페이스 전체에 발행한다. 실제 연결이 없는
   워크스페이스에도 "발행"은 하되 `SseEmitterRegistry`에 구독자가 없으면 그냥 전달만 안 된다.

## 검토한 대안들

### `User`에 반 번호 컬럼을 두고 그걸 신뢰 소스로 쓴다

- 장점: 조회 시 워크스페이스 join이 필요 없다.
- 기각 사유: 사용자가 배정받는 시점(최초 참여 워크스페이스)과 실제로 속한 워크스페이스가 이후
  달라질 수 있는데, 이 컬럼은 최초 배정 이후 갱신할 신호가 없다. `Workspace.class_number`는
  워크스페이스 자체의 속성이라 이런 드리프트가 생기지 않는다.

### 공지 전용 SSE 채널·컨트롤러를 새로 만든다

- 장점: 공지 도메인이 알림 인프라와 완전히 분리된다.
- 기각 사유: `notification/`이 이미 "도구 무관 SSE + 이벤트 버스"로 설계돼 있고(ADR-0009), 새
  이벤트 타입 추가는 `permits`에 한 줄 추가하는 것으로 충분하다. 별도 채널을 만들면 프론트도
  별도 재연결·인증·백오프 로직을 다시 구현해야 한다 — 이미 있는 것을 중복 구현하는 비용이
  얻는 이득(분리)보다 크다.

## 이유

- "사용자당 워크스페이스 1개" 전제는 이미 이 프로젝트 전역에서 검증된 패턴이라, 새로 설계하지
  않고 그대로 가져다 쓸 수 있다.
- SSE 인프라를 sealed interface로 확장 가능하게 설계해 둔 덕분(ADR-0009)에, 반별 공지처럼 전혀
  다른 도메인의 이벤트도 인프라 변경 없이 얹을 수 있었다 — 그 설계가 의도한 사용례다.

## 결과

- 반이 없는(전체공지만 받는) 사용자·워크스페이스도 정상 동작한다 — classNumber null은 항상
  유효한 상태다.
- 워크스페이스 수가 늘어나면 전체공지 발행 시 그만큼 `NoticePostedEvent`를 반복 발행한다.
  현재 규모(SSAFY 1개 기수)에서는 문제되지 않는다 — 늘어나면 별도 최적화가 필요하다.

## 후속 결정

- 없음.
