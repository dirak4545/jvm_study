pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
    plugins {
        id("org.springframework.boot") version "4.2.0"
        kotlin("jvm") version "2.4.21"
        kotlin("plugin.spring") version "2.4.21"
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "jvm-study"

include(
    "algorithms",
    "concurrency",
    "spring-boot-study",
    "java-study",
)
