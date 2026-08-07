# ssafy-agent

SSAFY 교육생 EC2에 설치되어 시스템 메트릭(CPU/메모리/디스크/네트워크/Load Average/uptime)을
수집하고, HTTPS로 우리 서버에 Push하는 단일 Go 바이너리다.

## 현재 범위

수집 → 전송 → 저장 → 조회 → 시각화까지 **전 구간이 구현되어 있다.**

| 포함 | 미포함 |
|---|---|
| gopsutil 기반 수집 | 전송 실패 재시도·버퍼링 (1회 실패는 로그만) |
| Docker 컨테이너 목록 (소켓 직접 조회) | 컨테이너별 CPU/메모리 (`/containers/{id}/stats` 필요) |
| 헬스체크 (상태코드 + 응답시간) | 프론트에서 헬스체크 URL 변경 (SSRF 회피로 설치 인자 고정) |
| `--print` / `--once` / 상시 루프 3가지 실행 모드 | 메트릭 보존(삭제) 스케줄러 |
| `install.sh` (설치 + `--uninstall`), systemd 등록 | 24시간·7일 range (버킷 enum 한 줄로 확장 가능) |
| Spring 수신·조회 API, 프론트 대시보드 | |

- 실행·설치·삭제 절차: [`../../docs/agent-local-run.md`](../../docs/agent-local-run.md)
- 설계 근거: [설계 문서](../../docs/superpowers/specs/2026-08-04-ec2-agent-metrics-design.md)

`install.sh`는 **리눅스 + systemd 전용**이다. macOS에는 systemd가 없어 로컬에서는
`go run .`으로 직접 실행한다.

## 코드 구조

```
agent/
  go.mod / go.sum   모듈 정의, gopsutil v4 의존성
  main.go           플래그 파싱 + 실행 모드 분기 + 루프/종료 처리
  config.go         환경변수 → Config
  metrics.go        Metrics·Container 구조체, sampleId 생성
  collect.go        gopsutil 호출 → Metrics (항목별 실패 허용)
  containers.go     docker.sock 직접 조회 → []Container
  health.go         지정 URL GET → 상태코드 + 응답시간
  send.go           Metrics → JSON → HTTP POST
  install.sh        EC2 설치/삭제 스크립트 (리눅스 전용)
  build.sh          리눅스 바이너리 빌드 + install.sh 복사
```

파일이 이렇게 나뉜 이유는 `collect.go`만 gopsutil에 의존하도록 격리하기 위해서다.
수집 로직을 바꿔도 `send.go`/`main.go`는 그대로고, 반대로 전송 방식을 바꿔도
`collect.go`는 건드리지 않는다.

### 각 파일의 역할

- **`metrics.go`** — 전송 페이로드의 형태(`Metrics`)를 정의한다. `sampleId`는
  `crypto/rand`로 직접 만든 UUID v4 문자열이다(외부 UUID 라이브러리를 쓰지 않음).
  재시도로 같은 샘플이 서버에 두 번 도착했을 때 중복을 걸러내는 근거가 된다.
- **`collect.go`** — CPU/CPU 코어 수/메모리/디스크(`/`)/네트워크 누적 바이트/Load
  Average/uptime을 gopsutil로 읽는다. 한 항목이 실패해도 나머지 수집을 막지 않고,
  실패한 항목은 0으로 두고 로그만 남긴다(부분 실패 허용).
- **`config.go`** — `SSAFY_AGENT_SERVER_URL`, `SSAFY_AGENT_TOKEN`,
  `SSAFY_AGENT_INTERVAL`(기본 60초), `SSAFY_AGENT_HEALTH_URL` 네 환경변수를 읽는다.
  `install.sh`가 이 이름들을 그대로 `/etc/ssafy-agent.env`에 쓰고 systemd
  `EnvironmentFile`로 주입한다.
- **`containers.go`** — `/var/run/docker.sock`에 `GET /containers/json`을 보내
  이름·상태·`Status` 문자열·이미지·포트를 뽑는다. `net/http`의 `DialContext`만 유닉스
  소켓으로 바꿔 쓰므로 **Docker SDK 의존성이 없다.** 소켓이 없으면(Docker 미사용)
  빈 배열을 반환해 나머지 수집을 막지 않는다. 이름순으로 정렬한다 — Docker가 주는
  순서는 보장이 없어 정렬하지 않으면 내용이 같아도 매 샘플 JSON이 달라진다.
- **`health.go`** — 지정 URL에 GET을 보내 상태코드와 응답시간(ms)을 반환한다. URL이
  비어 있으면 `nil`을 반환해 "검사 안 함"과 "검사 실패"를 구분한다. 리다이렉트는
  따라가지 않는다(최종 목적지 상태가 섞이면 판정이 흐려진다).
- **`send.go`** — `Metrics`를 JSON으로 만들어 `{ServerURL}/api/agents/metrics`에
  POST한다. 토큰이 설정돼 있으면 `Authorization: Bearer {TOKEN}` 헤더를 붙인다.
- **`main.go`** — `--print`/`--once`/기본 루프 세 모드로 분기한다. 루프 모드는
  `SIGINT`/`SIGTERM`을 받으면 다음 tick을 기다리지 않고 바로 종료한다. `--version`은
  설정을 읽기 전에 처리해 버전만 출력하고 끝낸다(install.sh가 이 값을 읽는다).

