# EC2 메트릭 수집 에이전트 — 작업 완료 조건

설계 문서: [2026-08-04-ec2-agent-metrics-design.md](./2026-08-04-ec2-agent-metrics-design.md)
실행 가이드: [agent-local-run.md](../../agent-local-run.md)

작성일: 2026-08-04 · 목표 완료: 2026-08-10 발표 전

## 검증 현황 (2026-08-05 로컬 실측)

| 게이트 | 결과 |
|---|---|
| G0 에이전트 수집 | ✅ 9/9 통과 |
| G1 로컬 종단 | ✅ 통과 (G1-4 재발급, G1-29~38 화면 실물은 아래 참고) |
| G2 dev EC2 실설치 | ⏸ **사용자가 직접 수행** (install.sh는 `bash -n` + 가드 동작까지 검증) |
| G3 회귀 | ✅ 백엔드 1062개 전부 통과, 프론트 lint·typecheck·build 통과 |

**구현 중 실제로 발견해 고친 결함 2건** (둘 다 무관한 기존 테스트를 깨뜨렸다):

1. `columnDefinition = "jsonb"` → H2가 `Unknown data type: "JSONB"`로 스키마 생성을
   중단해 무관한 `@DataJpaTest` **25개**가 실패했다. `@JdbcTypeCode(SqlTypes.JSON)`만
   남기고 `columnDefinition`을 제거해 해결(Postgres에서는 여전히 jsonb로 생성된다).
2. `AgentTokenFilter`가 `WorkspaceRepository`를 생성자 주입 → 리포지토리가 없는
   `@WebMvcTest` 슬라이스에서 컨텍스트 로딩이 깨져 Mattermost 컨트롤러 테스트 **9개**가
   실패했다. `ObjectProvider` 지연 조회로 해결.

## 판정 원칙

- 각 조건은 **실행 가능한 명령 또는 화면 관찰**로 판정한다. "구현했다"는 완료
  근거가 아니다.
- 조건 하나라도 미달이면 그 단계는 미완료다. 부분 통과를 "거의 완료"로 보고하지
  않는다.
- 단계는 순서대로 게이트다. **G1을 통과하지 못하면 G2를 시도하지 않는다** —
  로컬에서 안 되는 것이 EC2에서 될 이유가 없고, 원인 분리만 어려워진다.

---

## G0. 에이전트 수집 (서버 불필요)

에이전트가 새 필드(컨테이너·헬스체크)를 포함한 페이로드를 만들 수 있다.

| # | 조건 | 판정 |
|---|---|---|
| G0-1 | `--print`가 유효한 JSON을 출력한다 | `cd agent && go run . --print \| jq .` → 파싱 성공 |
| G0-2 | 기존 시스템 필드가 채워진다 | 출력에 `cpuPercent > 0`, `memoryUsedPercent > 0`, `uptimeSeconds > 0` |
| G0-3 | Docker 컨테이너 목록이 채워진다 | `--print` 출력의 `containers` 배열 길이 ≥ 1 (로컬에 컨테이너가 떠 있을 때). 각 원소에 `name`, `state`, `status`, `image` 존재 |
| G0-4 | 컨테이너 이름에 선행 `/`가 없다 | `containers[].name`이 `/`로 시작하지 않음 |
| G0-5 | Docker 미사용 환경에서 죽지 않는다 | 소켓 경로를 임시로 바꿔 실행 → 프로세스가 정상 종료하고 `containers`가 `[]`, 나머지 필드는 정상 |
| G0-6 | 헬스체크 미설정 시 건너뛴다 | `SSAFY_AGENT_HEALTH_URL` 없이 `--print` → `healthStatusCode`가 `null` |
| G0-7 | 헬스체크 설정 시 상태코드·응답시간이 담긴다 | 로컬 Spring 기동 후 `SSAFY_AGENT_HEALTH_URL=http://localhost:8080/health go run . --print` → `healthStatusCode: 200`, `healthLatencyMs > 0` |
| G0-8 | 헬스체크 대상이 죽어도 샘플은 전송 가능하다 | 존재하지 않는 포트를 지정 → `healthStatusCode: null` 또는 `0`, 나머지 필드 정상, 프로세스 정상 종료 |
| G0-9 | 페이로드에 `workspaceId`가 없다 | `--print` 출력에 `workspaceId` 키가 존재하지 않음 (서버가 토큰으로 판정하므로) |

**참고**: macOS는 `load1/5/15`가 0으로 나올 수 있다(gopsutil 제약). 이는 G0 실패가
아니며 G2(리눅스)에서 0이 아닌 값을 확인한다.

