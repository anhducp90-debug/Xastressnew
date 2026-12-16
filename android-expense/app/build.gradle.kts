plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

import java.util.Properties

// Khoá phát hành: đọc từ keystore.properties (không đưa lên git) hoặc biến môi trường (CI).
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun signingValue(key: String, env: String): String? = keystoreProps.getProperty(key) ?: System.getenv(env)
val releaseStoreFile = signingValue("storeFile", "WIMM_KEYSTORE_PATH")

// WIMM LIFE (game nuôi thú) đang tạm dừng: bản phát hành không chứa game và asset 3D.
// Build lại có game: ./gradlew assembleFullRelease -PwimmLife=true
val wimmLife = (project.findProperty("wimmLife") as String?) == "true"

android {
    namespace = "com.chitieu.app"
    compileSdk = 36

    defaultConfig {
        buildConfigField("boolean", "LIFE", wimmLife.toString())
        applicationId = "com.chitieu.app"
        minSdk = 28
        targetSdk = 36
        versionCode = 11
        versionName = "5.4"
    }

    signingConfigs {
        create("release") {
            if (releaseStoreFile != null) {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = signingValue("storePassword", "WIMM_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "WIMM_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "WIMM_KEY_PASSWORD")
            }
        }
    }

    sourceSets {
        // Asset WIMM LIFE luôn có trong bản debug (để chạy test), chỉ vào bản release khi bật wimmLife
        getByName("debug").assets.srcDir("src/life/assets")
        if (wimmLife) getByName("release").assets.srcDir("src/life/assets")
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "LIFE", "true")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Ký bằng khoá phát hành riêng; nếu máy build không có khoá thì dùng khoá debug (chỉ để thử).
            signingConfig = if (releaseStoreFile != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            // Tuỳ chọn: -ProbolectricRepo=<maven mirror> nếu Maven Central bị chặn/giới hạn.
            (project.findProperty("robolectricRepo") as String?)?.let {
                test.systemProperty("robolectric.dependency.repo.url", it)
            }
        }
    }
    // full: có đọc thông báo ngân hàng; lite: không có (để Play Protect không chặn khi cài ngoài Play Store).
    // Cùng applicationId và khoá ký nên hai bản cài đè lên nhau, giữ nguyên dữ liệu.
    flavorDimensions += "edition"
    productFlavors {
        create("full") {
            dimension = "edition"
            buildConfigField("boolean", "NOTIFICATION_READER", "true")
        }
        create("lite") {
            dimension = "edition"
            versionNameSuffix = "-lite"
            buildConfigField("boolean", "NOTIFICATION_READER", "false")
        }
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
}
