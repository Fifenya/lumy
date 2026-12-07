plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.lumy"
    compileSdk = 34

    defaultConfig {
        minSdk = 28
        targetSdk = 34
        versionCode = 4
        versionName = "0.4.0-alpha"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    /**
     * Два варианта приложения:
     *   full — с обучением, парсером Вики, полной панелью.
     *   chat — только чат с уже готовой моделью. Никакого обучения.
     *
     * APK получаются разные: lumy-full, lumy-chat.
     */
    flavorDimensions += "edition"
    productFlavors {
        create("full") {
            dimension = "edition"
            applicationId = "com.lumy"
            versionNameSuffix = ""
            resValue("string", "app_name", "Lumy")
            buildConfigField("boolean", "EDITION_CHAT_ONLY", "false")
        }
        create("chat") {
            dimension = "edition"
            applicationId = "com.lumy.chat"
            versionNameSuffix = "-chat"
            resValue("string", "app_name", "Lumy Chat")
            buildConfigField("boolean", "EDITION_CHAT_ONLY", "true")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // Если появятся нативные .so от llama.cpp, они распакуются сюда
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    debugImplementation("androidx.compose.ui:ui-tooling")
}