---

## G1. 로컬 종단 (Spring + ngrok, 에이전트는 Mac에서 실행)

### G1-A. 토큰 발급

| # | 조건 | 판정 |
|---|---|---|
| G1-1 | 설치 정보 조회가 토큰을 생성해 반환한다 | `GET /api/workspaces/{id}/agent/install` (JWT) → 200, `token`이 `wsk_`로 시작, `status: "PENDING"`, `lastSeenAt: null` |
| G1-2 | **재조회 시 같은 토큰이 나온다 (멱등)** | 위 요청을 2회 → 두 응답의 `token`이 동일. DB `workspaces.agent_token`도 변경 없음 |
| G1-3 | 응답에 완성된 설치 명령어가 담긴다 | `installCommand`에 `--token=`, `--server=`가 포함되고 `{BASE}`가 실제 URL로 치환되어 있음 (프론트가 조립하지 않음) |
| G1-4 | 재발급은 새 토큰을 만든다 | `POST .../agent/token/regenerate` → 이전과 다른 토큰. 이전 토큰으로 메트릭 전송 시 401 |
| G1-5 | JWT 없이 호출하면 거부된다 | 헤더 없이 `GET .../agent/install` → 401 |

### G1-B. 수신 인증

| # | 조건 | 판정 |
|---|---|---|
| G1-6 | 유효한 토큰으로 전송하면 저장된다 | `--once` 실행 → 202. `agent_metrics` 행 1건 증가 |
| G1-7 | 토큰 없이 전송하면 거부된다 | `curl -X POST /api/agents/metrics -d '{}'` (헤더 없음) → **401**, `agent_metrics` 행 증가 없음 |
| G1-8 | 잘못된 토큰은 거부된다 | `Authorization: Bearer wsk_wrong` → **401**, 행 증가 없음 |
| G1-9 | JWT로는 수신 endpoint를 쓸 수 없다 | 유효한 JWT를 Bearer로 전송 → 401 (에이전트 토큰이 아니므로) |
| G1-10 | **body의 workspaceId를 신뢰하지 않는다** | 워크스페이스 A의 토큰으로 `{"workspaceId": <B의 id>, ...}` 전송 → 저장된 행의 `workspace_id`가 **A**임 |
| G1-11 | 토큰이 로그에 남지 않는다 | 위 401 케이스 실행 후 서버 로그 확인 → 토큰 문자열(`wsk_...`)이 출력되지 않음. `method`/`path`만 기록 |

### G1-C. 적재

| # | 조건 | 판정 |
|---|---|---|
| G1-12 | 시계열이 INSERT로 쌓인다 | 루프 모드로 3분 실행 → `agent_metrics` 행 3건 내외 (60초 간격) |
| G1-13 | `last_seen_at`이 갱신된다 | 전송 전후 `workspaces.agent_last_seen_at` 비교 → 최신 시각으로 변경 |
| G1-14 | **컨테이너는 UPDATE로 덮어쓴다** | 루프 3회 후 `workspaces.agent_containers`가 최신 1건이고, 컨테이너 이력 테이블/행이 늘지 않음 |
| G1-15 | 헬스체크 결과가 같은 행에 담긴다 | `agent_metrics`의 최신 행에 `health_status_code`, `health_latency_ms`가 채워짐 |
| G1-16 | 인덱스가 생성됐다 | `\d agent_metrics` → `(workspace_id, collected_at DESC)` 인덱스 존재 |

### G1-D. 조회 API

| # | 조건 | 판정 |
|---|---|---|
| G1-17 | 상태가 PENDING → HEALTHY로 바뀐다 | 첫 전송 후 `GET .../agent/install` → `status: "HEALTHY"` |
| G1-18 | **3분 초과 시 DISCONNECTED가 된다** | 에이전트 중단 후 3분 경과 → `status: "DISCONNECTED"`. (`agent_last_seen_at`을 과거로 직접 UPDATE해 즉시 검증해도 된다) |
| G1-19 | range=30m/1h가 각각 동작한다 | `GET .../agent/metrics?range=30m`, `?range=1h` → 둘 다 200, 포인트 배열 반환 |
| G1-20 | 버킷 집계가 적용된다 | 응답 포인트의 타임스탬프가 1분 경계에 정렬됨. 같은 분에 2건을 넣어도 포인트는 1개 |
| G1-21 | **네트워크가 속도로 변환된다** | 응답의 네트워크 값이 누적 바이트가 아니라 bytes/sec (첫 포인트는 `null` 또는 0 허용 — 직전 기준점이 없으므로) |
| G1-22 | 잘못된 range는 거부된다 | `?range=99h` → 400 |
| G1-23 | 타 워크스페이스 조회가 막힌다 | 다른 사용자 JWT로 조회 → 403 또는 404 |
| G1-24 | JWT 없이 조회 불가 | 헤더 없이 조회 → 401 |

