# ADR-0009: Notion 연결은 WASSUB 워크스페이스가 공유한다

- 상태: 승인
- 결정일: 2026-07-30
- 관련 이슈: S15P11A502-132

## 맥락

WASSUB 로그인과 팀 구성의 기준은 GitLab이다. GitLab 로그인 후 프로젝트를 기반으로 WASSUB
워크스페이스와 `OWNER`/`MEMBER` 멤버십이 만들어진다. 따라서 Notion을 위해 별도 팀,
이메일 초대, 초대 수락, `ADMIN` 역할을 만들면 동일한 팀을 두 번 관리하게 된다.

Notion OAuth 토큰을 사용자별로 저장할 경우 같은 팀의 구성원마다 OAuth를 반복해야 하고,
누구의 연결을 팀 데이터 수집에 사용할지도 불명확해진다.

## 결정

1. `NotionConnection`은 사용자 대신 WASSUB `Workspace`에 귀속하며 워크스페이스당 하나만 둔다.
2. 기존 `workspace_id`는 provider의 Notion 워크스페이스 ID로 유지하고, WASSUB 소유 키는
   `service_workspace_id`로 명확히 구분한다.
3. `OWNER`만 OAuth 시작, 재연결, 해제를 수행할 수 있다.
4. `MEMBER`는 연결 상태 조회, 진단과 이후 Notion 데이터 기능에서 같은 연결을 사용한다.
5. OAuth Attempt에는 JWT 사용자 ID와 WASSUB 워크스페이스 ID를 모두 넣는다. callback에서
   state 검증 후 해당 사용자가 여전히 OWNER인지 재검증한 뒤에만 토큰을 교환·저장한다.
6. Notion용 팀·초대·수락 모델과 `ADMIN` 역할은 추가하지 않는다.

## 결과

- GitLab 기반 `Workspace`가 서비스 팀의 단일 기준이 된다.
- OWNER 한 명의 OAuth 승인으로 팀 전체가 동일한 Notion 연결을 사용할 수 있다.
- OWNER가 callback 전에 권한을 잃으면 연결이 생성되지 않는다.
- 워크스페이스마다 다른 Notion 워크스페이스를 연결할 수 있다.
- 기존 `service_user_id` 데이터가 있다면 배포 전에 `service_workspace_id`로 매핑하는 DB
  마이그레이션이 필요하다. 자동 매핑 기준이 없으면 운영 데이터 확인 후 명시적으로 이관한다.

## 검토한 대안

### Notion 전용 팀과 이메일 초대

Notion 권한을 독립적으로 표현할 수 있지만 GitLab 팀과 멤버십이 중복되고, 초대 상태와 역할
동기화 규칙이 새로 필요하다. 현재 요구사항에는 불필요해 채택하지 않았다.

### 사용자별 Notion 연결 유지

기존 구조 변경은 적지만 구성원마다 OAuth가 필요하고 팀 공통 데이터의 연결 기준이 모호하다.
WASSUB 워크스페이스 단위 기능과 맞지 않아 채택하지 않았다.
