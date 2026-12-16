# WASSUB — 흩어진 팀 작업 정보를 한 화면에 모으는 협업 대시보드

> SSAFY 15기 공통 프로젝트 · 6인 · 2026.07.14–2026.08.10

Jira, GitLab, Notion, Mattermost에 흩어진 팀의 작업 정보를 위젯으로 한 화면에 모아 실시간으로 보여 주는 개발 팀용 대시보드입니다.

- **도구 위젯** — Jira 스프린트와 칸반, GitLab MR, Notion 문서, Mattermost 공지를 위젯으로 봅니다.
- **팀 기능** — 워크스페이스 단위로 투표와 To-Do를 함께 씁니다.
- **실시간 반영** — 외부 도구의 변경과 팀 활동을 SSE로 화면에 바로 반영합니다.

## 화면

![WASSUB 대시보드 화면](docs/screenshots/01-dashboard.png)

## 1. 왜 만들었나

스프린트 이슈는 Jira, 코드와 MR은 GitLab, 문서는 Notion, 공지는 Mattermost에 흩어져 있어 팀원은 상태를 확인하려고 도구를 계속 오갑니다.

WASSUB에서는 **도구를 연결하고 → 위젯으로 모아 보고 → 바뀌면 바로 받습니다.**

1. 워크스페이스를 만들고 팀이 쓰는 도구를 연결합니다.
2. 대시보드에 필요한 위젯을 배치해 각 도구의 작업 현황을 한 화면에서 봅니다.
3. 외부 도구가 바뀌면 웹훅으로 받아 열려 있는 화면에 실시간으로 반영합니다.

## 2. Key Features

| 영역 | 기능 |
| --- | --- |
| Jira | 팀 단위 OAuth 연동, 스프린트 요약, 칸반, 기한, 활동 위젯, 웹훅으로 갱신 |
| GitLab, Notion, Mattermost | MR 목록, 문서, 공지 위젯 |
| 팀 기능 | 워크스페이스, 투표, To-Do |
| 실시간 알림 | 도구별 이벤트를 SSE 채널 하나로 전달 |
| AI | MR 코드 리뷰, Jenkins 빌드 오류 요약, 공지 분석 |

## 3. Tech Stack

| 계층 | 기술 |
| --- | --- |
| 웹 | ![Next.js 16](https://img.shields.io/badge/Next.js%2016-000000?style=flat-square&logo=nextdotjs&logoColor=white) ![React 19](https://img.shields.io/badge/React%2019-61DAFB?style=flat-square&logo=react&logoColor=20232A) |
| 백엔드 | ![Java 21](https://img.shields.io/badge/Java%2021-A55718?style=flat-square) ![Spring Boot 4.1](https://img.shields.io/badge/Spring%20Boot%204.1-427B19?style=flat-square&logo=springboot&logoColor=white) ![Spring Security](https://img.shields.io/badge/Spring%20Security-427B19?style=flat-square&logo=springsecurity&logoColor=white) ![JPA](https://img.shields.io/badge/JPA-59666C?style=flat-square&logo=hibernate&logoColor=white) ![JWT](https://img.shields.io/badge/JWT-000000?style=flat-square&logo=jsonwebtokens&logoColor=white) ![SSE](https://img.shields.io/badge/SSE-59666C?style=flat-square) |
| AI | ![Python](https://img.shields.io/badge/Python-3776AB?style=flat-square&logo=python&logoColor=white) ![FastAPI](https://img.shields.io/badge/FastAPI-007F73?style=flat-square&logo=fastapi&logoColor=white) ![PR-Agent](https://img.shields.io/badge/PR--Agent-463488?style=flat-square) ![LLM](https://img.shields.io/badge/LLM-463488?style=flat-square) |
| 데이터 | ![PostgreSQL](https://img.shields.io/badge/PostgreSQL-4169A1?style=flat-square&logo=postgresql&logoColor=white) ![Redis](https://img.shields.io/badge/Redis-DC382D?style=flat-square&logo=redis&logoColor=white) |
| 인프라 / CI | ![Docker Compose](https://img.shields.io/badge/Docker%20Compose-1866B5?style=flat-square&logo=docker&logoColor=white) ![nginx](https://img.shields.io/badge/nginx-007E39?style=flat-square&logo=nginx&logoColor=white) ![Jenkins](https://img.shields.io/badge/Jenkins-A93E33?style=flat-square&logo=jenkins&logoColor=white) |

## 4. Architecture

```mermaid
flowchart LR
    User["브라우저"] --> Proxy["nginx"]
    Proxy -->|"웹 화면"| FE["Next.js"]
    Proxy -->|"/api, SSE"| BE["Spring Boot"]
    BE --> DB[("PostgreSQL")]
    BE --> Redis[("Redis(캐시, 락)")]
    BE -->|"REST API"| Jira["Jira"]
    Jira -->|"웹훅"| BE
    BE --> Tools["GitLab, Notion, Mattermost"]
    BE --> AI["FastAPI"]
    AI --> LLM["LLM"]
```

- **Spring Boot**가 인증, 워크스페이스, 도구 연동을 맡고, Jira 응답은 Redis에 팀 단위로 캐시합니다.
- **실시간 알림**은 도구별 수신부가 이벤트를 발행하고, SSE 레지스트리가 워크스페이스마다 연결 하나로 브라우저에 보냅니다. 발행하는 쪽은 SSE를 알지 않습니다.
- **FastAPI**는 MR 코드 리뷰, Jenkins 빌드 오류 요약, 공지 분석을 처리합니다. `ai/pr_agent`는 오픈소스 [PR-Agent](https://github.com/The-PR-Agent/pr-agent)(MIT)를 가져와 고친 사본이며 원본 라이선스는 `ai/pr_agent/LICENSE`에 있습니다.

## 이민재(minjae5024) 담당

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