### G1-E. 설치 파일 배포

| # | 조건 | 판정 |
|---|---|---|
| G1-25 | 스크립트를 인증 없이 받을 수 있다 | `curl -s {BASE}/api/agents/install.sh` → 200, 셸 스크립트 텍스트 |
| G1-26 | **바이너리가 온전히 전송된다** | `curl -o /tmp/a -w '%{http_code} %{size_download}' {BASE}/api/agents/binary` → 200이고 `size_download`가 실제 파일 크기와 **정확히 일치** |
| G1-27 | 바이너리가 실행 가능한 리눅스 ELF다 | `file /tmp/a` → `ELF 64-bit LSB executable, x86-64` |
| G1-28 | `/health`가 200 UP을 반환한다 | `curl localhost:8080/health` → 200, `{"status":"UP"}` |

### G1-F. 프론트

| # | 조건 | 판정 |
|---|---|---|
| G1-29 | PENDING 상태에서 설치 명령어가 보인다 | 화면에 설치 명령어 + 복사 버튼. 복사 버튼이 실제로 클립보드에 복사 |
| G1-30 | 차트 4개가 렌더링된다 | CPU / 메모리 / 디스크 / Load1 라인 차트가 데이터 포인트 수만큼 그려짐 |
| G1-31 | **차트 라이브러리 의존성이 추가되지 않았다** | `git diff frontend/package.json` → 변경 없음 |
| G1-32 | range 토글이 동작한다 | 30분/1시간 전환 시 재요청이 발생하고 그래프가 갱신됨 |
| G1-33 | 전환에 애니메이션이 있다 | CSS transition으로 선이 부드럽게 변형 (점프하지 않음) |
| G1-34 | 컨테이너 목록이 표시된다 | 이름·상태 배지·`status` 문자열이 컨테이너 수만큼 렌더링 |
| G1-35 | 상태 배지가 3상태를 구분한다 | PENDING / HEALTHY / DISCONNECTED 각각 다른 표시 + 마지막 수신 시각 |
| G1-36 | 데이터가 없을 때 깨지지 않는다 | 메트릭 0건인 워크스페이스에서 화면 진입 → 빈 상태 안내, 콘솔 에러 없음 |
| G1-37 | **기존 대시보드 위젯을 건드리지 않았다** | `git diff frontend/src/features/dashboard/widgets.ts` → 변경 없음 |
| G1-38 | 신규 페이지가 기존 패턴 위치에 있다 | `app/(service)/dashboard/ec2-components/page.tsx` 존재 |

---

## G2. dev EC2 실설치

**G1 전체 통과 후에만 진행한다.**

| # | 조건 | 판정 |
|---|---|---|
| G2-1 | 바이너리를 EC2로 올릴 수 있다 | `./build.sh && scp ... ubuntu@wassub.example.com:/home/ubuntu/agent-dist/` 성공 |
| G2-2 | 컨테이너가 그 파일을 본다 | `docker exec <backend> ls -l /opt/agent-dist/` → 바이너리 존재, 크기 일치 |
| G2-3 | **공개 URL로 바이너리를 받을 수 있다** | EC2에서 `curl -sk -o /tmp/a -w '%{http_code} %{size_download}' https://wassub.example.com:8000/api/agents/binary` → 200 + 크기 일치 (nginx 8MB 통과 최종 확인) |
| G2-4 | 설치 명령어 한 줄로 설치가 끝난다 | 프론트에서 복사한 명령어를 SSH에 붙여넣기 → 추가 입력 없이 완료 |
| G2-5 | systemd에 등록되어 실행 중이다 | `systemctl is-active ssafy-agent` → `active` |
| G2-6 | 재부팅 후에도 살아난다 | `systemctl is-enabled ssafy-agent` → `enabled` |
| G2-7 | **토큰 파일 권한이 600이다** | `sudo stat -c '%a' /etc/ssafy-agent.env` → `600` |
| G2-8 | 프로세스 재시작이 자동이다 | `sudo kill <pid>` → 수 초 내 `active` 복귀 (`Restart=always`) |
| G2-9 | 60초 주기로 전송된다 | `journalctl -u ssafy-agent -f` → 60초 간격 전송 로그, 상태 202 |
| G2-10 | **리눅스에서 load가 0이 아니다** | 화면 또는 DB의 `load1` > 0 |
| G2-11 | **컨테이너 6개가 화면에 보인다** | backend, frontend, nginx, postgres, redis, jenkins 표시 |
| G2-12 | `(healthy)` 상태가 보인다 | `status` 문자열에 `Up ... (healthy)` 포함 |
| G2-13 | 내부 헬스체크가 성공한다 | `health_status_code: 200` (외부 미노출 포트 `127.0.0.1:8081/health` 대상) |
| G2-14 | 프론트에서 실데이터 그래프가 보인다 | dev 프론트 접속 → 30분/1시간 그래프에 실제 값 |
| G2-15 | **삭제 명령어가 동작한다** | `--uninstall` 실행 → `systemctl is-active` → `inactive`. 바이너리·env·유닛 파일 모두 삭제됨 |
| G2-16 | 삭제 후 상태가 전환된다 | 3분 경과 → 화면이 `DISCONNECTED` |
| G2-17 | **재설치 시 같은 토큰으로 되살아난다** | 같은 명령어로 재설치 → 수 분 내 `HEALTHY` 복귀, 기존 메트릭 이력 유지 |

