import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Plain Kotlin for the JVM, not an Android module: the domain cannot see the Android SDK, a database, or the network.
plugins {
    alias(libs.plugins.kotlin.jvm)
    // Test doubles (FakeTodoRepository, TestClock) that the tests of every module share. The app never links them.
    `java-test-fixtures`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

dependencies {
    // Flow is part of the repository contract. Coroutines are Kotlin's own library, not a UI, database or network one.
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
}
