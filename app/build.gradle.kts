plugins {
    id("com.android.application") version "8.9.2"
}

android {
    namespace = "com.todo.homescreen"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.todo.homescreen"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
