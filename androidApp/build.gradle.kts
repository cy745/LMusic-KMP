import com.lalilu.Constants
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import kotlin.streams.asSequence

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    id("com.lalilu.resignore")
    id("com.lalilu.cmpshrink")
}

val releaseVersion = providers.gradleProperty("lmusic.release.version").orNull
val keystoreProps = rootProject.file("keystore.properties")
    .takeIf { it.exists() }
    ?.let { Properties().apply { load(it.inputStream()) } }

android {
    buildFeatures { buildConfig = true }
    namespace = "com.lalilu.lmusic"
    compileSdk {
        version = release(Constants.ANDROID_COMPILE_SDK) { minorApiLevel = Constants.ANDROID_COMPILE_SDK_MINOR }
    }
    // 显式指定 NDK 版本：未配置时 AGP 用默认版本解析 NDK handler，
    // 版本不匹配会导致 stripDebugSymbols 静默降级（.so 带 debug 符号进包）
    ndkVersion = libs.versions.android.ndk.get()

    if (keystoreProps != null) {
        val storeFileValue = keystoreProps["storeFile"]?.toString() ?: ""
        val storePasswordValue = keystoreProps["storePassword"]?.toString() ?: ""
        val keyAliasValue = keystoreProps["keyAlias"]?.toString() ?: ""
        val keyPasswordValue = keystoreProps["keyPassword"]?.toString() ?: ""

        if (storeFileValue.isNotBlank() && file(storeFileValue).exists()) {
            signingConfigs.create("release") {
                storeFile = file(storeFileValue)
                storePassword = storePasswordValue
                keyAlias = keyAliasValue
                keyPassword = keyPasswordValue
            }
        }
    }

    defaultConfig {
        val origin = providers.environmentVariable("DOWNLOAD_ORIGIN").orElse("https://lmusic.lalilu.cn").get().trimEnd('/')
        require(origin.isEmpty() || Regex("""https://(?:[a-zA-Z0-9-]+\.)+[a-zA-Z]{2,}""").matches(origin))
        buildConfigField("String", "DOWNLOAD_ORIGIN", "\"$origin\"")
        applicationId = "com.lalilu.lmusic.kmp"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = if (releaseVersion == null) 1 else providers.gradleProperty("lmusic.release.build").get().toInt()
        versionName = releaseVersion ?: "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    packaging {
        resources {
            merges += "/META-INF/services/**"
            pickFirsts += "/META-INF/{AL2.0,LGPL2.1}"
            pickFirsts += "/META-INF/INDEX.LIST"
            pickFirsts += "/META-INF/io.netty.versions.properties"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true

            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-android.pro"
            )

            signingConfig = signingConfigs.findByName("release") ?: run {
                check(releaseVersion == null) { "A release build requires the Android release keystore" }
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

/**
 * UPX 二次压缩（默认关闭，2026-08-29 起）：
 * 真机 A/B 实证（相同 TagLib 2.3.1 构建，仅 UPX 开关差异）：
 *   未压缩版在用户设备（Xiaomi 2602BRT18C / MIUI Android 16）正常；
 *   UPX 压缩版（CI 环境自带 upx）在真实媒体库+真实设备上稳定 SIGABRT
 *   （dlopen/异常路径与 UPX stub 布局/执行权限不兼容，模拟器无法复现）。
 * 需要使用方显式开启：-Plalilu.upx.enabled=true
 */
val upxEnabled = providers.gradleProperty("lalilu.upx.enabled").orNull == "true"
if (upxEnabled) {
    // strip 任务在 variant 创建后注册，用 matching 延迟查找
    tasks.matching { it.name == "stripReleaseDebugSymbols" }.configureEach {
        doLast {
            val strippedRoot = outputs.files.singleFile.toPath()
            Files.walk(strippedRoot).use { stream ->
                stream.asSequence()
                    .filter { Files.isRegularFile(it) && it.fileName.toString() == "libtag.so" }
                    .forEach { so ->
                        compressWithUpx(so)
                    }
            }
        }
    }
}

dependencies {
    debugImplementation(project(":lplayer:playback-core"))
    debugImplementation(project(":lplayer"))
    debugImplementation(project(":lmedia:lmedia-domain"))
    debugImplementation(project(":lmedia:lmedia-content"))
    debugImplementation(libs.ktor.client.okhttp)
    debugImplementation(libs.media3.exoplayer)
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation(project(":lplayer:playback-core"))
    androidTestImplementation(project(":lmedia:lmedia-content"))
    androidTestImplementation(project(":lplayer"))
    androidTestImplementation(project(":lmedia:lmedia-data"))
    androidTestImplementation(project(":lmedia:lmedia-client"))
    androidTestImplementation(libs.media3.session)
    androidTestImplementation(libs.kotlinx.coroutines.guava)
    androidTestImplementation(libs.ktor.client.okhttp)
    androidTestImplementation(libs.media3.exoplayer)
    androidTestImplementation(libs.kotlinx.coroutines.core)
    implementation(project(":composeApp"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kermit)
    implementation(libs.sentry.android)
    implementation(libs.androidx.startup.runtime)
    implementation(libs.koin.androidx.startup)
    implementation(libs.filekit.core)
    implementation(libs.filekit.dialogs)
    implementation(libs.coil.gif)
    implementation(libs.coil.compose)
    implementation(libs.settings.no.arg)
    implementation(libs.compose.preview)
}

private fun compressWithUpx(so: Path) {
    val sizeBefore = Files.size(so)
    try {
        // UPX 要求文件可执行
        so.toFile().setExecutable(true, false)
        val process = ProcessBuilder("upx", "--android-shlib", "--lzma", so.toString())
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        val exitCode = process.waitFor()
        if (exitCode == 0) {
            val sizeAfter = Files.size(so)
            logger.lifecycle(
                "[upx] $so: ${sizeBefore / 1024}KB -> ${sizeAfter / 1024}KB (省 ${(sizeBefore - sizeAfter) / 1024}KB)"
            )
        } else {
            logger.warn("[upx] 压缩失败 (exit=$exitCode): ${output.lines().lastOrNull()}")
        }
    } catch (e: Exception) {
        logger.warn("[upx] 压缩异常: $so (${e.message})")
    }
}
