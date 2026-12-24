plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.example.todo.presentation"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // The only layer this one may use: it calls use cases and never sees a database or API type.
    implementation(project(":domain"))

    // TodoListViewModel is an androidx ViewModel, so it lives as long as the screen, not as long as a configuration.
    api(libs.androidx.lifecycle.viewmodel)

    testImplementation(testFixtures(project(":domain")))
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
}
