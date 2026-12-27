import java.util.Properties

plugins { id("com.android.application") }

// 서명 키는 저장소에 올리지 않는다 (keystore.properties).
val key = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

android {
    namespace = "com.cybereun.softschedule"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.cybereun.softschedule"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.3.0"
        // 시험할 때만 -Pfeed=http://127.0.0.1:포트 로 넣는다. 배포 빌드에서는 비어 있다.
        val feed = (project.findProperty("feed") as String?).orEmpty()
        buildConfigField("String", "FEED", "\"$feed\"")
        manifestPlaceholders["localFeed"] = feed.isNotEmpty().toString()
    }
    buildFeatures { buildConfig = true }
    signingConfigs {
        if (key.isNotEmpty()) create("release") {
            storeFile = rootProject.file(key.getProperty("storeFile"))
            storePassword = key.getProperty("storePassword")
            keyAlias = key.getProperty("keyAlias")
            keyPassword = key.getProperty("keyPassword")
        }
    }
    buildTypes { release { signingConfig = signingConfigs.findByName("release") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { checkReleaseBuilds = false }
}
