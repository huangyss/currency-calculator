plugins {
    id("com.android.application")
    // AGP 9 内置 Kotlin，仅需 Compose 编译器插件
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.exchangerate.calculator"
    // Android 17（API 37.2，QPR 更新）；minSdk 28 = Android 9，不再支持 Android 9 以下设备
    // Compose 1.13+ 要求 compileSdk ≥ 37.1
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.exchangerate.calculator"
        minSdk = 28
        targetSdk = 37
        versionCode = 14000
        versionName = "1.4.0"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            // 混淆 + 资源压缩：release 包体积与可逆向程度都更低
            isMinifyEnabled = true
            isShrinkResources = true
            // 尚未配置正式密钥，临时沿用 debug 签名；换机器构建会得到不同签名，无法覆盖安装
            signingConfig = signingConfigs.getByName("debug")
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

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        // 依赖与 Gradle 的版本升级需要人工评估兼容性，不作为构建告警；
        // 其余问题保持默认（有错即失败）
        disable += setOf("NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.11.01")

    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-savedstate:2.11.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    // 页面转场（AnimatedContent），material3 只带 animation-core，不含这层封装
    implementation("androidx.compose.animation:animation")

    // 网络请求（汇率数据）
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // 协程
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // 单元测试：JUnit4 + 真实的 org.json 实现（android.jar 中的 JSONObject 在 JVM 测试里是空桩）
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    // ViewModel 测试：替换 Dispatchers.Main，直接驱动 viewModelScope
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
