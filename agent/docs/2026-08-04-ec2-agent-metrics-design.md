# EC2 메트릭 수집 에이전트 — 설계 문서

작성일: 2026-08-04 · 발표일: 2026-08-10 (**6일**)

## 1. 목표

SSAFY 교육생 EC2에 명령어 한 줄로 수집 에이전트를 설치하고, 60초마다 시스템
메트릭·Docker 컨테이너 상태·헬스체크 결과를 Spring으로 보내 DB에 적재한 뒤,
프론트에서 시간축 그래프로 시각화한다.

**범위 밖**: 알림, 임계값 경보, 컨테이너별 CPU/메모리, 메트릭 보존(삭제) 정책,
다중 EC2(워크스페이스당 1대 고정).

## 2. 전체 흐름

```mermaid
sequenceDiagram
    participant FE as 프론트
    participant BE as Spring
    participant EC2 as EC2 (에이전트)

    FE->>BE: GET /api/workspaces/{id}/agent/install (JWT)
    BE->>BE: 토큰 없으면 생성·저장 (멱등)
    BE-->>FE: 설치 명령어 문자열 + 토큰 + 상태

    Note over EC2: 사용자가 SSH로 명령어 복붙
    EC2->>BE: GET /api/agents/install.sh (인증 없음)
    EC2->>BE: GET /api/agents/binary (인증 없음)
    Note over EC2: systemd 등록 후 60초 루프

    loop 60초
        EC2->>EC2: 시스템 수집 + docker.sock + 헬스체크 GET
        EC2->>BE: POST /api/agents/metrics (Bearer 에이전트토큰)
        BE->>BE: 토큰→워크스페이스 조회<br/>agent_metrics INSERT<br/>workspaces UPDATE(last_seen, containers)
        BE-->>EC2: 202
    end

    FE->>BE: GET /api/workspaces/{id}/agent/metrics?range=1h (JWT)
    BE-->>FE: 버킷 집계 시계열 + 현재 상태 + 컨테이너 목록
```

## 3. 인증 설계

**두 개의 인증 체계가 공존한다.** 이게 이 기능의 핵심 제약이다.

| 방향 | 인증 | 이유 |
|---|---|---|
| 프론트 → Spring | **JWT** (기존) | 로그인한 사용자 |
| EC2 → Spring | **에이전트 토큰** (신규) | EC2에는 로그인 개념이 없다 |
| EC2 → Spring (설치 파일 다운로드) | **없음** | 아직 토큰을 받기 전 단계 |

### 에이전트 토큰

- **형태**: `wsk_` + `SecureRandom` 32바이트의 base64url
- **범위**: 워크스페이스 1개당 1개 (1:1 매핑)
- **저장**: `workspaces.agent_token` **평문**
- **수명**: 무기한. 재발급(revoke) 시에만 교체

**평문 저장 근거**: 이 토큰의 권한은 "이 워크스페이스의 메트릭을 보낼 수 있음"
하나뿐이다. 읽기(JWT), 타 워크스페이스 접근, 삭제 전부 불가능하다. 최악의
유출 피해는 그래프에 거짓 데이터가 섞이는 것이고 재발급 한 번으로 복구된다.
같은 코드베이스에서 더 민감한 `app.internal-api-key`도 평문 비교를 쓰고 있어
일관성도 맞는다.

**평문이므로 지켜야 할 두 가지** (여기는 단순화하지 않는다):
1. 비교는 `MessageDigest.isEqual` — `equals()`는 타이밍 공격에 노출된다.
   `InternalApiKeyFilter`의 선례를 그대로 따른다.
2. 로그에 토큰 값을 남기지 않는다. 불일치 시 `method`/`path`만 기록한다.

### 왜 설치 명령어에 토큰이 들어가야 하는가

EC2가 토큰을 갖는 경로는 세 가지뿐이다.

1. 설치할 때 사람이 넣는다 ← **채택**
2. 에이전트가 서버에서 받아온다 → "받을 자격"을 증명할 무언가가 또 필요(닭-달걀).
   아무 인증 없이 주면 토큰 검증 자체가 무의미해진다.
3. 서버가 EC2로 밀어넣는다 → 남의 EC2에 SSH 할 수 없다

최초 1회 사람이 비밀을 옮기는 것은 부트스트랩의 구조적 성질이다(Datadog,
Grafana Agent 등이 모두 `API_KEY=xxx install.sh` 형태인 이유).

