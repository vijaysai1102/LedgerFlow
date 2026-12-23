# syntax=docker/dockerfile:1
# Builds either backend service: --build-arg MODULE=banking-service | notification-service
FROM maven:3.9-eclipse-temurin-17 AS build
ARG MODULE
WORKDIR /build
COPY pom.xml .
COPY banking-service/pom.xml banking-service/
COPY notification-service/pom.xml notification-service/
COPY ${MODULE}/src ${MODULE}/src
ENV MAVEN_OPTS="-Xmx512m"
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -pl ${MODULE} package -DskipTests
RUN java -Djarmode=tools -jar ${MODULE}/target/${MODULE}.jar extract --layers --launcher --destination /layers

FROM eclipse-temurin:17-jre-alpine
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app
WORKDIR /app
COPY --from=build /layers/dependencies/ ./
COPY --from=build /layers/spring-boot-loader/ ./
COPY --from=build /layers/snapshot-dependencies/ ./
COPY --from=build /layers/application/ ./
USER 10001
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
