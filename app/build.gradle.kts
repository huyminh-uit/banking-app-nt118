plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "vn.edu.uit.bankingapp"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "vn.edu.uit.bankingapp"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Địa chỉ API (khai báo trong gradle.properties, đổi 1 chỗ cho cả nhóm)
        val apiBaseUrl = providers.gradleProperty("API_BASE_URL").getOrElse("http://10.0.2.2:3000/api/v1/")
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)

    // Camera (quét QR, xác thực khuôn mặt) + đọc/tạo mã QR
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.mlkit.barcode)
    implementation(libs.mlkit.face)
    implementation(libs.zxing.core)
    implementation(libs.guava)
    implementation(libs.biometric)

    // Gọi REST API
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)

    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}