토큰을 빼면 에이전트가 `workspaceId`를 스스로 body에 써서 보내야 하는데, 그러면
누구나 남의 워크스페이스에 데이터를 밀어넣을 수 있다. 설치 시 `--workspace-id=7`을
손으로 넣는 것도 결국 **위조 가능한 토큰**이라 명령어 길이는 같고 보안만 없다.

## 4. 데이터 모델

`ddl-auto: update` (dev도 `update`로 확인됨) 이므로 **엔티티만 정의하면 스키마가
생성된다.** 수동 마이그레이션 SQL은 작성하지 않는다.

### 4.1 `workspaces` 컬럼 추가 (3개)

```
agent_token          varchar(64)   nullable, unique   -- 신원
agent_last_seen_at   timestamptz   nullable           -- 연결상태 + 설치 여부
agent_containers     jsonb         nullable           -- 컨테이너 최신 스냅샷
```

기존 `Workspace` 엔티티에 필드를 추가한다. 별도 테이블을 만들지 않는 이유는
워크스페이스와 1:1이고 조회할 때 항상 함께 필요하기 때문이다.

### 4.2 `agent_metrics` (신규, 시계열 INSERT)

```
id                       bigserial PK
workspace_id             bigint FK → workspaces(id) ON DELETE CASCADE
sample_id                uuid          -- 에이전트 생성, 중복 판별용
collected_at             timestamptz   -- 에이전트의 수집 시각
cpu_percent              double
logical_cpu_count        int
memory_used_percent      double
disk_used_percent        double
network_rx_bytes_total   bigint        -- 누적값
network_tx_bytes_total   bigint        -- 누적값
load1 / load5 / load15   double
uptime_seconds           bigint
health_status_code       int    nullable  -- 헬스체크 HTTP 상태코드
health_latency_ms        int    nullable  -- 응답 시간
```

**인덱스**: `(workspace_id, collected_at DESC)` 하나.
range 조회와 최신 조회를 동시에 커버한다.

### 4.3 저장 방식이 둘로 갈리는 이유

| 데이터 | 방식 | 근거 |
|---|---|---|
| 숫자 메트릭 | `agent_metrics` **INSERT** | 매번 값이 달라지고 그래프로 그린다 |
| 헬스체크 | `agent_metrics` **INSERT** | 숫자라서 응답시간 그래프가 가능하다 |
| 컨테이너 목록 | `workspaces` 컬럼 **UPDATE** | 거의 안 변한다 — 하루 1,440번 중 1,438번이 직전과 동일. 화면 요구는 "지금 무엇이 도는가"이지 타임라인이 아니다 |

`jsonb`는 H2 PostgreSQL 모드에서도 동작하는 것이 이 프로젝트에서 이미 실측
확인되어 있어 테스트 위험이 없다.

### 4.4 보존 정책 — 지금은 구현하지 않는다

워크스페이스 1개 × 60초 간격 = 하루 1,440행 ≈ **144KB**, 한 달 4MB.
6주 프로젝트가 끝날 때까지 6MB로 Postgres에 부담이 없다.

필요해지면 인덱스가 이미 있으므로 한 줄로 끝난다:

```sql
DELETE FROM agent_metrics WHERE collected_at < now() - interval '30 days';
```

지금 만들면 6일 안에 한 번도 실행되지 않는 코드에 테스트까지 붙이는 셈이다.
워크스페이스 삭제 시 메트릭 정리는 FK `ON DELETE CASCADE`가 처리한다.

## 5. Spring API

`/api/` 접두어는 필수다 — nginx가 `/api`만 백엔드로 프록시한다(6절 참고).

| 메서드 | 경로 | 인증 | 용도 |
|---|---|---|---|
| GET | `/api/workspaces/{id}/agent/install` | JWT | 설치 명령어 + 토큰 + 현재 상태 |
| POST | `/api/workspaces/{id}/agent/token/regenerate` | JWT | 토큰 재발급 |
| GET | `/api/workspaces/{id}/agent/metrics?range=30m\|1h` | JWT | 버킷 집계 시계열 |
| POST | `/api/agents/metrics` | **에이전트 토큰** | 수신 |
| GET | `/api/agents/install.sh` | 없음 | 설치 스크립트 |
| GET | `/api/agents/binary` | 없음 | 리눅스 바이너리 |
| GET | `/health` | 없음 | 헬스체크 대상 (7절 참고) |

