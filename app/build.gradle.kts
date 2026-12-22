import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.yaksh.nothingwidgets"
    compileSdk = 36

    androidResources {
        // Typeface memory-maps a font straight out of the APK, which a deflated entry
        // cannot support — it then falls back to the system face without logging anything.
        // That is why the clock's seven bundled faces all rendered as Roboto until this
        // was set. The entries grow by ~50 KB in total; the subsetting already paid for it.
        noCompress += "ttf"
    }

    defaultConfig {
        applicationId = "com.yaksh.nothingwidgets"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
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

}

// KGP 2.x deprecates the kotlinOptions block in favour of this DSL.
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Test-only: StepMath's unit tests. Nothing here reaches the APK.
    testImplementation("junit:junit:4.13.2")
}
