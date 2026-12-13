plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "it.mattiamerlo.teslanav"
    compileSdk = 35

    defaultConfig {
        applicationId = "it.mattiamerlo.teslanav"
        minSdk = 29
        targetSdk = 34
        versionCode = buildNumber
        versionName = "0.1.$buildNumber"
    }

    // Chiave fissa nel repo: così ogni APK nuovo si installa sopra il precedente.
    signingConfigs {
        create("shared") {
            storeFile = file("teslanav.keystore")
            storePassword = "teslanav"
            keyAlias = "teslanav"
            keyPassword = "teslanav"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("shared")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("shared")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