### 5.1 설치 정보 조회 — 멱등 발급

```
토큰이 없으면 → 생성·저장 → 반환
토큰이 있으면 → 그대로 반환
```

**화면을 다시 열어도 새 토큰을 만들지 않는다.** 열 때마다 재발급하면 새로고침
한 번에 돌아가던 에이전트가 401이 된다. 재발급은 별도 endpoint로 명시적으로만
수행한다.

응답에 **완성된 명령어 문자열**을 담는다. 프론트가 URL을 조립하지 않게 해서
서버 주소를 한 곳에서만 관리한다.

```json
{
  "installCommand": "curl -sSL https://xxx/api/agents/install.sh | sudo bash -s -- --token=wsk_... --server=https://xxx --health-url=http://127.0.0.1:8081/health",
  "uninstallCommand": "curl -sSL https://xxx/api/agents/install.sh | sudo bash -s -- --uninstall",
  "token": "wsk_...",
  "status": "PENDING",
  "lastSeenAt": null
}
```

### 5.2 수신 — 필터에서 토큰을 워크스페이스로 해석

`InternalApiKeyFilter` 패턴을 따라 `AgentTokenFilter`를 만든다.

- `POST /api/agents/metrics` 에만 적용 (메서드 + 경로로 좁힘)
- `Authorization: Bearer` 값으로 `workspaces.agent_token` 조회
- 못 찾으면 **401**, 컨트롤러에 닿지 않음
- 찾으면 워크스페이스 ID를 request attribute로 넘김
- **body의 `workspaceId`는 신뢰하지 않는다** — 페이로드에 아예 넣지 않는다

`SecurityConfig`에 `auth.requestMatchers(HttpMethod.POST, "/api/agents/metrics").permitAll()`
과 `/api/agents/install.sh`, `/api/agents/binary`의 GET permitAll을 추가한다.
`PUBLIC_PATHS`에 경로째로 넣지 않는 이유는 기존 주석에 있는 그대로다.

응답은 **202**. 에이전트는 재시도하지 않으므로 서버가 실패해도 다음 tick으로
넘어간다.

### 5.3 시계열 조회 — 버킷 집계

```sql
SELECT date_trunc('minute', collected_at) AS bucket,
       avg(cpu_percent), avg(memory_used_percent), avg(disk_used_percent),
       avg(load1), max(health_status_code), avg(health_latency_ms)
FROM agent_metrics
WHERE workspace_id = :id AND collected_at >= now() - :interval
GROUP BY bucket
ORDER BY bucket
```

range → 버킷 매핑을 enum 한 곳에 둔다:

| range | 버킷 | 포인트 수 | 지금 노출 |
|---|---|---|---|
| 30m | 1분 | 30 | ✅ |
| 1h | 1분 | 60 | ✅ |
| *24h* | *10분* | *144* | ❌ (enum 한 줄로 켜짐) |
| *7d* | *1시간* | *168* | ❌ |

**30분/1시간만 노출하는 이유**: 60초 간격이면 24시간은 1,440포인트라 그래프가
뭉개지고, 무엇보다 **시연 시점에 쌓인 데이터가 몇 시간~1일치라 그래프 대부분이
빈 공간**이 된다. 30분/1시간은 설치 30분 후부터 꽉 찬 그래프가 나온다.

**그런데 쿼리는 처음부터 버킷 방식으로 짠다.** 원본 조회와 코드량이 같은데,
range를 늘릴 때 쿼리를 다시 짜지 않아도 된다. 부수 효과로 에이전트가 재시작해서
샘플이 촘촘하거나 겹쳐도 포인트 수가 일정해 그래프가 흔들리지 않는다.

**네트워크는 누적값이므로 여기서 차분한다.** 인접 버킷의 차이 ÷ 경과 초 =
bytes/sec. 에이전트를 무상태로 유지하기 위해 서버가 계산한다.

### 5.4 연결 상태 판정

별도 하트비트 endpoint를 만들지 않는다. **60초 메트릭 자체가 하트비트다.**

| `agent_last_seen_at` | 상태 |
|---|---|
| `null` | `PENDING` — 설치 대기 (명령어 안내 중) |
| 3분 이내 | `HEALTHY` — 정상 |
| 3분 초과 | `DISCONNECTED` — 연결 끊김 |

