# 3. DB 덤프 파일

> WASSUB (SSAFY 15기 공통 · 팀 S15P11A502)
> 최신 DB 덤프 파일과 복원 방법. 덤프 파일은 레포 루트 `exec/db/`에 둔다.

---

## 개요

운영 환경은 `ddl-auto=validate`라 스키마를 직접 만들지 않고 검증만 하기 때문에, 새 환경을 구축하려면 이 덤프를 먼저 복원해야 합니다.

| 항목 | 값 |
|---|---|
| DBMS | PostgreSQL 15 |
| DB 이름 | `ssafydb` — 운영 스키마 `ssafydb_prod`(backend), `ssagy_ai_prod`(ai) |
| 접속 계정 | `ssafy` (비밀번호는 `infra/.env`의 `POSTGRES_PASSWORD`) |

## 덤프 파일

```
exec/db/ssafydb.sql
```

현재 제출본은 스키마 전용이고, 운영 스키마인 `ssafydb_prod`만 담고 있습니다. 스키마 생성문(`CREATE SCHEMA ssafydb_prod`)이 파일에 포함돼 있어 별도 준비 없이 바로 적용하면 됩니다.

## 복원 (새 환경 구축 시)

덤프 파일 자체에 스키마 생성문이 들어 있어 별도로 스키마를 미리 만들 필요는 없습니다.

```bash
docker exec -i ssafy-postgres psql -U ssafy -d ssafydb < exec/db/ssafydb.sql
```

`ssafydb_prod` 스키마가 이미 있는 DB에 다시 적용하면 `CREATE SCHEMA` 줄에서 "schema already exists" 에러가 나지만, 나머지 테이블 생성은 정상 진행됩니다. 완전히 새로 만들고 싶으면 먼저 `DROP SCHEMA ssafydb_prod CASCADE;`로 지운 뒤 복원합니다.
