plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.vaakboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.vaakboard.keyboard"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "0.3.0"
    }

    // Release signing: set VAAKBOARD_KEYSTORE (path), VAAKBOARD_KEYSTORE_PASSWORD, VAAKBOARD_KEY_ALIAS, VAAKBOARD_KEY_PASSWORD to sign with
    // your own key. Without them the release build is signed with the debug key so the shrunk build can still be installed and tested —
    // such an APK must never be published.
    signingConfigs {
        val path = System.getenv("VAAKBOARD_KEYSTORE")
        if (path != null) create("release") {
            storeFile = file(path)
            storePassword = System.getenv("VAAKBOARD_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("VAAKBOARD_KEY_ALIAS")
            keyPassword = System.getenv("VAAKBOARD_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":core"))
    implementation("androidx.customview:customview:1.1.0")   // ExploreByTouchHelper: TalkBack support for the custom-drawn keys
}
