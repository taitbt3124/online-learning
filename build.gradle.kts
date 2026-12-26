plugins {
    java
    id("org.springframework.boot") version "4.1.4" apply false
    id("io.spring.dependency-management") version "1.1.7" apply false
}

subprojects {
    apply(plugin = "java")
    apply(plugin = "jacoco")
    apply(plugin = "checkstyle")
    apply(plugin = "io.spring.dependency-management")
    group = "vn.utc.learning"
    version = "1.0.0"
    repositories { mavenCentral() }
    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion.set(JavaLanguageVersion.of(21))
    }
    extensions.configure<io.spring.gradle.dependencymanagement.dsl.DependencyManagementExtension> {
        imports { mavenBom("org.springframework.boot:spring-boot-dependencies:4.1.4") }
    }
    dependencies { add("testRuntimeOnly", "org.junit.platform:junit-platform-launcher") }
    tasks.withType<JavaCompile>().configureEach {
        options.compilerArgs.add("-parameters")
        // Files hold several package-private classes; incremental builds lose them after a rename.
        options.isIncremental = false
    }
    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
        systemProperty("LOG_DIR", layout.buildDirectory.dir("test-logs").get().asFile.path)
    }
    extensions.configure<CheckstyleExtension> {
        toolVersion = "10.21.0"
        configFile = rootProject.file("config/checkstyle/checkstyle.xml")
        maxWarnings = 0
    }
    // Lets the image build download the libraries in a layer of its own, before any source is copied.
    tasks.register("downloadDependencies") {
        val names = setOf("annotationProcessor", "compileClasspath", "runtimeClasspath", "productionRuntimeClasspath")
        val files = configurations.matching { it.name in names }.map { configuration ->
            configuration.incoming.artifactView { componentFilter { it is ModuleComponentIdentifier } }.files
        }
        doLast { files.forEach { it.files } }
    }
    tasks.withType<JacocoReport>().configureEach {
        executionData(fileTree(layout.buildDirectory) { include("jacoco/*.exec") })
        reports { xml.required.set(true) }
    }
}

// Each service has a separate integrationTest source set that needs Docker (Testcontainers).
configure(subprojects.filter { it.path.startsWith(":services:") }) {
    val sets = extensions.getByType<SourceSetContainer>()
    val integration = sets.create("integrationTest") {
        compileClasspath += sets["main"].output
        runtimeClasspath += sets["main"].output
    }
    configurations[integration.implementationConfigurationName].extendsFrom(configurations["testImplementation"])
    configurations[integration.runtimeOnlyConfigurationName].extendsFrom(configurations["testRuntimeOnly"])
    dependencies {
        add("testImplementation", "org.springframework.boot:spring-boot-starter-webmvc-test")
        add("testImplementation", "org.springframework.boot:spring-boot-starter-security-test")
        add(integration.implementationConfigurationName, project(":libs:test-support"))
    }
    tasks.register<Test>("integrationTest") {
        group = "verification"
        description = "Runs tests against real PostgreSQL and RabbitMQ containers."
        testClassesDirs = integration.output.classesDirs
        classpath = integration.runtimeClasspath
        shouldRunAfter("test")
    }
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