## 실행 모드

| 모드 | 명령 | 서버 필요 | 동작 |
|---|---|---|---|
| print | `go run . --print` | ❌ | 1회 수집 → stdout에 JSON 출력, 전송 없음 |
| once | `go run . --once` | ✅ | 1회 수집 → 1회 POST → 결과(상태 코드) 출력 후 종료 |
| loop(기본) | `go run .` | ✅ | 시작 즉시 1회 전송 후, `SSAFY_AGENT_INTERVAL` 간격으로 반복 |
| version | `go run . --version` | ❌ | 버전 문자열만 출력 후 종료. 설치 스크립트가 설치된 버전을 확인하는 데 쓴다 |

## 동작 흐름

```mermaid
sequenceDiagram
    participant Main as main.go
    participant Collect as collect.go
    participant GopsUtil as gopsutil
    participant Send as send.go
    participant Server as 수신 서버(향후 Spring)

    Main->>Collect: Collect()
    Collect->>GopsUtil: cpu/mem/disk/net/load/host 조회
    GopsUtil-->>Collect: 각 지표 값 (실패 시 로그만 남기고 0)
    Collect-->>Main: Metrics{ sampleId, ... }

    alt --print
        Main->>Main: JSON 직렬화 → stdout 출력 (종료)
    else --once 또는 기본 루프
        Main->>Send: Send(ctx, cfg, Metrics)
        Send->>Server: POST /api/agents/metrics<br/>Authorization: Bearer {TOKEN}
        Server-->>Send: 상태 코드 (202 등)
        Send-->>Main: 상태 코드 / 에러
        Main->>Main: 로그 출력
        opt 기본 루프 모드
            Main->>Main: interval만큼 대기 후 반복
        end
    end
```

## 메트릭 필드

| 필드 | 의미 | gopsutil 소스 |
|---|---|---|
| `sampleId` | 이 샘플의 고유 ID (중복 전송 판별용) | 자체 생성 (crypto/rand) |
| `agentVersion` | 에이전트 버전 문자열 | 코드 상수 |
| `collectedAt` | 수집 시각(UTC) | — |
| `cpuPercent` | 최근 1초 CPU 전체 사용률(%) | `cpu.Percent` |
| `logicalCpuCount` | 논리 CPU 코어 수 | `cpu.Counts` |
| `memoryUsedPercent` | 메모리 사용률(%) | `mem.VirtualMemory` |
| `diskUsedPercent` | 루트 파티션(`/`) 사용률(%) | `disk.Usage` |
| `networkRxBytesTotal` / `networkTxBytesTotal` | 부팅 후 누적 수신/송신 바이트 (속도 아님) | `net.IOCounters` |
| `load1` / `load5` / `load15` | 1/5/15분 평균 Load — **리눅스 전용 개념** | `load.Avg` |
| `uptimeSeconds` | 부팅 후 경과 시간(초) | `host.Info` |
| `healthStatusCode` / `healthLatencyMs` | 헬스체크 결과. 미설정이면 둘 다 `null` | — (`health.go`) |
| `containers[]` | `name`/`state`/`status`/`image`/`ports`/`createdAt`. Docker 미사용이면 `[]` | — (`containers.go`) |

**페이로드에 `workspaceId`가 없다.** 워크스페이스는 서버가 `Authorization` 헤더의
토큰으로만 판정한다 — 에이전트가 body에 담게 하면 토큰 소유자가 남의 워크스페이스에
데이터를 밀어넣을 수 있다.

네트워크 값은 누적값 그대로 전송한다. 초당 속도(`bytes/sec`)로 바꾸는 계산은
에이전트가 아니라 서버가 두 샘플을 비교해서 한다 — 에이전트를 무상태로 유지하기
위해서다(재시작·전송 실패가 있어도 계산 기준점이 깨지지 않는다).

## 알려진 제한사항

- **Windows에서 `load1/5/15`는 항상 0** — Windows에는 load average 개념이 없어서
  gopsutil이 값을 주지 못한다. macOS는 정상값이 나온다(2026-08-05 실측: `load1=19.5`).
- **재시도 없음** — 전송 1회 실패하면 그냥 로그만 남기고 다음 tick으로 넘어간다.
  재시도/버퍼링은 2차 구현 범위다.
- **`disk.Usage("/")`는 단일 파티션만** — 추가 EBS 볼륨 등은 다루지 않는다.
- **컨테이너 목록에 리소스 사용량이 없다** — `/containers/json`에 없는 값이라
  컨테이너마다 `/containers/{id}/stats`를 따로 호출해야 하고, CPU %를 얻으려면 각각
  2초 스트림이 필요하다(컨테이너 6개면 12초). EC2 전체 CPU 그래프가 이미 있어
  제외했다. `restartCount`도 같은 이유로 빼고 `state: restarting` + `Status`
  문자열로 대체한다.
- **Docker 소켓 접근에 root가 필요하다** — systemd 유닛이 `User=root`로 돈다.
- **헬스체크 URL은 설치 시 고정된다** — 서버가 URL을 내려주는 구조는 에이전트가 EC2
  내부에서 임의 주소(IMDS `169.254.169.254` 등)를 때리게 만들어 SSRF가 된다.
  변경하려면 `/etc/ssafy-agent.env` 수정 + `systemctl restart`.
