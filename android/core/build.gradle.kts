// Pure Kotlin: content pack, practice engine, session rules, scoring maths, reports.
// No Android dependencies, so it is unit-tested on any JVM (NFR-16).
plugins {
    kotlin("jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    // Tests read the shared content pack produced by tools/validate_content.py.
    systemProperty("contentPack", rootProject.file("app/src/main/assets/content-pack.en-GB.json").absolutePath)
}
