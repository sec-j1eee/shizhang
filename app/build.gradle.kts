import java.util.Properties

// 正式签名的密钥**故意放在仓库外面**（../shizhang-signing/）。
// 安卓靠签名判断"是不是同一个 App 的升级"，密钥泄露 = 别人能做出被系统当成合法更新的包。
// 没有这个目录也能编译，只是 release 包不会被签名。
val signingPropsFile = rootProject.file("../shizhang-signing/keystore.properties")
val hasSigningKey = signingPropsFile.exists()
val signingProps = Properties().apply {
    if (hasSigningKey) signingPropsFile.inputStream().use { load(it) }
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.lai.shizhang"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lai.shizhang"
        minSdk = 26
        targetSdk = 35
        versionCode = 100
        versionName = "1.0.0"
    }

    // 正式签名（密钥在仓库外）。必须先声明，buildTypes 里才能引用。
    signingConfigs {
        create("release") {
            if (hasSigningKey) {
                storeFile = rootProject.file("../shizhang-signing/" + signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // 有密钥就签，没有就出未签名包（别人 clone 下来就是这种情况）
            if (hasSigningKey) signingConfig = signingConfigs.getByName("release")
            // 默认不可调试。仅当显式 -PdebuggableRelease=true 时才打开，
            // 用途：从调试包迁移数据时，需要用 run-as 往正式包的私有目录里写文件。
            isDebuggable = project.findProperty("debuggableRelease") == "true"
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    // 调试签名密钥放在项目里，而不是默认的 ~/.android/debug.keystore。
    // 原因：这个工程的构建环境里用户目录不可写。用项目内密钥还有个好处——
    // 换机器编译出来的包签名一致，可以直接覆盖安装。
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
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
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
