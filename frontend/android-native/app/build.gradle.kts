import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// 根目录 VERSION 是唯一版本来源：V<主>.<次> → versionName，主*1000+次 → versionCode
val versionRaw = rootProject.file("../../VERSION").readText().trim()
val versionMatch = Regex("""^V(\d+)\.(\d+)$""").find(versionRaw)
val ihomyVersionName = versionMatch?.value ?: "V1.0"
val ihomyVersionCode = versionMatch
    ?.let { it.groupValues[1].toInt() * 1000 + it.groupValues[2].toInt() }
    ?: 1

// 发布签名沿用旧 Capacitor 壳的 keystore（不入库）
val keystoreProps = Properties()
val keystorePropsFile = rootProject.file("../android/keystore.properties")
val hasReleaseKeystore = keystorePropsFile.exists()
if (hasReleaseKeystore) {
    FileInputStream(keystorePropsFile).use { keystoreProps.load(it) }
}
val releaseStoreFile = rootProject.file("../android/" + (keystoreProps.getProperty("storeFile") ?: "ihomy-release.jks"))

val ihomyApplicationId = (project.findProperty("ihomy.applicationId") as String?) ?: "top.ihomy.app"
val ihomyApiBase = (project.findProperty("ihomy.apiBase") as String?) ?: "https://ihomy.top/api"

// 原生立体画布只打包离线渲染源码，不引入站点、账号或网络接口。
val planAssets = layout.buildDirectory.dir("generated/planAssets")
val copyPlanScene by tasks.registering(Sync::class) {
    from("../../src/views/item") {
        include("roomDesign.js", "scene/shaders.js", "scene/snapshot.js", "scene/geometry.js",
            "scene/renderer.js", "scene/native.html")
    }
    into(planAssets.map { it.dir("itemPlan") })
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(copyPlanScene) }

android {
    namespace = "top.ihomy.app.nativeclient"
    compileSdk = 36

    sourceSets.getByName("main").assets.srcDir("../../workspaces")
    sourceSets.getByName("main").assets.srcDir(planAssets)
    // 与 Web 早安和天气窗共用相同的场景原图。
    sourceSets.getByName("main").assets.srcDir("../../src/assets/morning")
    sourceSets.getByName("main").assets.srcDir("../../src/assets/lighting")
    sourceSets.getByName("main").assets.srcDir("../../src/assets/windowdesk")
    // 棋盘检查仅由本机测试包加载，发布包不携带探针。
    sourceSets.getByName("debug").assets.srcDir("../../../test/ui-automation/probes")

    defaultConfig {
        applicationId = ihomyApplicationId
        minSdk = 29
        targetSdk = 36
        versionCode = ihomyVersionCode
        versionName = ihomyVersionName

        buildConfigField("String", "IHOMY_API_BASE", "\"$ihomyApiBase\"")
        buildConfigField("String", "IHOMY_VERSION_NAME", "\"$ihomyVersionName\"")
        buildConfigField("int", "IHOMY_VERSION_CODE", ihomyVersionCode.toString())
    }

    signingConfigs {
        if (hasReleaseKeystore && releaseStoreFile.exists()) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ""
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseKeystore && releaseStoreFile.exists()) {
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

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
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
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.webkit)
    implementation(libs.androidx.security.crypto)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.svg)
    implementation(libs.pdfbox.android)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.health.connect)
    implementation(libs.huawei.health)
    implementation(libs.guava)
    implementation(libs.stream.webrtc)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
