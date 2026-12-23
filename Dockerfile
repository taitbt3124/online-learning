FROM gradle:8.13-jdk21 AS build
WORKDIR /app
COPY settings.gradle build.gradle ./
COPY src ./src
RUN gradle build --no-daemon

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/build/libs/*.jar app.jar
COPY infra/health.sh /app/health.sh
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/app.jar"]
