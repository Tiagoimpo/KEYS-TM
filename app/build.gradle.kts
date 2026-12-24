plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val signingKeyPath = System.getenv("KEYSTORE_PATH")

android {
    namespace = "com.tiagomaia.keystm"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tiagomaia.keystm"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "1.0.2"
    }

    signingConfigs {
        create("release") {
            if (!signingKeyPath.isNullOrBlank()) {
                storeFile = file(signingKeyPath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (!signingKeyPath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
