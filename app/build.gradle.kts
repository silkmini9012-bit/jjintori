import java.util.Base64

plugins { id("com.android.application") }

// 고정 서명: keystore/fatefoundry.p12.b64 를 빌드 폴더에 디코드해 서명한다.
// 기존 fate-foundry-apk 와 같은 키스토어라서, 같은 패키지(com.silk.fatefoundry)의
// 이전 APK 위에 덮어쓰기 설치가 된다. 키스토어 파일을 바꾸면 덮어쓰기가 깨진다.
val ksFile = layout.buildDirectory.file("keystore/fatefoundry.p12").get().asFile
tasks.register("decodeKeystore") {
    doLast {
        ksFile.parentFile.mkdirs()
        ksFile.writeBytes(
            Base64.getDecoder().decode(
                rootProject.file("keystore/fatefoundry.p12.b64")
                    .readText().replace("\\s".toRegex(), "")
            )
        )
    }
}
tasks.named("preBuild") { dependsOn("decodeKeystore") }

android {
    namespace = "com.silk.fatefoundry"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.silk.fatefoundry"
        minSdk = 26
        targetSdk = 35
        // 빌드할 때마다 versionCode 와 파일명 번호(FateFoundry-N.apk)를 함께 +1 한다.
        versionCode = 1
        versionName = "2.0"
    }
    signingConfigs {
        create("fixed") {
            storeFile = ksFile
            storePassword = "android"
            keyAlias = "fatefoundry"
            keyPassword = "android"
            storeType = "PKCS12"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("fixed") }
        release {
            signingConfig = signingConfigs.getByName("fixed")
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // 게임 본체는 app/src/main/assets/index.html 단일 파일이다 (5MB 이상 예상).
    // assets 는 기본 압축을 유지한다: HTML 텍스트는 APK 안에서 잘 압축되고,
    // WebView 가 file:///android_asset/index.html 로 그대로 읽는다.
}
