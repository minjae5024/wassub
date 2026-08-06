#!/usr/bin/env bash
#
# ssafy-agent 설치/삭제 스크립트.
#
#   설치: curl -sSL {BASE}/api/agents/install.sh | sudo bash -s -- \
#           --token=wsk_xxx --server=https://example.com [--health-url=http://127.0.0.1:8081/health]
#   삭제: curl -sSL {BASE}/api/agents/install.sh | sudo bash -s -- --uninstall
#
# 리눅스 + systemd 전용이다. macOS에는 systemd가 없어 동작하지 않는다
# (로컬 검증은 agent 디렉터리에서 `go run .`으로 한다).

set -euo pipefail

BINARY_PATH=/usr/local/bin/ssafy-agent
ENV_PATH=/etc/ssafy-agent.env
UNIT_PATH=/etc/systemd/system/ssafy-agent.service
SERVICE=ssafy-agent

TOKEN=""
SERVER=""
HEALTH_URL=""
INTERVAL=""
UNINSTALL=false

die() { echo "error: $*" >&2; exit 1; }

# 바이너리에서 버전 문자열을 읽는다. 0.3.0 이전 빌드는 --version을 모르므로 빈
# 값을 돌려주고, 호출부가 그걸 "구버전"으로 해석한다. 여기서 설치를 실패시키면
# 안 된다 — 버전 표시는 부가 정보일 뿐이다.
agent_version() {
  local path="$1" out
  [ -x "$path" ] || return 0
  out="$("$path" -version 2>/dev/null || true)"
  case "$out" in
    [0-9]*) printf '%s' "$out" ;;
  esac
}

for arg in "$@"; do
  case "$arg" in
    --token=*)      TOKEN="${arg#*=}" ;;
    --server=*)     SERVER="${arg#*=}" ;;
    --health-url=*) HEALTH_URL="${arg#*=}" ;;
    --interval=*)   INTERVAL="${arg#*=}" ;;
    --uninstall)    UNINSTALL=true ;;
    *) die "알 수 없는 인자: $arg" ;;
  esac
done

[ "$(id -u)" -eq 0 ] || die "root 권한이 필요하다. sudo로 실행할 것."

# ---------------------------------------------------------------- uninstall
if [ "$UNINSTALL" = true ]; then
  REMOVED_VERSION="$(agent_version "$BINARY_PATH")"

  # 이미 없는 것을 지우려 해도 실패하지 않게 한다(재실행 안전).
  systemctl stop "$SERVICE" 2>/dev/null || true
  systemctl disable "$SERVICE" 2>/dev/null || true
  rm -f "$UNIT_PATH" "$BINARY_PATH" "$ENV_PATH"
  systemctl daemon-reload

  echo
  echo "  ssafy-agent를 삭제했습니다${REMOVED_VERSION:+ (버전 $REMOVED_VERSION)}."
  echo "  서비스·바이너리·환경설정 파일을 모두 지웠습니다."
  echo
  echo "  이미 수집된 데이터는 서버에 그대로 남습니다."
  echo "  3분 뒤 대시보드 상태가 '연결 끊김'으로 바뀝니다."
  echo
  exit 0
fi

# ------------------------------------------------------------------ install
[ -n "$TOKEN" ]  || die "--token 이 필요하다."
[ -n "$SERVER" ] || die "--server 가 필요하다."

command -v curl >/dev/null || die "curl 이 필요하다."
command -v systemctl >/dev/null || die "systemd가 필요하다(이 스크립트는 리눅스 전용)."

# 덮어쓰기 전에 읽어둔다. 마지막에 "이전 → 이후"로 보여주려면 지금이 마지막 기회다.
PREV_VERSION="$(agent_version "$BINARY_PATH")"

echo
echo "  SSAFY EC2 메트릭 에이전트를 설치합니다."
echo "  대상 서버: ${SERVER}"
echo

echo "[1/4] 에이전트 바이너리를 내려받습니다"
TMP_BIN="$(mktemp)"
# shellcheck disable=SC2064
trap "rm -f '$TMP_BIN'" EXIT
# -f: HTTP 에러를 exit code로 올려 잘린 파일을 설치하지 않는다.
curl -fsSL "${SERVER}/api/agents/binary" -o "$TMP_BIN" \
  || die "바이너리 다운로드 실패: ${SERVER}/api/agents/binary"
