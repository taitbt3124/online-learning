# Build context is the repository root. Pass SERVICE=user|course|enrollment|progress|assessment|notification.
FROM gradle:8.14-jdk21 AS dependencies
ENV GRADLE_USER_HOME=/gradle
WORKDIR /src
COPY settings.gradle.kts build.gradle.kts gradle.properties ./
COPY libs/common-web/build.gradle.kts libs/common-web/
COPY libs/common-messaging/build.gradle.kts libs/common-messaging/
COPY libs/test-support/build.gradle.kts libs/test-support/
COPY services/user-service/build.gradle.kts services/user-service/
COPY services/course-service/build.gradle.kts services/course-service/
COPY services/enrollment-service/build.gradle.kts services/enrollment-service/
COPY services/progress-service/build.gradle.kts services/progress-service/
COPY services/assessment-service/build.gradle.kts services/assessment-service/
COPY services/notification-service/build.gradle.kts services/notification-service/
# The same layer serves all six services and is downloaded again only when a build file changes.
RUN for attempt in 1 2 3 4 5; do \
      gradle downloadDependencies --no-daemon --max-workers=2 && exit 0; \
      echo "Download failed, next attempt in $((attempt * 20))s (Maven Central may limit requests)"; sleep $((attempt * 20)); \
    done; exit 1

FROM dependencies AS build
ARG SERVICE
COPY libs ./libs
COPY services ./services
RUN gradle :services:${SERVICE}-service:bootJar --offline --no-daemon --max-workers=2 \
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
