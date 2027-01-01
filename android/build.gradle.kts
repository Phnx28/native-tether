plugins {
    id("com.android.application") version "9.5.3" apply false
    id("com.android.library") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.jvm") version "2.4.21" apply false
    id("org.jetbrains.dokka") version "2.3.1" apply false
}

subprojects {
    if (name in listOf("core", "app", "helper", "client")) {
        apply(from = rootProject.file("gradle/jacoco.gradle.kts"))
    }
}
