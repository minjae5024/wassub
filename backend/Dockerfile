FROM eclipse-temurin:17-jdk-alpine

# plain.jar 제외 패턴 지정
ARG JAR_FILE=build/libs/*[!plain].jar

COPY ${JAR_FILE} app.jar

ENTRYPOINT ["java", "-jar", "/app.jar"]