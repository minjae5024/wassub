# EC2 수집 에이전트 — 실행 · 설치 · 삭제 가이드

로컬(ngrok) 검증과 dev 서버 실설치 절차를 모두 담는다.
설계 근거는 [설계 문서](superpowers/specs/2026-08-04-ec2-agent-metrics-design.md),
완료 조건은 [완료 조건 문서](superpowers/specs/2026-08-04-ec2-agent-metrics-acceptance.md)를 본다.

---

## 0. 구조 요약

```
EC2 (에이전트)  ──POST /api/agents/metrics (Bearer 에이전트토큰)──▶  Spring  ──▶ Postgres
                ◀──GET /api/agents/install.sh, /api/agents/binary──
프론트  ──GET /api/workspaces/{id}/agent/{install,metrics} (JWT)──▶  Spring
```

인증이 두 갈래다. **EC2는 에이전트 토큰**, **프론트는 JWT**를 쓴다. EC2에는 로그인한
사용자가 없기 때문이다.

---

## 1. 로컬 실행 (ngrok 수신)

macOS에는 systemd가 없어 `install.sh`를 쓸 수 없다. 로컬에서는 에이전트를
**직접 실행**한다(아래 1-4). `install.sh`는 리눅스 전용이다.

### 1-1. 사전 준비

```bash
docker ps   # sixmen-postgres, sixmen-redis 가 떠 있어야 한다
```

없으면 인프라 compose로 먼저 띄운다. `backend/.env`도 있어야 한다(gitignore 대상).

### 1-2. ngrok 고정 도메인으로 8080 노출

```bash
ngrok http --url=example.ngrok-free.dev 8080
```

**고정 도메인을 쓰는 이유**: 무료 플랜의 랜덤 URL은 재시작마다 바뀌고, 그러면 이미
설치된 에이전트가 옛 주소로 계속 전송해 실패한다.

### 1-3. Spring 기동

설치 명령어에 박히는 주소가 `AGENT_PUBLIC_BASE_URL`이다. **localhost로 두면 EC2에서
접근할 수 없는 명령어가 만들어진다.**

```bash
cd backend
AGENT_PUBLIC_BASE_URL=https://example.ngrok-free.dev \
AGENT_DEFAULT_HEALTH_URL=https://wassub.example.com:8000/api/health \
./gradlew bootRun
```

`AGENT_DEFAULT_HEALTH_URL`은 **에이전트가 도는 EC2 안에서** 찔릴 URL이다. EC2의
localhost 포트를 쓰려면 그 포트에 무엇이 떠 있는지 확인할 것 — 우리 dev EC2의 8080은
Jenkins이고, 백엔드는 blue-green으로 8081↔8084를 오간다. 그래서 포트에 묶이지 않는
nginx 경유 주소를 쓴다.

확인:

```bash
curl -s http://localhost:8080/health
# {"status":"UP"}
```

### 1-4. 에이전트 실행 (Mac)

토큰을 먼저 발급받는다. 프론트 화면에서 복사하거나, API로:

```bash
curl -s -H "Authorization: Bearer <JWT>" \
  http://localhost:8080/api/workspaces/<워크스페이스ID>/agent/install
```

`token` 값을 넣고 실행한다. 세 가지 모드가 있다.

```bash
cd agent

# (a) 수집만 확인 — 서버 없이 동작한다
go run . --print

# (b) 1회 전송
SSAFY_AGENT_SERVER_URL=http://localhost:8080 \
SSAFY_AGENT_TOKEN=wsk_... \
SSAFY_AGENT_HEALTH_URL=http://localhost:8080/health \
go run . --once

# (c) 상시 루프 (기본 60초, 검증 시 짧게)
SSAFY_AGENT_SERVER_URL=http://localhost:8080 \
SSAFY_AGENT_TOKEN=wsk_... \
SSAFY_AGENT_HEALTH_URL=http://localhost:8080/health \
SSAFY_AGENT_INTERVAL=15s \
go run .
```

`.env` 파일로 관리해도 된다 — `agent/.env`에 같은 키를 넣으면 `godotenv`가 읽는다.

### 1-5. 대시보드 확인

```bash
cd frontend
export PATH="$HOME/.local/bin:$PATH"   # Node 22 필요. 기본 v20은 크래시한다
pnpm dev
```

