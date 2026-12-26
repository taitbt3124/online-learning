rootProject.name = "online-learning"
include("libs:common-web", "libs:common-messaging", "libs:test-support")
listOf("user", "course", "enrollment", "progress", "assessment", "notification")
    .forEach { include("services:${it}-service") }