[ -s "$TMP_BIN" ] || die "다운로드한 바이너리가 비어 있다."

install -m 755 "$TMP_BIN" "$BINARY_PATH"
NEW_VERSION="$(agent_version "$BINARY_PATH")"
echo "      ${BINARY_PATH} ($(du -h "$BINARY_PATH" | cut -f1), 버전 ${NEW_VERSION:-확인 불가})"

echo "[2/4] 환경설정을 기록합니다: $ENV_PATH"
# 토큰이 들어가므로 먼저 권한을 좁히고 나서 내용을 쓴다(경합 방지).
touch "$ENV_PATH"
chmod 600 "$ENV_PATH"
{
  echo "SSAFY_AGENT_SERVER_URL=${SERVER}"
  echo "SSAFY_AGENT_TOKEN=${TOKEN}"
  [ -n "$HEALTH_URL" ] && echo "SSAFY_AGENT_HEALTH_URL=${HEALTH_URL}"
  [ -n "$INTERVAL" ] && echo "SSAFY_AGENT_INTERVAL=${INTERVAL}"
} > "$ENV_PATH"

echo "      서버 주소·토큰 저장 완료 (권한 600, root만 읽기 가능)"

echo "[3/4] systemd 유닛을 등록합니다: $UNIT_PATH"
cat > "$UNIT_PATH" <<EOF
[Unit]
Description=SSAFY EC2 metrics agent
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
# Docker 소켓(/var/run/docker.sock) 접근을 위해 root로 실행한다.
User=root
EnvironmentFile=${ENV_PATH}
ExecStart=${BINARY_PATH}
Restart=always
RestartSec=10

[Install]
WantedBy=multi-user.target
EOF

echo "[4/4] 서비스를 시작합니다"
systemctl daemon-reload
systemctl enable "$SERVICE" >/dev/null 2>&1
systemctl restart "$SERVICE"

# 기동 직후 즉시 죽는 경우(잘못된 토큰 등)를 여기서 잡는다.
sleep 3
if ! systemctl is-active --quiet "$SERVICE"; then
  echo
  echo "  서비스가 시작되지 못했습니다. 최근 로그 20줄:" >&2
  echo >&2
  journalctl -u "$SERVICE" -n 20 --no-pager >&2
  echo >&2
  echo "  토큰이 유효한지, 서버 주소에 접근이 되는지 확인해 주세요." >&2
  exit 1
fi
echo "      부팅 시 자동 시작까지 등록했습니다"

echo
echo "  설치가 끝났습니다 — ssafy-agent ${NEW_VERSION:-(버전 확인 불가)}"
if [ -n "$PREV_VERSION" ] && [ "$PREV_VERSION" != "$NEW_VERSION" ]; then
  echo "  이전에 설치돼 있던 ${PREV_VERSION}을 교체했습니다."
fi
echo
echo "  · 수집 주기: ${INTERVAL:-60s}마다 1회"
echo "  · 헬스체크: ${HEALTH_URL:-미설정 (--health-url 로 지정할 수 있습니다)}"
echo "  · 대시보드에 그래프가 그려지면 연동이 끝난 것입니다(첫 메트릭까지 최대 1분)."
echo

# --version을 모르는 바이너리가 깔렸다는 뜻이다. 서버의 배포 파일이 오래된
# 것이므로, 대시보드에서 서버 사양이 비어 보이는 원인이 된다.
if [ -z "$NEW_VERSION" ]; then
  echo "  ! 내려받은 바이너리가 버전을 알려주지 못합니다. 0.3.0 이전 빌드로 보입니다."
  echo "    서버 사양(CPU 모델·메모리 총량 등)이 수집되지 않습니다."
  echo "    배포 담당자가 agent/build.sh 를 다시 실행해 배포 파일을 갱신해야 합니다."
  echo
fi

echo "  상태 확인: systemctl status ${SERVICE}"
echo "  로그 보기: journalctl -u ${SERVICE} -f"
echo "  삭제하기 : curl -sSL ${SERVER}/api/agents/install.sh | sudo bash -s -- --uninstall"
echo
