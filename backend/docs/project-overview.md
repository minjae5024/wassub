# 프로젝트 개요

SSAFY 교육생을 위한 통합 워크스페이스. 파편화된 협업 도구(GitLab, Jira, Mattermost, Jenkins, Notion)의 데이터를 수집·가공하여 프로젝트 상태를 대시보드로 시각화하고, 상세 작업은 원본 도구의 딥링크로 직접 연결한다.

---

## 1. 기획 배경 및 제품 방향

- **배경**: SSAFY 프로젝트마다 반복되는 도구 세팅, Self-hosted 환경의 수동 웹훅 설정, 인프라 로그 확인 및 스크럼 작성을 위한 컨텍스트 스위칭 피로 해결.
- **제품 방향**: 원본 도구를 대체하지 않고, 상태 집계·시각화·알림·AI 어시스트를 제공하며 상세 작업은 원본 도구의 정확한 딥링크(Deep Link)로 연결.

---

## 2. 인프라 및 제약 조건

SSAFY가 제공하는 EC2 1대와 Self-hosted 도구(GitLab/Mattermost, Jira, Jenkins, Notion)를
전제로 한다. 상세 제약은 [`architecture/overview.md`](architecture/overview.md) 참조.

---

## 3. 최종 MVP 목표

아래 4가지는 **MVP 완성 시점에 제공하려는 기능**이다. 현재 구현 범위가 아니며,
구현 여부는 코드를 기준으로 판단한다.

1. **대시보드 & 딥링크 (Dashboard & Deep Link)**
   - 이슈, Commit, PR 수 등 프로젝트 메트릭 시각화
   - 지표/이슈 클릭 시 해당 도구의 상세 페이지로 딥링크 이동
2. **경량 에이전트 & 알림 (Monitoring & Notification)**
   - 명령어 한 줄로 EC2 에이전트 설치, 리소스 및 빌드 장애/MR 알림 전송 (Mattermost/웹)
3. **AI 어시스턴스 (AI Assistance)**
   - Jenkins 빌드 에러 요약, GitLab MR 사전 코드 리뷰 제안, 레포지토리 보안/설정 진단
4. **스크럼 커스텀 & 사이드뷰 UI (Scrum & Side-View)**
   - 팀별 스크럼 주기/템플릿 설정 및 알림, 회고/스크럼 작성 시 이슈·커밋 내역을 옆에서 확인하는 사이드뷰 제공