---

## G3. 회귀 (기존 기능 무손상)

| # | 조건 | 판정 |
|---|---|---|
| G3-1 | 백엔드 테스트가 전부 통과한다 | `cd backend && ./gradlew test` → 실패 0건 |
| G3-2 | 프론트 정적 검사를 통과한다 | `cd frontend && pnpm check` (= `lint` + `typecheck` + `build`) → 에러 0건. **Node 22 필요** (`~/.local/bin`; 기본 v20은 크래시) |
| G3-3 | 신규 프론트 코드에 vitest 검사가 있다 | `pnpm vitest run src/features/agent` → 통과. (이 리포에는 범용 `test` 스크립트가 없다 — `test:notion`처럼 기능별로 존재하므로 경로를 직접 지정한다) |
| G3-4 | **`SecurityConfig`를 수정하지 않았거나, 추가만 했다** | `git diff` → 기존 `PUBLIC_PATHS` 항목·기존 matcher 삭제/변경 없음. 신규 permitAll 3개(수신 POST, install.sh GET, binary GET)만 추가 |
| G3-5 | actuator 의존성을 추가하지 않았다 | `git diff backend/build.gradle` → 변경 없음 |
| G3-6 | nginx 설정을 수정하지 않았다 | EC2의 `default.conf` 변경 없음 |
| G3-7 | 기존 인증이 그대로 동작한다 | 로그인 → 대시보드 → GitLab/Jira 화면 진입 정상 |
| G3-8 | **바이너리가 git에 커밋되지 않았다** | `git ls-files \| grep ssafy-agent-linux` → 결과 없음. 현재 `.gitignore`에 agent 관련 항목이 없으므로 `agent/dist/` 등록이 필요하다 |
| G3-9 | 스크립트는 커밋되었다 | `git ls-files agent/` → `install.sh`, `build.sh` 포함 |

---

## 범위 밖 (완료 조건이 아님)

아래는 **의도적으로 구현하지 않으며**, 없다는 이유로 미완료 판정하지 않는다.

- 메트릭 보존/삭제 스케줄러 (근거: 6주간 6MB)
- 전송 실패 재시도·버퍼링 (1회 실패는 로그만 남기고 다음 tick)
- 24시간·7일 range (버킷 매핑 enum에 한 줄로 추가 가능하도록만 설계)
- 컨테이너별 CPU/메모리, `restartCount`
- 컨테이너 상태 이력 (최신 스냅샷만)
- 프론트에서 헬스체크 URL 변경 (SSRF 회피 — 설치 인자 고정)
- 임계값 알림·경보
- 워크스페이스당 다중 EC2
- 대시보드 위젯 통합 (전용 페이지로 대체)
- 설치 완료 통보 API (첫 메트릭 도착이 곧 완료 신호)
- 루트(`/`) 외 추가 파티션 디스크 사용률

## 미해결 리스크

| 리스크 | 영향 | 대응 |
|---|---|---|
| `DEV_BACKEND_PORT` 변경 시 헬스체크 URL이 무효화 | 헬스체크만 실패, 메트릭은 정상 | `/etc/ssafy-agent.env` 수정 + `systemctl restart` |
| dev 재배포 시 blue/green 전환으로 포트 변동 | 위와 동일 | 설치 시점 `docker ps`로 확인 |
| ngrok 무료 URL 변경 (로컬 단계) | 이미 설치된 에이전트가 전송 실패 | 고정 도메인 사용 |
