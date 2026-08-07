#!/bin/bash
set -e

# =========================================================================
#  Nginx (Docker Container) Port-Switching Blue-Green Deployment Script
#  Usage: ./deploy.sh [backend|frontend|ai] [dev|prod]
# =========================================================================

SERVICE_TYPE=$1  # "backend", "frontend", or "ai"
ENV_TYPE=$2      # "dev" or "prod"

if [[ "$SERVICE_TYPE" != "backend" && "$SERVICE_TYPE" != "frontend" && "$SERVICE_TYPE" != "ai" ]]; then
    echo "❌ Error: Invalid service type. Must be 'backend', 'frontend', or 'ai'"
    exit 1
fi

if [[ "$ENV_TYPE" != "dev" && "$ENV_TYPE" != "prod" ]]; then
    echo "❌ Error: Invalid environment type. Must be 'dev' or 'prod'"
    exit 1
fi

# 0. Docker Compose 커맨드 호환성 처리 (V1 vs V2)
DOCKER_COMPOSE="docker compose"
if ! docker compose version &>/dev/null; then
    DOCKER_COMPOSE="docker-compose"
fi

# 1. 환경 변수 로드
ENV_FILE="infra/.env"
if [ -f "$ENV_FILE" ]; then
    # 주석 및 인라인 주석 제외, 윈도우 개행 문자 제거 후 환경 변수 로드
    export $(grep -v '^\s*#' "$ENV_FILE" | sed 's/#.*//' | tr -d '\r' | xargs)
else
    echo "⚠️ Warning: .env file not found at $ENV_FILE"
fi

# 2. 환경 및 서비스별 포트 상수 정의 (Docker Compose 기동 검증용)
if [ "$ENV_TYPE" = "prod" ]; then
    if [ "$SERVICE_TYPE" = "ai" ]; then
        PORT_A=${PROD_AI_PORT_A:-8087}
        PORT_B=${PROD_AI_PORT_B:-8088}
        PORT_ENV_VAR="PROD_AI_PORT"
        CONTAINER_PORT=8000
    elif [ "$SERVICE_TYPE" = "frontend" ]; then
        PORT_A=${PROD_FE_PORT_A:-3001}
        PORT_B=${PROD_FE_PORT_B:-3002}
        PORT_ENV_VAR="PROD_FRONTEND_PORT"
        CONTAINER_PORT=3000
    else
        PORT_A=${PROD_BE_PORT_A:-8082}
        PORT_B=${PROD_BE_PORT_B:-8083}
        PORT_ENV_VAR="PROD_BACKEND_PORT"
        CONTAINER_PORT=8080
    fi
    COMPOSE_FILE="infra/docker-compose.prod.yml"
else
    if [ "$SERVICE_TYPE" = "ai" ]; then
        PORT_A=${DEV_AI_PORT_A:-8085}
        PORT_B=${DEV_AI_PORT_B:-8086}
        PORT_ENV_VAR="DEV_AI_PORT"
        CONTAINER_PORT=8000
    elif [ "$SERVICE_TYPE" = "frontend" ]; then
        PORT_A=${DEV_FE_PORT_A:-3000}
        PORT_B=${DEV_FE_PORT_B:-3003}
        PORT_ENV_VAR="DEV_FRONTEND_PORT"
        CONTAINER_PORT=3000
    else
        PORT_A=${DEV_BE_PORT_A:-8081}
        PORT_B=${DEV_BE_PORT_B:-8084}
        PORT_ENV_VAR="DEV_BACKEND_PORT"
        CONTAINER_PORT=8080
    fi
    COMPOSE_FILE="infra/docker-compose.dev.yml"
fi

# Nginx 컨테이너 내부의 Upstream 설정 파일 경로
UPSTREAM_CONF="/etc/nginx/conf.d/${ENV_TYPE}_${SERVICE_TYPE}_upstream.conf"

