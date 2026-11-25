plugins {
    alias(libs.plugins.android.application)
}

// Thông báo đẩy (Firebase): lấy 4 giá trị cấu hình trong app/google-services.json nếu có.
// Không dùng plugin google-services; chưa có file thì app vẫn build, chỉ tắt thông báo đẩy.
val firebaseJson = file("google-services.json").takeIf { it.exists() }?.readText() ?: ""
fun firebaseValue(key: String): String =
    Regex("\"$key\"\\s*:\\s*\"([^\"]+)\"").find(firebaseJson)?.groupValues?.get(1) ?: ""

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

        buildConfigField("String", "FIREBASE_APP_ID", "\"${firebaseValue("mobilesdk_app_id")}\"")
        buildConfigField("String", "FIREBASE_API_KEY", "\"${firebaseValue("current_key")}\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${firebaseValue("project_id")}\"")
        buildConfigField("String", "FIREBASE_SENDER_ID", "\"${firebaseValue("project_number")}\"")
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

    // Thông báo đẩy
    implementation(libs.firebase.messaging)

    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}