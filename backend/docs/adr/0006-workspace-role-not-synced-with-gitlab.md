# ADR-0006: 워크스페이스 역할은 GitLab 권한과 동기화하지 않는다

- 상태: 제안
- 결정일: 2026-07-27
- 관련: ADR-0005 (GitLab ID 기반 로그인), 이슈 S15P11A502-84, S15P11A502-85

## 문맥

워크스페이스 생성 시(`WorkspaceSetupService.create`) 최초로 GitLab 프로젝트를 연결한
Maintainer가 WASSUB `OWNER`가 되고, 이후 GitLab 프로젝트 멤버로 발견된 나머지 사용자는
로그인 후 명시적으로 참여하면 `MEMBER`가 된다(`WorkspaceMembershipService.join`).
`workspace_member_candidates`에는 생성 시점 GitLab `access_level` 스냅샷
(`gitlab_access_level`)을 저장하지만, `WorkspaceMember`에는 역할을 바꾸는 메서드가
없다 — 한 번 `OWNER`/`MEMBER`로 만들어지면 그 역할은 고정이다.

GitLab 쪽에서는 이후에도 프로젝트 멤버의 access level이 자유롭게 바뀔 수 있다(예:
Developer가 Maintainer로 승급, Maintainer가 강등). 이 변화를 WASSUB 워크스페이스
역할에 반영할지, 반영한다면 언제·어떻게 반영할지가 결정되지 않은 채로 두면 코드만
보고는 "왜 `gitlab_access_level`을 저장만 하고 안 쓰지?"라는 의문이 남는다.

## 결정

1. **워크스페이스 역할은 참여 시점에 고정된다**: `WorkspaceMember.role`은 생성
   (`owner()`/`member()`) 이후 변경하는 도메인 메서드를 두지 않는다. GitLab 프로젝트의
   access level이 이후에 바뀌어도 이미 생성된 `WorkspaceMember.role`은 자동으로 바뀌지
   않는다.
2. **`gitlab_access_level`은 생성 시점 스냅샷일 뿐이다**: `workspace_member_candidates`에
   저장하지만, 실제 `MEMBER` 생성 여부는 "GitLab 외부 ID가 후보 목록에 있는가"만 확인하고
   `gitlab_access_level` 값 자체는 참여 조건으로 쓰지 않는다.
3. **재동기화는 이 결정의 범위 밖이다**: GitLab 프로젝트 멤버가 이후 추가·제거·권한
   변경되었을 때 `workspace_member_candidates`/`workspace_members`를 다시 맞추는 배치나
   API는 만들지 않는다 ([decisions-later.md](../decisions-later.md) 참조).

## 검토한 대안들

### GitLab access level 변경을 감지해 워크스페이스 역할에 자동 반영

- 장점: WASSUB 워크스페이스 권한이 실제 GitLab 권한과 항상 일치한다.
- 단점: 변경을 감지하려면 주기적 GitLab API 폴링이나 웹훅 수신 인프라가 필요하다(이
  프로젝트는 아직 둘 다 없다). 또한 GitLab 쪽에서 실수로 권한을 잘못 부여했다가 되돌리는
  동안 워크스페이스 `OWNER`가 조용히 바뀌는 위험이 생긴다.
- 기각 사유: 인프라 비용 대비 실익이 불확실하고, 사용자 모르게 소유권이 바뀌는 것은
  안전하지 않다. 실제 필요가 측정되면 그때 별도로 설계한다.

## 이유

- Maintainer가 워크스페이스를 만드는 행위 자체가 이미 "내가 이 프로젝트를 대표해서 관리
  주체가 되겠다"는 명시적 의사표시이므로, 이후 GitLab 권한이 흔들려도 워크스페이스
  소유권까지 흔들릴 이유가 없다.
- 참여(`join`)도 사용자의 명시적 행동이다 — 후보로만 존재하는 동안 GitLab 권한이
  바뀌어도 아직 WASSUB 쪽에는 아무 권한도 생기지 않으므로 위험이 없다.
- 정적 역할은 구현이 단순하고(역할 변경 API·감사 로그·경쟁 조건을 다룰 필요가 없다),
  현재 MVP 범위에서 재동기화 필요성이 실측되지 않았다.

## 결과

- `WorkspaceMember`에는 `changeRole()` 류의 메서드가 없다. 역할을 바꾸려면 새 워크스페이스를
  만들거나(현재 불가 — 연결 해제 API 없음, `decisions-later.md` 참조) 직접 DB를 수정해야 한다.
- `workspace_member_candidates.gitlab_access_level`은 현재 응답 DTO에도 노출되지 않고
  참여 로직에서도 조건으로 쓰이지 않는, 순수 스냅샷 컬럼이다.
- GitLab 프로젝트에서 나중에 추가된 멤버는 워크스페이스 생성 이후에는 후보 목록에
  자동으로 반영되지 않는다.

## 후속 결정

- GitLab 멤버 변경을 워크스페이스 후보/역할에 재동기화할지 여부와 방식.
- 워크스페이스 소유권 이전(OWNER 변경) API 필요 여부.