# 3. Nginx 컨테이너 설정을 확인하여 현재 활성화된 컬러 그룹 조회
CURRENT_COLOR=""
if docker exec my-nginx [ -f "$UPSTREAM_CONF" ] 2>/dev/null; then
    CURRENT_COLOR=$(docker exec my-nginx cat "$UPSTREAM_CONF" 2>/dev/null | grep -oE "blue|green" | head -n 1 || echo "")
fi

# 만약 현재 설정파일이 없거나 컬러 정보가 없으면 Green을 활성으로 가정하여 Target을 Blue로 유도
if [ -z "$CURRENT_COLOR" ]; then
    echo "ℹ️ Active Nginx upstream config not found in container. Defaulting Target to blue."
    CURRENT_COLOR="green"
fi

# 4. 배포할 타겟 포트, 컬러 및 프로젝트명 정의
if [ "$CURRENT_COLOR" = "blue" ]; then
    TARGET_COLOR="green"
    TARGET_PORT=$PORT_B
else
    TARGET_COLOR="blue"
    TARGET_PORT=$PORT_A
fi

PROJECT_NAME="project-${ENV_TYPE}-${TARGET_COLOR}"
TARGET_CONTAINER_NAME="project-${ENV_TYPE}-${TARGET_COLOR}-${SERVICE_TYPE}-1"

echo "=========================================================="
echo "🚀 Starting Blue-Green Deployment (Nginx in Docker)"
echo "📂 Service Type   : ${SERVICE_TYPE}"
echo "🌿 Environment    : ${ENV_TYPE}"
echo "📍 Active Color   : ${CURRENT_COLOR}"
echo "🎯 Target Color   : ${TARGET_COLOR}"
echo "🎯 Target Port    : ${TARGET_PORT} (Host Binding)"
echo "🎯 Container Name : ${TARGET_CONTAINER_NAME}:${CONTAINER_PORT} (Internal)"
echo "📦 Project Name   : ${PROJECT_NAME}"
echo "=========================================================="

# docker-compose가 인식할 수 있도록 포트 매핑 환경변수 노출
export ${PORT_ENV_VAR}=$TARGET_PORT

# 5. 새 버전 컨테이너 기동
echo "🏗️ [STEP 1] Starting new ${SERVICE_TYPE} container..."
$DOCKER_COMPOSE --env-file $ENV_FILE -p $PROJECT_NAME -f $COMPOSE_FILE up -d $SERVICE_TYPE

# 6. 신규 컨테이너 헬스체크 대기 (Docker Native Health State 검사 방식)
echo "🔍 [STEP 2] Waiting for the new service (${TARGET_CONTAINER_NAME}) to become healthy..."
SUCCESS=0
for i in {1..30}; do
    # 1) 컨테이너가 실제로 실행 중인지 확인
    IS_RUNNING=$($DOCKER_COMPOSE --env-file $ENV_FILE -p $PROJECT_NAME -f $COMPOSE_FILE ps --filter status=running -q $SERVICE_TYPE || echo "")
    if [ -z "$IS_RUNNING" ]; then
        echo "❌ New container is not running (crashed or failed to start). Aborting health check early."
        break
    fi

    # 2) Docker Daemon이 판단한 Health Status 조회
    HEALTH_STATUS=$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}no-healthcheck{{end}}' "$TARGET_CONTAINER_NAME" 2>/dev/null || echo "not-running")

    if [ "$HEALTH_STATUS" = "healthy" ]; then
        echo "✅ Health check passed! (Docker Status: healthy)"
        SUCCESS=1
        break
    elif [ "$HEALTH_STATUS" = "unhealthy" ]; then
        echo "❌ Container became unhealthy. Aborting health check."
        break
    elif [ "$HEALTH_STATUS" = "no-healthcheck" ]; then
        # 헬스체크 정의가 없는 경우 running 상태이면 성공 처리
        echo "⚠️ No healthcheck defined in compose file. Assuming healthy since it is running."
        SUCCESS=1
        break
    fi

    echo "⏳ Checking... (Attempt $i/30, Docker Health Status: $HEALTH_STATUS)"
    sleep 5
done

