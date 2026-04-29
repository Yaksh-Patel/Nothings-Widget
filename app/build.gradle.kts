plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.yaksh.nothingwidgets"
    // FIX (build): Bumped from 34 → 35 (Android 15, stable). Also bumped targetSdk to match.
    compileSdk = 35

    defaultConfig {
        applicationId = "com.yaksh.nothingwidgets"
        minSdk = 31
        // FIX (build): targetSdk bumped to 35 in line with compileSdk.
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            // FIX (build): Enable R8 minification + shrinking for the release APK.
            // For a widget-only app the rules below are sufficient; add keep rules to
            // proguard-rules.pro only if you add reflection-heavy libraries later.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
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

dependencies {
}
