plugins {
    java
    id("org.springframework.boot") version "3.4.5" apply false
    id("io.spring.dependency-management") version "1.1.7" apply false
}

subprojects {
    apply(plugin = "java")
    apply(plugin = "io.spring.dependency-management")
    group = "vn.utc.learning"
    version = "1.0.0"
    repositories { mavenCentral() }
    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion.set(JavaLanguageVersion.of(21))
    }
    extensions.configure<io.spring.gradle.dependencymanagement.dsl.DependencyManagementExtension> {
        imports { mavenBom("org.springframework.boot:spring-boot-dependencies:3.4.5") }
    }
    tasks.withType<JavaCompile>().configureEach { options.compilerArgs.add("-parameters") }
    tasks.withType<Test>().configureEach { useJUnitPlatform() }
}

mapOf(
    "localUp" to listOf("docker","compose","up","-d","--build","--wait"),
    "localLogs" to listOf("docker","compose","--profile","logs","up","-d","--wait"),
    "localDown" to listOf("docker","compose","--profile","logs","down"),
    "localStatus" to listOf("docker","compose","--profile","logs","ps"),
    "localSmoke" to listOf("bash","scripts/smoke-test.sh")
).forEach { (taskName, command) ->
    tasks.register<Exec>(taskName) {
        group = "local platform"
        workingDir = rootDir
        commandLine(command)
    }
}