# 헬스체크 실패 시 롤백 (구동했던 타겟 컨테이너 정리 및 에러 종료)
if [ $SUCCESS -ne 1 ]; then
    echo "🚨 [ROLLBACK] Health check failed! Cleaning up new container..."
    $DOCKER_COMPOSE --env-file $ENV_FILE -p $PROJECT_NAME -f $COMPOSE_FILE stop $SERVICE_TYPE || true
    $DOCKER_COMPOSE --env-file $ENV_FILE -p $PROJECT_NAME -f $COMPOSE_FILE rm -f $SERVICE_TYPE || true
    echo "❌ Deployment failed."
    exit 1
fi

# 7. Nginx Upstream 설정 파일 생성 및 Nginx Graceful Reload
echo "📝 [STEP 3] Updating Nginx upstream configuration inside container..."
UPSTREAM_NAME="${ENV_TYPE}_${SERVICE_TYPE}"
# 도커 내부망(global-net)을 통해 신규 컨테이너 이름으로 바로 프록시패스 가능하도록 정의
CONFIG_CONTENT="upstream ${UPSTREAM_NAME} { server ${TARGET_CONTAINER_NAME}:${CONTAINER_PORT}; }"

# 이전 백업 파일 임시 생성 (Nginx 컨테이너 내부)
docker exec my-nginx sh -c "[ -f $UPSTREAM_CONF ] && cp $UPSTREAM_CONF ${UPSTREAM_CONF}.bak || true"

# Nginx 컨테이너 내부의 conf.d에 새 upstream 설정 작성
echo "$CONFIG_CONTENT" | docker exec -i my-nginx sh -c "cat > $UPSTREAM_CONF"

echo "🔄 [STEP 4] Testing and Reloading Nginx configuration..."
# Nginx 컨테이너 내부에서 문법 검증 선수행
if docker exec my-nginx nginx -t &>/dev/null; then
    docker exec my-nginx nginx -s reload
    docker exec my-nginx rm -f "${UPSTREAM_CONF}.bak" || true
    echo "🚀 Traffic is now routed to ${TARGET_CONTAINER_NAME}!"
else
    echo "🚨 [ROLLBACK] Nginx configuration test failed! Restoring previous config..."
    # 1. Nginx 설정 원복 (Nginx 컨테이너 내부)
    docker exec my-nginx sh -c "[ -f ${UPSTREAM_CONF}.bak ] && mv ${UPSTREAM_CONF}.bak $UPSTREAM_CONF || rm -f $UPSTREAM_CONF"

    # 2. 이번 단계에서 기동한 신규 컨테이너 회수
    $DOCKER_COMPOSE --env-file $ENV_FILE -p $PROJECT_NAME -f $COMPOSE_FILE stop $SERVICE_TYPE || true
    $DOCKER_COMPOSE --env-file $ENV_FILE -p $PROJECT_NAME -f $COMPOSE_FILE rm -f $SERVICE_TYPE || true

    echo "❌ Deployment aborted due to invalid Nginx configuration."
    exit 1
fi

# 8. 이전 버전 컨테이너 정지 및 제거
OLD_PROJECT_NAME="project-${ENV_TYPE}-${CURRENT_COLOR}"
echo "🧹 [STEP 5] Cleaning up old container..."
if docker ps -a --format '{{.Names}}' | grep -q "${OLD_PROJECT_NAME}-${SERVICE_TYPE}"; then
    $DOCKER_COMPOSE --env-file $ENV_FILE -p $OLD_PROJECT_NAME -f $COMPOSE_FILE stop $SERVICE_TYPE || true
    $DOCKER_COMPOSE --env-file $ENV_FILE -p $OLD_PROJECT_NAME -f $COMPOSE_FILE rm -f $SERVICE_TYPE || true
    echo "✅ Old container from ${OLD_PROJECT_NAME} stopped and removed."
else
    echo "ℹ️ No old container running to clean up."
fi

# 9. Docker 미사용 이미지 정리 (Docker CLI 표준 명령어 사용)
echo "🧹 [STEP 6] Pruning unused docker images..."
docker image prune -f || true

echo "🎉 Zero-Downtime Deployment completed successfully!"
