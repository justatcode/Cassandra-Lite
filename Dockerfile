FROM maven:3.9.9-eclipse-temurin-17 AS build

WORKDIR /workspace
COPY pom.xml .
COPY src ./src
RUN mvn --batch-mode --no-transfer-progress -DskipTests package

FROM eclipse-temurin:17-jre-jammy

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=build --chown=10001:10001 \
    /workspace/target/host-monitor-0.1.0.jar /app/host-monitor.jar

USER 10001:10001
EXPOSE 8080 9400

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD curl --fail --silent http://127.0.0.1:8080/api/v1/metrics || exit 1

ENTRYPOINT ["java", "--add-modules=jdk.httpserver", "-Djna.tmpdir=/run/jna", "-XX:MaxRAMPercentage=75", "-jar", "/app/host-monitor.jar"]