3분 = 60초 간격 × 2회 놓침 + 여유. 임계값은 상수 하나로 조정 가능하게 둔다.

"사용자가 실제로 설치했는지"는 **보장하지 않고 관측한다.** 설치 완료를 알리는
API는 만들지 않는다 — 첫 메트릭이 도착하는 것이 곧 설치 완료 신호다.

## 6. 배포 — nginx와 Docker 제약이 설계를 결정했다

### 6.1 `static/` 서빙이 불가능한 이유 (실제 확인)

**nginx**: dev 8000 포트에서 백엔드로 가는 경로는 `/api`, `/login/oauth2/code/`,
`/oauth2/`, `/swagger-ui`, `/v3/api-docs`, `/jenkins/` 뿐이고 `location /`는 전부
`dev_frontend`(Next.js)로 간다. 따라서 `/install.sh`는 **Next.js에서 404**가 난다.
→ 경로를 `/api/agents/install.sh`로 둔다. **nginx는 수정하지 않는다** (시연 6일
전 인프라 변경 회피).

**Dockerfile**: 멀티스테이지 러너가 `app.jar` 하나만 복사한다. 8MB 바이너리를
`resources/static/`에 넣으면 jar에 박혀 이미지가 커지고, 에이전트를 고칠 때마다
백엔드를 재빌드·재배포해야 한다. 게다가 빌드 컨텍스트가 `../backend`라서
`agent/`가 보이지 않아 컨테이너 안에서 Go 빌드도 불가능하다.

### 6.2 채택안 — 개발자가 scp로 올리고, 볼륨으로 컨테이너에 연결

**Jenkins 빌드 이미지에 Go 툴체인이 없음이 확인됐다.** 따라서 CI가 바이너리를
만들 수 없고, 개발자가 Mac에서 빌드해 EC2로 올리는 방식이 된다.

```bash
./build.sh
scp agent/dist/ssafy-agent-linux-amd64 ubuntu@wassub.example.com:/home/ubuntu/agent-dist/
```

`scp`로 올린 파일은 EC2 **호스트**에 있지만 Spring은 **컨테이너 안**에서 돌아
호스트 파일이 보이지 않는다. 볼륨 마운트가 그 연결을 만든다 (최초 1회 설정):

```yaml
# infra/docker-compose.dev.yml, backend 서비스
volumes:
  - /home/ubuntu/agent-dist:/opt/agent-dist:ro
environment:
  - AGENT_DIST_PATH=/opt/agent-dist
```

컨트롤러가 `app.agent.dist-path`의 파일을 읽어 반환한다. 에이전트를 고쳤을 때
`scp` 한 번이면 되고 **백엔드 재배포가 필요 없다.** 로컬은 이 값을 로컬 경로로
둔다.

바이너리 응답에는 `Content-Type: application/octet-stream`,
`Content-Disposition: attachment` 를 붙인다.

**대안이었던 jar 포함 방식을 쓰지 않는 이유**: 8MB 바이너리를 git에 커밋해야
하고(diff 불가, 히스토리 영구 누적), 에이전트 코드를 한 줄 고칠 때마다 **백엔드
전체 재배포**가 필요하다. 시연 준비 중 에이전트를 여러 번 손볼 것이므로 매번
Jenkins 파이프라인을 기다리게 된다. Dockerfile에 `golang` 빌드 스테이지를
추가하는 방안은 빌드 컨텍스트가 `../backend`라서 `agent/`가 보이지 않는 문제까지
같이 해결해야 하므로 제외한다.

### 6.3 왜 GitLab Release / public GitHub이 아닌가

- **GitLab Release**: 리포가 private이라 다운로드에 GitLab 토큰이 필요하다.
  그러면 설치 명령어에 토큰이 2개가 되고, 그 두 번째는 **소스 코드 전체에 대한
  권한**이다. 메트릭 토큰을 평문으로 둔 근거와 정반대 상황이라 허용할 수 없다.
  Deploy Token으로 좁혀도 명령어에 토큰 2개는 그대로다.
- **public GitHub**: 동작은 하지만 소스가 공개되고(SSAFY 규정 확인 필요),
  리포가 둘로 갈려 동기화 누락 사고가 나며, 설치 명령어에 URL이 2개 등장한다.
  얻는 것이 없다.
