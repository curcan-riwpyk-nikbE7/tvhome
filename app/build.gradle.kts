plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.tvhome"
    compileSdk = 34

    defaultConfig {
        applicationId = "dev.tvhome"
        minSdk = 26
        targetSdk = 34
        versionCode = 6
        versionName = "0.4.0"
    }

    // The release keystore is not committed. Drop your own keystore at
    // keystore/tvhome.jks (or set the TVHOME_* env vars) to sign release builds;
    // without it the project still builds a debug APK.
    val keystoreFile = rootProject.file("keystore/tvhome.jks")

    signingConfigs {
        create("release") {
            if (keystoreFile.exists()) {
                storeFile = keystoreFile
                storePassword = System.getenv("TVHOME_STORE_PASSWORD") ?: "tvhome123"
                keyAlias = System.getenv("TVHOME_KEY_ALIAS") ?: "tvhome"
                keyPassword = System.getenv("TVHOME_KEY_PASSWORD") ?: "tvhome123"
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            signingConfig = if (keystoreFile.exists()) signingConfigs.getByName("release") else null
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // lint artifacts are not part of the offline build cache
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
}
