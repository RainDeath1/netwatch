FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /source
COPY gradlew build.gradle settings.gradle ./
COPY gradle/wrapper/ gradle/wrapper/
RUN sed -i 's/\r$//' gradlew && chmod +x gradlew && ./gradlew --no-daemon --version
COPY src/main/ src/main/
RUN ./gradlew --no-daemon bootJar && \
    set -- build/libs/*.jar && test "$#" -eq 1 && cp "$1" /netwatch.jar

FROM eclipse-temurin:21-jre-jammy
RUN apt-get update && apt-get install -y --no-install-recommends curl iputils-ping \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 netwatch \
    && useradd --uid 10001 --gid 10001 --create-home netwatch
WORKDIR /app
COPY --from=build /netwatch.jar /app/netwatch.jar
USER 10001:10001
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=10s --start-period=90s --retries=5 \
  CMD curl -fsS --max-time 8 http://127.0.0.1:8080/actuator/health >/dev/null || exit 1
ENTRYPOINT ["java", "-jar", "/app/netwatch.jar"]
