plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.todo.app"
    // Android 17's first minor release (37.1): the Compose libraries need it to compile against.
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.example.todo"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        // The server the app talks to. 10.0.2.2 is this computer as the Android emulator sees it.
        // Another server without editing this file: ./gradlew :app:installDebug -PtodoServerUrl=http://10.0.2.2:8001
        val serverUrl = providers.gradleProperty("todoServerUrl").getOrElse("http://10.0.2.2:8000")
        buildConfigField("String", "TODO_SERVER_URL", "\"$serverUrl\"")
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // The composition root knows every layer; the screen itself uses only the presentation layer.
    implementation(project(":domain"))
    implementation(project(":data"))
    implementation(project(":presentation"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
}
