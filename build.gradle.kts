plugins {
    kotlin("jvm") version "1.9.0"
    application
}

group = "org.sandbox"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

dependencies {
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin:2.15.0")
    implementation("com.fasterxml.jackson.core:jackson-databind:2.15.0")

    testImplementation(kotlin("test"))
    testImplementation("org.assertj:assertj-core:3.26.0")
    testImplementation("org.mockito.kotlin:mockito-kotlin:4.0.0")
    testImplementation("org.awaitility:awaitility-kotlin:4.0.0")
}

tasks.test {
    useJUnitPlatform()
}