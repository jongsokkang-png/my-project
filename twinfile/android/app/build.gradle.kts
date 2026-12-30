import java.util.Properties

plugins { id("com.android.application") }

// 서명 키: android/keystore.properties(깃에 올리지 않음)에 storeFile, storePassword, keyAlias, keyPassword 를 적으면 그 키로 서명한다.
// 파일이 없으면 임시(디버그) 키로 서명하므로 기존 설치본 위에 업데이트로 설치되지 않는다.
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

val secrets = Properties().apply {
    val f = rootProject.file("secrets.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "app.twinfile"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.twinfile.xp"
        minSdk = 26
        targetSdk = 34
        versionCode = 12
        versionName = "12.0"
        for (k in listOf("GOOGLE_ID", "GOOGLE_SECRET", "MS_ID"))
            buildConfigField("String", k, "\"" + (secrets.getProperty(k) ?: "") + "\"")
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
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { disable += "ExpiredTargetSdkVersion" }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.systemProperty("shots", layout.buildDirectory.dir("shots").get().asFile.also { d -> d.mkdirs() }.path); it.maxHeapSize = "2g" }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testCompileOnly("com.sun.net.httpserver:http:20070405") // 시험용 가짜 클라우드 서버(실행은 JDK 내장 사용)
    testImplementation("org.robolectric:robolectric:4.14.1")
}
