#!/usr/bin/env bash
#
# 리눅스용 에이전트 바이너리를 빌드하고 install.sh와 함께 배포 디렉터리에 놓는다.
#
#   ./build.sh              → agent/dist/ 에 생성
#   ./build.sh /some/path   → 지정한 경로에 생성
#
# Jenkins CI에는 넣지 않는다 — 빌드 이미지에 Go 툴체인이 없다. 개발자가 로컬에서
# 실행한 뒤 산출물을 EC2로 scp한다. 자세한 절차는 docs/agent-local-run.md 참고.

set -euo pipefail

cd "$(dirname "$0")"
DEST="${1:-dist}"
mkdir -p "$DEST"

# -s -w: 디버그 심볼/DWARF 제거. 12MB → 8MB 수준으로 줄어든다.
GOOS=linux GOARCH=amd64 go build -ldflags="-s -w" -o "$DEST/ssafy-agent-linux-amd64" .
cp install.sh "$DEST/install.sh"

echo "빌드 완료: $DEST"
ls -lh "$DEST/ssafy-agent-linux-amd64" "$DEST/install.sh"