`http://localhost:3000/dashboard/ec2-components` 접속.
30분/1시간 토글, CPU·메모리·디스크·Load 그래프, 컨테이너 목록, 상태 배지를 확인한다.

### 1-6. 로컬 에이전트 삭제

**systemd 등록이 없으므로 지울 것이 거의 없다.**

```bash
# 1) 프로세스 종료
#    포그라운드 실행이면 Ctrl+C. 백그라운드로 돌렸다면:
pkill -f "go run ." ; pkill -f agent_local

# 2) 살아 있는지 확인
pgrep -fl "agent_local|go run" || echo "종료됨"

# 3) 환경변수 파일을 만들었다면 삭제
rm -f agent/.env

# 4) 빌드 산출물 삭제 (선택)
rm -rf agent/dist
```

서버에 쌓인 데이터는 남는다. 3분 뒤 대시보드가 `연결 끊김`으로 바뀐다.
DB까지 비우려면:

```bash
docker exec -e PGPASSWORD=<PW> sixmen-postgres \
  psql -U <USER> -d <DB> -c \
  "DELETE FROM agent_metrics WHERE workspace_id=<ID>;
   UPDATE workspaces SET agent_last_seen_at=NULL, agent_containers=NULL WHERE id=<ID>;"
```

토큰까지 무효화하려면 `agent_token=NULL`도 함께 지우거나, 프론트에서 재발급한다.

---

## 2. dev 서버 실설치

### 2-1. 바이너리 빌드 후 EC2로 전송

**Jenkins CI에 넣지 않는다** — 빌드 이미지에 Go 툴체인이 없다. 로컬에서 빌드해 올린다.

```bash
cd agent
./build.sh                      # dist/ 에 리눅스 바이너리 + install.sh 생성
ssh ubuntu@wassub.example.com 'mkdir -p /home/ubuntu/agent-dist'
scp dist/ssafy-agent-linux-amd64 dist/install.sh \
    ubuntu@wassub.example.com:/home/ubuntu/agent-dist/
```

### 2-2. 백엔드가 그 디렉터리를 보게 한다 (최초 1회)

`scp`로 올린 파일은 EC2 **호스트**에 있지만 Spring은 **컨테이너 안**에서 돌아
보이지 않는다. `infra/docker-compose.dev.yml`의 `backend` 서비스에 추가한다:

```yaml
    volumes:
      - /home/ubuntu/agent-dist:/opt/agent-dist:ro
    environment:
      - AGENT_DIST_PATH=/opt/agent-dist
      - AGENT_PUBLIC_BASE_URL=https://wassub.example.com:8000
      - AGENT_DEFAULT_HEALTH_URL=https://wassub.example.com:8000/api/health
```

이렇게 두면 이후 에이전트를 고칠 때 **`scp`만 다시 하면 되고 백엔드 재배포가 필요 없다.**

확인:

```bash
docker exec project-dev-blue-backend-1 ls -l /opt/agent-dist/
curl -sk -o /tmp/a -w 'code:%{http_code} size:%{size_download}\n' \
  https://wassub.example.com:8000/api/agents/binary
# code:200 이고 size가 실제 파일 크기와 같아야 한다(nginx 절단 여부 확인)
```

### 2-3. 설치

프론트 `/dashboard/ec2-components`에서 명령어를 복사해 EC2에서 실행한다. 형태:

```bash
curl -sSL https://wassub.example.com:8000/api/agents/install.sh | sudo bash -s -- \
  --token=wsk_... \
  --server=https://wassub.example.com:8000 \
  --health-url=http://127.0.0.1:8081/health
```

설치되는 것:

| 경로 | 내용 |
|---|---|
| `/usr/local/bin/ssafy-agent` | 바이너리 |
| `/etc/ssafy-agent.env` | 토큰·서버 주소 (**권한 600**) |
| `/etc/systemd/system/ssafy-agent.service` | `Restart=always`, root 실행 |

root로 도는 이유는 `/var/run/docker.sock`를 읽어 컨테이너 목록을 수집하기 때문이다.

확인:

```bash
systemctl is-active ssafy-agent      # active
systemctl is-enabled ssafy-agent     # enabled (재부팅 후 자동 시작)
journalctl -u ssafy-agent -f         # 60초마다 "sent sample ...: 202"
sudo stat -c '%a' /etc/ssafy-agent.env   # 600
```

### 2-4. 헬스체크 대상 주의

`8081`은 `docker-compose.dev.yml`의 `DEV_BACKEND_PORT`로 정해지는 값이라
blue/green 전환 시 달라질 수 있다. 설치 시점에 확인한다:

```bash
docker ps --format '{{.Names}}\t{{.Ports}}' | grep backend
```

바뀌었으면 env 한 줄을 고치고 재시작한다:

```bash
sudo sed -i 's|8081|<새포트>|' /etc/ssafy-agent.env
sudo systemctl restart ssafy-agent
```

`/health`는 nginx가 백엔드로 프록시하지 않으므로 **외부에서는 404**이고, EC2 내부에서만
200을 받는다. 에이전트만 볼 수 있는 정보라는 점이 이 기능의 요지다.

### 2-5. dev 서버 삭제

```bash
curl -sSL https://wassub.example.com:8000/api/agents/install.sh | sudo bash -s -- --uninstall
```

`systemctl stop/disable` + 바이너리·env·유닛 파일 삭제 + `daemon-reload`를 수행한다.
재실행해도 실패하지 않는다.

확인:

```bash
systemctl is-active ssafy-agent   # inactive (또는 unknown)
ls /etc/ssafy-agent.env           # No such file
```

**서버 데이터는 지우지 않는다.** 3분 뒤 대시보드가 `연결 끊김`으로 바뀌고, 같은
명령어로 재설치하면 **같은 토큰으로 되살아나며 기존 이력도 유지**된다.

---

## 3. 환경변수

### 에이전트 (EC2, `/etc/ssafy-agent.env`)

| 키 | 필수 | 기본 | 의미 |
|---|---|---|---|
| `SSAFY_AGENT_SERVER_URL` | ✅ | — | 수신 서버 주소 |
| `SSAFY_AGENT_TOKEN` | ✅ | — | 워크스페이스 토큰 |
| `SSAFY_AGENT_INTERVAL` | | `60s` | 전송 주기 |
| `SSAFY_AGENT_HEALTH_URL` | | (없음) | 헬스체크 대상. 미설정이면 검사하지 않음 |
| `SSAFY_AGENT_DOCKER_SOCKET` | | `/var/run/docker.sock` | 소켓 경로 (검증용) |

### 백엔드

| 키 | 기본 | 의미 |
|---|---|---|
| `AGENT_PUBLIC_BASE_URL` | `http://localhost:8080` | 설치 명령어에 박히는 주소 |
| `AGENT_DIST_PATH` | `../agent/dist` | 바이너리·스크립트 경로 |
| `AGENT_DEFAULT_HEALTH_URL` | (빈 값) | 설치 명령어에 넣을 헬스체크 URL. 비어 있으면 `--health-url`을 붙이지 않는다(검사 안 함). dev compose는 `/api/health`를 기본값으로 준다 |

---

## 4. 문제 해결

| 증상 | 원인 / 확인 |
|---|---|
| 설치 시 `바이너리 다운로드 실패` | `AGENT_DIST_PATH`에 파일이 없다. `./build.sh` 후 `scp` 했는지, 컨테이너에 볼륨이 마운트됐는지 확인 |
| 전송이 `401` | 토큰 불일치. 프론트에서 재발급했다면 재설치해야 한다 |
| 화면이 계속 `설치 대기` | 첫 샘플이 도착하지 않았다. `journalctl -u ssafy-agent -n 30` 확인 |
| 컨테이너 목록이 비어 있음 | Docker 미사용이거나 소켓 권한 부족. 에이전트는 root로 돌아야 한다 |
| `load1`이 0 | macOS에서 나타날 수 있다(gopsutil 제약). 리눅스에서는 정상값이 나온다 |
| 헬스체크가 `null` | `SSAFY_AGENT_HEALTH_URL` 미설정이거나 대상이 죽었다. 둘을 구분하려면 상태코드가 아니라 `healthLatencyMs`를 본다 |
| 그래프 첫 포인트의 네트워크가 `null` | 정상이다. 누적값 차분에 직전 기준점이 필요하다 |
