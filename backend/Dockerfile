# 1. 빌더 스테이지 (의존성 캐싱 및 컴파일)
FROM gradle:8-jdk21-alpine AS builder
WORKDIR /home/gradle/project

# 소스 파일 복사
COPY --chown=gradle:gradle . .

# Gradle 캐시 마운트를 활용하여 컴파일 실행
RUN --mount=type=cache,target=/home/gradle/.gradle/caches \
    ./gradlew clean build -x test

# 2. 실행용 스테이지
FROM eclipse-temurin:21-jdk-alpine AS runner
WORKDIR /app

# 빌더 스테이지에서 생성된 JAR 파일 복사
COPY --from=builder /home/gradle/project/build/libs/*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]