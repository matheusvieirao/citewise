# syntax=docker/dockerfile:1

FROM eclipse-temurin:25-jdk AS build

WORKDIR /workspace

COPY gradlew gradlew
COPY gradle.properties settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
COPY api-contract ./api-contract
COPY server ./server

RUN chmod +x gradlew \
    && ./gradlew :server:bootJar --no-daemon --console=plain

FROM eclipse-temurin:25-jre AS runtime

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 10001 citewise \
    && useradd --system --uid 10001 --gid citewise --home-dir /app --shell /usr/sbin/nologin citewise

WORKDIR /app

COPY --from=build --chown=citewise:citewise /workspace/server/build/libs/server-0.1.0.jar /app/app.jar

USER 10001:10001
EXPOSE 8080

HEALTHCHECK --interval=10s --timeout=5s --start-period=30s --retries=10 \
    CMD ["curl", "--fail", "--silent", "--show-error", "http://127.0.0.1:8080/actuator/health"]

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
