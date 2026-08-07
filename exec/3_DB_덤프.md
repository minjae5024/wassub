# 3. DB 덤프 파일

> WASSUB (SSAFY 15기 공통 · 팀 S15P11A502)
> 최신 DB 덤프 파일과 생성/복원 방법. 덤프 파일은 레포 루트 `exec/db/`에 둔다.

---

## 개요

애플리케이션 스키마는 SQL 파일이 아니라 **Hibernate가 생성**한다(코드에 스키마 파일이 없음).
또한 운영은 `ddl-auto=validate`라 스키마를 만들지 않고 **검증만** 하므로, 새 환경을 구축하려면
반드시 DB 덤프를 먼저 복원해야 한다.

- DBMS: **PostgreSQL 15** (컨테이너 `ssafy-postgres`)
- DB 이름: `ssafydb` — 운영 스키마 `ssafydb_prod`, AI 스키마 `ssagy_ai_dev`
- 접속 계정: `ssafy` / (비밀번호는 `infra/.env`의 `POSTGRES_PASSWORD`)

## 덤프 파일 (제출본)

```
exec/db/ssafydb.sql
```

> 실제 파일은 팀이 아래 명령으로 **운영 EC2에서 생성**해 위 경로에 배치한다.

## 덤프 생성 (EC2에서 실행)

```bash
docker exec -t ssafy-postgres \
  pg_dump -U ssafy -d ssafydb --no-owner --no-privileges \
  > exec/db/ssafydb_dump_$(date +%Y%m%d).sql
```

## 복원 (새 환경 구축 시)

```bash
# 1) 운영 스키마 준비
docker exec -i ssafy-postgres psql -U ssafy -d ssafydb -c "CREATE SCHEMA IF NOT EXISTS ssafydb_prod;"

# 2) 덤프 복원
docker exec -i ssafy-postgres psql -U ssafy -d ssafydb < exec/db/ssafydb_dump_YYYYMMDD.sql
```

## 주의

- 덤프에 **암호화된 외부 도구 토큰**이 포함될 수 있다. 제출본은 실서비스 토큰 행을 마스킹하거나
  테스트 데이터만 남기는 것을 권장한다(최소한 스키마 구조는 포함).
- ERD 상세는 `backend/docs/ERD.md` 참고. 주요 테이블: `users`, `workspaces`, `workspace_members`,
  `workspace_tool_connections`, `external_oauth_tokens`, `jira_connection_details`,
  `notion_connection`, `jenkins_connections`, `agent_metrics`, `ai_review_jobs`, `notice_analyses` 등.