- 대역폭이 실제 문제가 되면 `build.sh`의 출력 위치만 바꾸면 된다.

### 6.4 git 커밋 대상

| 파일 | 성격 | 커밋 |
|---|---|---|
| `agent/*.go` | 소스 | ✅ (기존) |
| `agent/install.sh` | **소스** (텍스트 3~4KB) | ✅ |
| `agent/build.sh` | 소스 | ✅ |
| 빌드된 바이너리 (8MB) | **빌드 산출물** | ❌ `.gitignore` |

`.sh`는 확장자 때문에 실행파일처럼 보이지만 사람이 쓴 텍스트 소스다. 커밋하지
않으면 스크립트가 사라진다. 제외하는 것은 **Go 바이너리 하나뿐**이며, 이유는
`build/`나 `node_modules`를 커밋하지 않는 것과 같다 — diff가 안 되므로 커밋마다
8MB가 리포 히스토리에 영구 누적된다.

`agent/build.sh`:
```bash
GOOS=linux GOARCH=amd64 go build -ldflags="-s -w" -o "$DEST/ssafy-agent-linux-amd64" .
cp install.sh "$DEST/install.sh"
```
`-ldflags="-s -w"`로 디버그 심볼을 떼어 12MB → 8MB 수준으로 줄인다.

**Jenkins CI에는 추가하지 않는다** — 빌드 이미지에 Go 툴체인이 없음이 확인됐다.
개발자가 Mac에서 `build.sh`를 실행하고 `scp`로 올린다(6.2절).

### 6.5 서버 URL 환경변수

```yaml
app:
  agent:
    public-base-url: ${AGENT_PUBLIC_BASE_URL:http://localhost:8080}
    dist-path: ${AGENT_DIST_PATH:../agent/dist}
```

로컬은 ngrok 고정 도메인, dev는 `https://wassub.example.com:8000`.

**에이전트 쪽 URL은 이미 환경변수다** — `config.go`가 `SSAFY_AGENT_SERVER_URL`을
읽으므로 Go 코드 변경이 없다.

**EC2에서 자기 공개 도메인 왕복이 확인됐다**: DNS가 공개 IP(`203.0.113.111`)로
풀리고 `https://wassub.example.com:8000/v3/api-docs`가 200을 반환한다. hairpin NAT
문제가 없어 공개 URL을 그대로 쓴다. (ufw에 8000/tcp가 열려 있다.)

## 7. 에이전트 변경사항

기존 262줄 코드는 **수집·전송·3모드·환경변수 3개가 이미 완성**되어 있다.
`config.go`가 읽는 환경변수 이름이 systemd `EnvironmentFile`과 그대로 맞는다.

### 7.1 추가: Docker 컨테이너 목록 (`containers.go`)

`docker ps`를 **실행하지 않고** 유닉스 소켓을 직접 읽는다:

```
GET http://unix/var/run/docker.sock:/containers/json
```

`http.Client`에 커스텀 `DialContext` 한 줄이면 되고 **Docker SDK 의존성이 없다.**

수집 필드 6개:

| 필드 | 예시 | 용도 |
|---|---|---|
| `Names` | `project-dev-blue-backend-1` | 이름 (선행 `/` 제거) |
| `State` | `running` / `exited` / `restarting` | 배지 색 |
| `Status` | `Up 3 hours (healthy)` / `Exited (137) 5 minutes ago` | 사람이 읽는 요약 |
| `Image` | `project-dev-backend:latest` | 배포된 버전 |
| `Ports` | `127.0.0.1:8081->8080/tcp` | 포트 매핑 |
| `Created` | unix ts | 배포 시각 |

`Status`가 특히 유용하다 — `Exited (137) 5 minutes ago` 한 문자열에 "죽음 +
137(OOM Kill) + 5분 전"이 다 들어 있고 Docker가 만들어주므로 계산이 없다.
`(healthy)`도 여기 포함된다.

**제외**: `Id`, `ImageID`, `Labels`, `NetworkSettings`, `Mounts`, `Command` —
데모에 안 쓰이고 페이로드만 키운다.

**컨테이너별 CPU/메모리는 제외한다.** `/containers/json`에 없어서 컨테이너마다
`/containers/{id}/stats`를 호출해야 하고, CPU %를 내려면 각각 **2초 스트림**이
필요하다(컨테이너 6개 = 12초). EC2 전체 CPU 그래프가 이미 있으므로 데모가
성립한다. `restartCount`도 같은 이유로 제외하고 `State: restarting` + `Status`로
대체한다.

