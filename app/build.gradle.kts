plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ironlog.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ironlog.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        // A fixed key kept in the repo, so every new build installs over the last one.
        create("ironlog") {
            storeFile = file("ironlog.keystore")
            storePassword = "ironlog-app"
            keyAlias = "ironlog"
            keyPassword = "ironlog-app"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("ironlog")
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
