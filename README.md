# WASSUB

Jira, GitLab, Notion, Mattermost에 흩어진 팀의 작업 정보를 한 화면에 모아 실시간으로 보여 주는 협업 대시보드입니다.

## 공개판 안내

- SSAFY 15기 공통 프로젝트 WASSUB(2026.07.14 ~ 08.10, 6인)의 저장소를 팀원 동의를 받아 공개한 사본입니다. 원본은 SSAFY GitLab에 있습니다.
- 공개하며 바꾼 것은 실제 서버 IP와 도메인, 개발용 터널 주소를 예시 주소(`203.0.113.x`, `example.com`)로 바꾼 것뿐입니다. 그 밖의 코드와 커밋은 원본과 같습니다.
- 브랜치는 `develop`(개발 이력 전체)과 `main`(배포)만 옮겼습니다. GitLab의 MR과 Jira는 옮기지 않았습니다. 커밋 제목의 `[S15P11A502-번호]`가 Jira 작업 키입니다.
- `ai/pr_agent`는 오픈소스 [PR-Agent](https://github.com/The-PR-Agent/pr-agent)를 2026년 7월 말 main(MIT 라이선스)에서 가져와 고친 사본입니다. 원본 라이선스는 `ai/pr_agent/LICENSE`에 있습니다.

## 이민재(minjae5024)가 맡은 부분

백엔드 파트장으로 Jira 연동과 공용 실시간 알림(SSE) 구조를 설계하고 구현했고, 투표와 Mattermost 위젯을 만들었습니다. 팀원의 MR을 리뷰하고 병합했습니다.

| 영역 | 경로 |
|---|---|
| Jira 연동 | `backend/src/main/java/com/sixmen/backend/integration/jira` |
| 공용 실시간 알림(SSE) | `backend/src/main/java/com/sixmen/backend/notification` (`sse`, `eventbus`, `event`) |
| Mattermost 위젯 | `backend/src/main/java/com/sixmen/backend/integration/mattermost`, `frontend/src/features` |

| 커밋 | 내용 |
|---|---|
| `e82da28` | Jira 위젯 API 연동(캐시를 읽기 전 권한 확인, 사용자별 캐시 키, 회귀 테스트) |
| `21f8cd7` | Jira 위젯 API를 워크스페이스 단위 인증과 웹훅 갱신으로 변경 |
| `a2e1950` | 백엔드 SSE 구현과 Jira 위젯 갱신 |
| `3a8c2db` | 투표 기능 |

코드의 대부분은 AI 코딩 도구(Claude Code, Codex)로 작성했습니다. 설계 결정, 결과 확인, 커밋과 병합은 제가 했습니다.