Docker 미사용 EC2는 자동 처리된다 — 소켓이 없으면 연결 실패 →
`collect.go`가 이미 쓰는 **부분 실패 허용** 패턴대로 로그만 남기고 빈 배열.

소켓 접근에 root가 필요하지만 systemd 유닛이 root로 돌므로 충족된다.

### 7.2 추가: 헬스체크 (`health.go`)

`SSAFY_AGENT_HEALTH_URL`이 설정돼 있으면 GET을 던져 **상태코드 + 응답시간(ms)**을
보낸다. 미설정이면 건너뛴다(`null` 전송).

**URL은 설치 인자로 고정한다.** 서버에서 URL을 받아오는 방식(프론트 설정)은
에이전트가 EC2 **내부**에서 임의 URL을 때리는 구조가 되어
`http://169.254.169.254/latest/meta-data/iam/security-credentials/`(AWS IAM 자격증명)
같은 곳에 닿을 수 있다 — SSRF다. 방어하려면 화이트리스트 검증을 서버·에이전트
양쪽에 넣어야 하고 6일 안에 할 일이 아니다. 설치 인자 방식은 EC2 소유자가 직접
심은 값이라 이 경로가 애초에 없다. 잃는 것은 "화면에서 URL 변경" 기능뿐이고,
바꾸려면 env 파일 한 줄 + `systemctl restart`다.

**대상 URL**: `http://127.0.0.1:8081/health` — dev backend의 호스트 매핑 포트다.
외부에 노출되지 않은 포트라서 "에이전트만 볼 수 있는 정보"라는 데모 포인트가
정확히 성립한다.

단 `8081`은 `docker-compose.dev.yml`의 `DEV_BACKEND_PORT`로 정해지는 값이라
blue/green 전환이나 설정 변경 시 달라질 수 있다. 설치 시점의 `docker ps`로
확인해 인자에 넣고, 바뀌면 `/etc/ssafy-agent.env` 한 줄 수정 +
`systemctl restart ssafy-agent`로 대응한다.

### 7.3 `/health` 컨트롤러 한 줄 추가 (백엔드)

실측 결과 **actuator 의존성이 없다**. `curl http://127.0.0.1:8081/actuator/health`가
낸 `401`은 actuator가 있어서가 아니라, `anyRequest().authenticated()`가 매핑
없는 경로까지 잡아 컨트롤러(404)에 닿기 전에 끊은 것이다.

`/actuator/health`를 쓰려면 의존성을 추가해야 하는데, 얻는 것이 응답 body의
모양뿐이다. 게다가 `PUBLIC_PATHS`에 경로 추가(기존 파일 수정), actuator가 기본
노출하는 다른 endpoint 범위 확인, 의존성 추가로 인한 기존 테스트 컨텍스트 영향
검증이 따라온다. 이 프로젝트에서 빈 하나를 추가했다가 무관한 테스트가 깨진
선례가 있어 시연 6일 전에 감당할 리스크가 아니다.

**`/health`가 이미 `PUBLIC_PATHS`에 등록돼 있으므로** 컨트롤러만 추가하면
의존성 0, `SecurityConfig` 수정 0으로 200 + `UP`을 얻는다.

```java
@GetMapping("/health")
public Map<String, String> health() { return Map.of("status", "UP"); }
```

**노출 범위**(실측): 프론트에 `/health` 라우트가 없음을 확인했다.

| 경로 | 결과 |
|---|---|
| `https://wassub.example.com:8000/health` (외부) | nginx `location /` → Next.js → **404**. 백엔드에 닿지 않음 |
| `http://127.0.0.1:8081/health` (EC2 내부) | nginx 우회 → **200 UP**. 에이전트가 쓰는 경로 |

`PUBLIC_PATHS`가 인증을 풀어두었지만 nginx가 `/health`를 백엔드로 라우팅하지
않으므로 **외부에서 도달할 수 없다.** 에이전트만 EC2 내부에서 200을 받는다 —
"에이전트만 볼 수 있는 정보"라는 데모 포인트와 정확히 맞는다.

나중에 진짜 actuator가 필요해지면(DB 연결 상태 등) 그때 추가하고 헬스체크 URL만
바꾸면 된다.

