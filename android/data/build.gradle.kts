plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "com.example.todo.data"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

room3 {
    // The schema Room generates, kept in the repository so a later version can migrate from it.
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    // The only layer this one may use. It does not know the presentation layer or the app.
    implementation(project(":domain"))

    implementation(libs.room.runtime)
    implementation(libs.sqlite.framework)
    ksp(libs.room.compiler)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(testFixtures(project(":domain")))
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.okhttp.mockwebserver)
}

tasks.withType<Test>().configureEach {
    // LiveServerTest runs only when TODO_SERVER_URL points at a server. The address is an input of the tests, and
    // with a server set they always run again: Gradle cannot tell that the server changed since the last run.
    val serverUrl = providers.environmentVariable("TODO_SERVER_URL").orElse("")
    inputs.property("todoServerUrl", serverUrl)
    environment("TODO_SERVER_URL", serverUrl.get())
    val againstServer = serverUrl.get().isNotEmpty()
    outputs.upToDateWhen { !againstServer }
}
