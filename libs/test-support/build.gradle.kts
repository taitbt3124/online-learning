// Shared by the integrationTest source sets only; never a dependency of production code.
plugins { `java-library` }
dependencies {
    api(project(":libs:common-web"))
    api("org.springframework.boot:spring-boot-starter-jdbc")
    api("org.springframework.boot:spring-boot-starter-amqp")
    api("org.springframework.boot:spring-boot-starter-test")
    api("org.springframework.boot:spring-boot-testcontainers")
    api("org.springframework.security:spring-security-test")
    api("org.testcontainers:postgresql")
    api("org.testcontainers:rabbitmq")
    runtimeOnly("org.postgresql:postgresql")
}