### 7.4 `install.sh` (신규)

```bash
curl -sSL {BASE}/api/agents/install.sh | sudo bash -s -- \
  --token=wsk_... --server=https://... --health-url=http://127.0.0.1:8081/health
```

설치 결과:

```
/usr/local/bin/ssafy-agent                 바이너리 (curl로 받아 chmod +x)
/etc/ssafy-agent.env                       환경변수 3개 (chmod 600)
/etc/systemd/system/ssafy-agent.service    EnvironmentFile= 참조, Restart=always
```

`/etc/ssafy-agent.env`는 토큰을 담으므로 **`chmod 600`** 으로 만든다.

**삭제는 별도 스크립트가 아니라 같은 스크립트의 플래그로** 제공한다. 사용자가
기억할 URL이 하나이고 스크립트가 자기 설치 경로를 이미 안다.

```bash
curl -sSL {BASE}/api/agents/install.sh | sudo bash -s -- --uninstall
```

```
systemctl stop ssafy-agent && systemctl disable ssafy-agent
rm -f /etc/systemd/system/ssafy-agent.service
rm -f /usr/local/bin/ssafy-agent /etc/ssafy-agent.env
systemctl daemon-reload
```

**서버 쪽 정리는 하지 않는다.** 3분 후 `last_seen_at` 기준으로 자동
`DISCONNECTED`가 되고, 재설치하면 같은 토큰으로 되살아난다. uninstall이 서버에
알리는 API를 만들면 endpoint가 늘고 얻는 것은 "즉시 회색 처리"뿐이다.

## 8. 프론트엔드

기존 패턴을 따른다: `features/<name>/{api,components,hooks}`,
`lib/api/http-client.ts`의 `getJson` + 파서 함수, `/api/workspaces/{id}/...` 경로.

```
src/features/agent/
  api/agent-api.ts                 getJson + 응답 파서 (gitlab-project-api.ts 패턴)
  components/AgentMetricsPanel.tsx  range 토글 + 상태 배지 + 차트 배치
  components/MetricLineChart.tsx    의존성 없는 SVG 라인 차트
  components/ContainerList.tsx      컨테이너 배지 목록
```

### 8.1 차트 — 의존성 추가 없이 SVG

`package.json`에 차트 라이브러리가 없다(next, react, dnd-kit뿐). 30~60포인트
라인 차트는 `<polyline>` 하나 + `points` 문자열 계산이라 컴포넌트 60~80줄이면
된다. 애니메이션은 CSS `transition`으로 처리한다.

Recharts를 넣으면 툴팁·축이 공짜지만 번들이 +100KB대이고, 이 프로젝트는 pnpm에
Node 22가 필요해 설치 단계에서 걸릴 수 있다. "간단한 애니메이션과 함께"라는
요구에는 SVG + CSS transition이 더 직접적이다.

차트 4개: CPU / 메모리 / 디스크 / Load1. 헬스체크 응답시간은 여유가 되면 추가.

### 8.2 상태 표시

| 상태 | 표시 |
|---|---|
| `PENDING` | 설치 명령어 + 복사 버튼 |
| `HEALTHY` | 초록 배지 + 마지막 수신 시각 |
| `DISCONNECTED` | 회색/빨강 배지 + 마지막 수신 시각 |

헬스체크는 `2xx/3xx`를 정상으로 표시하고 상태코드를 함께 노출한다.

### 8.3 배치

`features/dashboard/widgets.ts`의 `DASHBOARD_WIDGETS`는 **하드코딩된 목업
데이터**다 (`value: "12"`, `metrics: [{label: "완료", value: "8"}]` 형태로 배열에
박힌 문자열을 그대로 렌더링하며, API를 호출하는 구조가 아니다). 여기에 실제
시계열 데이터를 끼우려면 비동기 로딩·에러 상태·range 토글 상태 관리를 위해 위젯
시스템 자체를 고쳐야 한다.

이 프로젝트에는 이미 **실 API를 호출하는 화면은 위젯이 아니라 별도 페이지로
만드는 패턴**이 있다:

```
app/(service)/dashboard/jira-components/page.tsx      (기존)
app/(service)/dashboard/gitlab-components/page.tsx    (기존)
app/(service)/dashboard/ec2-components/page.tsx       ← 신규, 같은 자리
```

