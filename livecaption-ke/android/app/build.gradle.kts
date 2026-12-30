import java.util.Properties
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// 서명 키: android/keystore.properties(깃에 올리지 않음)에 storeFile, storePassword, keyAlias, keyPassword 를 적으면 그 키로 서명한다.
// 파일이 없으면 임시(디버그) 키로 서명하므로 기존 설치본 위에 업데이트로 설치되지 않는다.
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.livecaption.ke"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.livecaption.ke"
        minSdk = 29          // 시스템 오디오 캡처(AudioPlaybackCapture)는 Android 10 이상
        targetSdk = 35
        versionCode = 4
        versionName = "1.3"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        if (!keyProps.isEmpty) create("release") {
            storeFile = rootProject.file(keyProps.getProperty("storeFile"))
            storePassword = keyProps.getProperty("storePassword")
            keyAlias = keyProps.getProperty("keyAlias")
            keyPassword = keyProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    // 음성 모델은 첫 실행 때 내려받고, 네이티브 라이브러리는 압축해서 APK 크기를 줄임
    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    // 한국어 음성 인식: sherpa-onnx (k2-fsa, Apache-2.0) v1.13.8
    implementation(files("libs/sherpa-onnx-1.13.8.aar"))
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
}

// sherpa-onnx 라이브러리(50MB)는 저장소에 넣지 않고 첫 빌드 때 공식 배포처에서 받아 해시를 확인한다.
val sherpaAar = file("libs/sherpa-onnx-1.13.8.aar")
if (!sherpaAar.exists()) {
    sherpaAar.parentFile.mkdirs()
    val tmp = file("libs/sherpa-onnx.part")
    uri("https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.8/sherpa-onnx-1.13.8.aar").toURL()
        .openStream().use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
    val sha = MessageDigest.getInstance("SHA-256").digest(tmp.readBytes()).joinToString("") { "%02x".format(it) }
    check(sha == "633c24321e06b1fe79feafa03ea16cbc0f8a286641e2da3559bac91bdb13bd96") { "sherpa-onnx 파일이 올바르지 않습니다: $sha" }
    tmp.renameTo(sherpaAar)
}
