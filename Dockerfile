FROM gradle:8.13-jdk21 AS build
WORKDIR /app
COPY settings.gradle.kts build.gradle.kts ./
COPY libs ./libs
COPY services ./services
RUN gradle bootJar --no-daemon --max-workers=2

FROM eclipse-temurin:21-jre
ARG SERVICE
WORKDIR /app
COPY --from=build /app/services/${SERVICE}-service/build/libs/*-1.0.0.jar app.jar
COPY infra/health.sh /app/health.sh
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/app.jar"]
