plugins {
    alias(libs.plugins.android.application)
}

// 默认后端 API 地址：可在 gradle.properties 修改，或构建时用
// -Pwarmvillage.apiBaseUrl=http://电脑IP:8080/WarmVillage/api 覆盖
val warmvillageApiBaseUrl: String = (project.findProperty("warmvillage.apiBaseUrl") as String?)
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?: "http://127.0.0.1:8080/WarmVillage/api"

android {
    namespace = "com.xxxy.yy.warmvillageapplication"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.xxxy.yy.warmvillageapplication"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        val escapedUrl = warmvillageApiBaseUrl.replace("\\", "\\\\").replace("\"", "\\\"")
        buildConfigField("String", "DEFAULT_API_BASE_URL", "\"$escapedUrl\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        buildConfig = true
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
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {

    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}