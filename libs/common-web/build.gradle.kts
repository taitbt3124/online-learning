plugins { `java-library` }
dependencies {
    api("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework:spring-tx")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
