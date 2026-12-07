plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.castbeam.miracast"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.castbeam.miracast"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        buildConfigField("int", "WFD_RTSP_PORT", "7236")
        buildConfigField("int", "WFD_RTP_PORT", "19000")
        buildConfigField("int", "WFD_WIDTH", "1920")
        buildConfigField("int", "WFD_HEIGHT", "1080")
        buildConfigField("int", "WFD_FPS", "60")
        buildConfigField("boolean", "AUTO_ACCEPT_PEERS", "true")
        buildConfigField("boolean", "KEEP_SCREEN_AWAKE", "true")
        buildConfigField("String", "TV_DEVICE_NAME", "\"Living Room Android TV\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose.bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.tv:tv-material:1.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
