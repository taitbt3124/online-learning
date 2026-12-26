# Build context is the repository root. Pass SERVICE=user|course|enrollment|progress|assessment|notification.
FROM gradle:8.14-jdk21 AS build
ARG SERVICE
WORKDIR /src
COPY settings.gradle.kts build.gradle.kts gradle.properties ./
COPY libs ./libs
COPY services ./services
RUN --mount=type=cache,target=/home/gradle/.gradle/caches \
    for attempt in 1 2 3; do \
      gradle :services:${SERVICE}-service:bootJar --no-daemon --max-workers=2 -x test && break; \
      [ "$attempt" = 3 ] && exit 1; echo "Build failed, next attempt in 30s (Maven Central may limit requests)"; sleep 30; \
    done \
 && cp services/${SERVICE}-service/build/libs/*-1.0.0.jar /app.jar \
 && java -Djarmode=tools -jar /app.jar extract --layers --launcher --destination /layers

FROM eclipse-temurin:21-jre
ARG SERVICE
LABEL org.opencontainers.image.source="https://github.com/taitbt3124/online-learning" \
      org.opencontainers.image.title="online-learning-${SERVICE}"
RUN useradd --system --uid 10001 --no-create-home app \
 && mkdir -p /var/log/learning /var/lib/learning/materials /var/lib/learning/keys \
 && chown app /var/log/learning /var/lib/learning/materials /var/lib/learning/keys
WORKDIR /app
COPY --from=build /layers/dependencies/ ./
COPY --from=build /layers/spring-boot-loader/ ./
COPY --from=build /layers/snapshot-dependencies/ ./
COPY --from=build /layers/application/ ./
COPY infra/health.sh /app/health.sh
USER app
EXPOSE 8080
ENTRYPOINT ["java","-XX:MaxRAMPercentage=50","org.springframework.boot.loader.launch.JarLauncher"]
