# ssafy-agent 실행 방법

코드가 뭘 하는지는 [`README.md`](README.md)를 본다. 이 문서는 **에이전트 단독 실행**
명령어만 다룬다.

> Spring·프론트까지 띄우는 종단 절차(ngrok 수신, dev 서버 설치·삭제)는
> [`../../docs/agent-local-run.md`](../../docs/agent-local-run.md)를 본다.

## 사전 준비

- Go 1.24 이상 (개발 시 검증한 버전: `go1.26.5`)

```bash
go version
```

`go`가 안 잡히면 설치 직후 새 터미널을 열어야 한다(PATH 갱신은 기존에 열린 셸에는
반영되지 않는다).

## 빌드

```bash
cd agent
go build ./...
```

EC2 배포용 리눅스 바이너리:

```bash
./build.sh          # dist/ 에 바이너리 + install.sh 생성
```

## 모드별 실행

### 1. `--print` — 서버 없이 수집만 확인

```bash
cd agent
go run . --print
```

```json
{
  "sampleId": "...",
  "cpuPercent": 23.6,
  "memoryUsedPercent": 47,
  "healthStatusCode": null,
  "containers": [
    { "name": "sixmen-postgres", "state": "running",
      "status": "Up 3 minutes (healthy)", "image": "postgres:15-alpine",
      "ports": "5432->5432/tcp" }
  ]
}
```

`containers`가 비어 있으면 Docker가 안 떠 있거나 소켓에 접근할 수 없다는 뜻이다
(에러가 아니라 정상 동작 — 나머지 지표는 그대로 수집된다).

`healthStatusCode`는 `SSAFY_AGENT_HEALTH_URL`을 주지 않으면 `null`이다.

### 2. `--once` — 실제 HTTP 전송까지 확인

Spring 수신 API(`POST /api/agents/metrics`)가 구현되어 있으므로 별도 테스트 서버가
필요 없다. **워크스페이스 토큰**이 필요하다 — 프론트 설치 화면에서 복사하거나
`GET /api/workspaces/{id}/agent/install`(JWT)로 받는다.

```bash
cd agent
SSAFY_AGENT_SERVER_URL="http://localhost:8080" \
SSAFY_AGENT_TOKEN="wsk_..." \
SSAFY_AGENT_HEALTH_URL="http://localhost:8080/health" \
go run . --once
```

```
collect: ok
send: 202
sampleId: d9362f48-9faf-439b-9eea-0c01fdbf2224
```

`202`가 아니면 아래 트러블슈팅을 본다.

### 3. 기본 모드 — 상시 루프

```bash
cd agent
SSAFY_AGENT_SERVER_URL="http://localhost:8080" \
SSAFY_AGENT_TOKEN="wsk_..." \
SSAFY_AGENT_INTERVAL="15s" \
go run .
```

시작 즉시 1회 전송하고, 이후 `SSAFY_AGENT_INTERVAL` 간격(기본 60초)으로 반복
전송한다. `Ctrl+C`로 종료하면 다음 tick을 기다리지 않고 바로 멈춘다.

검증 시에는 위처럼 간격을 짧게 준다. 실제 설치는 기본 60초를 쓴다.

## 환경변수

`agent/.env` 파일에 넣어도 된다(`godotenv`가 읽는다). EC2에서는 `install.sh`가
`/etc/ssafy-agent.env`에 같은 키를 쓴다.

| 변수 | 필수 | 기본값 | 설명 |
|---|---|---|---|
| `SSAFY_AGENT_SERVER_URL` | `--once`/기본 루프에서 필수 | 없음 | 수신 서버 base URL. `/api/agents/metrics`가 뒤에 붙는다 |
| `SSAFY_AGENT_TOKEN` | 실제 전송 시 필수 | 없음 | 워크스페이스 토큰. `Authorization: Bearer`로 전송 |
| `SSAFY_AGENT_INTERVAL` | 아니오 | `60s` | Go `time.ParseDuration` 형식(`30s`, `2m` 등) |
| `SSAFY_AGENT_HEALTH_URL` | 아니오 | 없음 | 헬스체크 대상. 미설정이면 검사하지 않는다 |
| `SSAFY_AGENT_DOCKER_SOCKET` | 아니오 | `/var/run/docker.sock` | 소켓 경로. Docker 부재 상황 검증용 |

## 리눅스 환경 교차 확인

`load1/5/15`가 실제 리눅스에서 나오는지 확인하려면 `golang` 이미지로 같은 코드를
돌린다.

```bash
docker run --rm -v "$(pwd):/app" -w /app golang:latest go run . --print
```

컨테이너 안 수치는 Docker가 쓰는 리눅스 VM 내부 값이라 호스트와 다르게 나오는 게
정상이다 — 이 확인의 목적은 정확도가 아니라 **리눅스에서 값이 나오는지** 하나다.
정확한 수치는 실제 EC2에서만 확정된다.

컨테이너 안에서는 호스트 소켓이 안 보이므로 `containers`가 비어 있다. 함께 보려면
`-v /var/run/docker.sock:/var/run/docker.sock`를 추가한다.

## 트러블슈팅

| 증상 | 원인 | 조치 |
|---|---|---|
| `go: command not found` | PATH 미갱신 | 새 터미널 열기 |
| `SSAFY_AGENT_SERVER_URL is required` | 환경변수 미설정 | 위 예시처럼 값 지정 |
| `send: 401` | 토큰이 없거나 틀렸다 | 프론트에서 토큰 재확인. 재발급했다면 새 값을 써야 한다 |
| `send failed: ... connection refused` | 수신 서버가 안 떠 있음 | Spring 기동 확인 (`curl localhost:8080/health`) |
| `containers`가 항상 `[]` | Docker 미실행 또는 소켓 권한 부족 | `docker ps` 확인. EC2에서는 에이전트가 root로 돌아야 한다 |
| `collect: docker unavailable` 로그 | 위와 같음 | Docker를 쓰지 않는다면 무시해도 된다 |
| `load1`이 0 | Windows에서 실행 | 리눅스/macOS에서는 값이 나온다 |
| `disk.Usage` 경고 | `/` 경로가 없는 환경 | Windows에서는 시스템 드라이브로 매핑되므로 무시 가능 |