새 패턴을 만드는 것이 아니라 기존 패턴을 따르는 것이며, `DASHBOARD_WIDGETS`
배열은 건드리지 않는다. 위젯에 요약 카드(예: "CPU 34%")를 넣는 것은 위젯
시스템을 실데이터용으로 고치는 별도 작업이므로 후속으로 남긴다.

## 9. 검증 방법

**1단계 — 로컬 (ngrok)**
- Spring `localhost:8080` + ngrok 고정 도메인
- 에이전트를 Mac에서 `go run .` — 로컬 Docker 소켓을 읽으므로 컨테이너 목록도
  나온다. 단 **macOS는 load average가 0**으로 나올 수 있다(gopsutil 제약).
- `--print`로 페이로드 확인 → `--once`로 1회 전송 → 루프

**2단계 — dev EC2 실설치**
- `./build.sh` → 산출물을 `/home/ubuntu/agent-dist`로 `scp`
- 프론트에서 설치 명령어 복사 → SSH 복붙
- 컨테이너 6개(backend, frontend, nginx, postgres, redis, jenkins)가 화면에
  나오는지 확인. **감시 대상이 우리 서비스가 도는 그 EC2**라서 화면이 풍성하다.
- `--uninstall` 후 3분 뒤 `DISCONNECTED` 전환 확인

## 10. 확정된 결정 요약

| 항목 | 결정 |
|---|---|
| 토큰 | 평문, 워크스페이스 1:1, 멱등 발급, `MessageDigest.isEqual` 비교, 로그 미기록 |
| 수신 | `POST /api/agents/metrics`, `AgentTokenFilter` (JWT 아님), body의 workspaceId 미신뢰 |
| 배포 | `/api/agents/install.sh`, `/api/agents/binary` — 볼륨 경로에서 스트리밍 |
| 저장 | `agent_metrics` INSERT / `workspaces` 3컬럼 UPDATE |
| 조회 | `range=30m\|1h`, `date_trunc` 버킷, 네트워크는 서버가 차분 |
| 인덱스 | `(workspace_id, collected_at DESC)` |
| 연결상태 | `last_seen_at` 기준 3분, 별도 하트비트 없음 |
| Docker | 소켓 직접 읽기, 필드 6개, jsonb 스냅샷 UPDATE |
| 헬스체크 | 설치 인자로 URL 고정(SSRF 회피), `/health` 컨트롤러 한 줄 추가 |
| 삭제 | `install.sh --uninstall`, 서버 정리 없음 |
| 프론트 | 의존성 0, SVG 차트, 전용 페이지 |
| 보존 정책 | 미구현 (근거: 6주간 6MB) |

## 11. 확인 완료된 환경 사실

실측으로 확인했으며 설계에 이미 반영되어 있다.

| 확인 | 결과 | 설계 영향 |
|---|---|---|
| dev `DDL_AUTO` | `update` | 시연 데이터 안전 |
| actuator 의존성 | **없음** (401은 매핑 부재로 인한 것) | `/health` 컨트롤러 방식 채택 |
| 프론트 `/health` 라우트 | 없음 | `/health`는 외부 미노출 |
| EC2 → 공개 도메인 왕복 | 공개 IP + 200 | 공개 URL 그대로 사용 |
| Jenkins Go 툴체인 | **없음** | CI 빌드 제외, `scp` 방식 |
| nginx 타임아웃/버퍼링 설정 | 미설정 = 전부 기본값 | 아래 참고 |

**nginx 8MB 다운로드**: `docker exec my-nginx nginx -T | grep -i
"proxy_read_timeout\|client_max_body_size\|proxy_buffering"` 결과가 비어 있어
전부 기본값(`proxy_read_timeout` 60초)이다. 같은 EC2 안에서 받으므로 8MB를 60초
내에 전송하지 못할 회선 조건이 아니다. 또한 이 nginx는 `/jenkins/`로 이미 수 MB
플러그인 다운로드를 프록시하고 있어 큰 응답을 처리하는 것이 검증되어 있다.

구현 후 EC2에서 한 줄로 최종 확인한다 (9절 검증 단계에 포함):

```bash
curl -sk -o /tmp/agent -w 'code:%{http_code} size:%{size_download} time:%{time_total}\n' \
  https://wassub.example.com:8000/api/agents/binary
```

`code:200`이고 `size`가 실제 파일 크기와 일치하면 통과. 잘리면 `size`가 작게
나온다.
