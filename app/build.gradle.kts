import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 发布签名：keystore.properties 只放在仓库根目录（已在 .gitignore 中忽略）。
// 缺少或字段不全时 release 构建必须失败，避免产出 unsigned APK；debug 构建不受影响。
val keystoreProperties = rootProject.file("keystore.properties")
val keystoreRequiredKeys = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
val keystoreProps = Properties()
if (keystoreProperties.exists()) {
    keystoreProperties.inputStream().use { keystoreProps.load(it) }
}
val keystoreMissingKeys = keystoreRequiredKeys.filter { keystoreProps.getProperty(it).isNullOrBlank() }

android {
    namespace = "me.freepps.tile"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "me.freepps.tile"
        minSdk = 26
        targetSdk = 35
        versionCode = 2026122118
        versionName = "1.7.6.122118"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    // 发布签名：只有仓库根目录提供完整 keystore.properties 时才启用，避免把密钥写进仓库。
    signingConfigs {
        if (keystoreProperties.exists() && keystoreMissingKeys.isEmpty()) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
        }
        release {
            if (keystoreProperties.exists() && keystoreMissingKeys.isEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = false
    }

    buildFeatures {
        compose = true
    }

    lint {
        warningsAsErrors = false
        abortOnError = false
        disable += "NullSafeMutableLiveData"
    }
}

// release 任务执行前强制校验签名配置：缺少 keystore.properties 时抛 GradleException，
// 不再静默产出 unsigned APK；debug 任务名称不含 Release，因此不受影响。
tasks.configureEach {
    if (name.contains("Release")) {
        doFirst {
            if (!keystoreProperties.exists()) {
                throw GradleException(
                    "release 构建缺少 ${keystoreProperties.path}：" +
                        "请提供 storeFile/storePassword/keyAlias/keyPassword，或改用 debug 构建。"
                )
            }
            if (keystoreMissingKeys.isNotEmpty()) {
                throw GradleException(
                    "keystore.properties 缺少字段: ${keystoreMissingKeys.joinToString(", ")}"
                )
            }
        }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // Compose BOM
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Miuix UI Library
    implementation("top.yukonga.miuix.kmp:miuix:0.8.8")

    implementation("androidx.core:core-ktx:1.15.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
}
