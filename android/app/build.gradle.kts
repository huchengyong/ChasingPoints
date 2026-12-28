import java.io.File
import java.io.FileInputStream
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val signingProps = Properties().apply {
    val file = rootProject.file("signing.properties")
    if (file.isFile) {
        FileInputStream(file).use(::load)
    }
}

fun signingValue(envKey: String, propKey: String): String? =
    System.getenv(envKey)?.takeIf { it.isNotBlank() }
        ?: signingProps.getProperty(propKey)?.takeIf { it.isNotBlank() }

val releaseStoreFilePath = signingValue("ANDROID_SIGNING_STORE_FILE", "storeFile")
val releaseStorePassword = signingValue("ANDROID_SIGNING_STORE_PASSWORD", "storePassword")
val releaseKeyAlias = signingValue("ANDROID_SIGNING_KEY_ALIAS", "keyAlias")
val releaseKeyPassword = signingValue("ANDROID_SIGNING_KEY_PASSWORD", "keyPassword")
val releaseKeystoreFile = releaseStoreFilePath?.let { path ->
    val raw = File(path)
    when {
        raw.isAbsolute -> raw
        rootProject.file(path).isFile -> rootProject.file(path)
        else -> file(path)
    }
}
val hasReleaseSigning = releaseKeystoreFile != null &&
    releaseKeystoreFile.isFile &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

android {
    namespace = "cn.dianzaozao.zhuifen"
    compileSdk = 36

    defaultConfig {
        // 对外包名须与 App 备案一致，上架后不可再改；代码包名（namespace）保持 cn 前缀。
        applicationId = "android.dianzaozao.zhuifen"
        minSdk = 26
        targetSdk = 36
        // 同一包名的旧版 uni-app 版本号用到 118，原生版从 200 起，保证可覆盖升级。
        versionCode = 200
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    if (hasReleaseSigning) {
        signingConfigs {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "API_BASE_URL", "\"https://api-zhuifen.kekemate.cn\"")
            buildConfigField("String", "WS_BASE_URL", "\"wss://api-zhuifen.kekemate.cn\"")
            buildConfigField("String", "CDN_BASE_URL", "\"https://cdn.zhuifen.cn\"")
            buildConfigField("String", "CREDENTIAL_SLOT", "\"ChasingPoints.Session.development\"")
        }
        release {
            isMinifyEnabled = true
            buildConfigField("String", "API_BASE_URL", "\"https://api.zhuifen.cn\"")
            buildConfigField("String", "WS_BASE_URL", "\"wss://ws.zhuifen.cn\"")
            buildConfigField("String", "CDN_BASE_URL", "\"https://cdn.zhuifen.cn\"")
            buildConfigField("String", "CREDENTIAL_SLOT", "\"ChasingPoints.Session.production\"")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
            isIncludeAndroidResources = true
            all { test ->
                System.getProperty("chasingpoints.snapshot.dir")?.let { dir ->
                    test.systemProperty("chasingpoints.snapshot.dir", dir)
                }
                listOf(
                    "LIVE_API_BASE_URL",
                    "LIVE_ACCESS_TOKEN_A",
                    "LIVE_REFRESH_TOKEN_A",
                    "LIVE_ACCESS_TOKEN_B",
                    "LIVE_REFRESH_TOKEN_B",
                ).forEach { key ->
                    System.getenv(key)?.let { value ->
                        test.environment(key, value)
                    }
                }
                test.maxHeapSize = "2048m"
            }
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.org.json)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}
