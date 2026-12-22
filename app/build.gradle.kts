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
// 게임 본체는 assets-src/part-01..03.txt 로 나눠 올라간다 (push 크기 제한).
// 빌드 때 하나로 합쳐 assets/index.html 로 만든다.
tasks.register("assembleGameHtml") {
    doLast {
        val out = project.file("src/main/assets/index.html")
        out.parentFile.mkdirs()
        out.outputStream().use { o ->
            listOf("part-01.txt", "part-02.txt", "part-03.txt").forEach { name ->
                rootProject.file("assets-src/$name").inputStream().use { it.copyTo(o) }
            }
        }
        check(out.length() == 10792307L) { "게임 파일 크기 불일치: ${out.length()}" }
    }
}
tasks.named("preBuild") { dependsOn("decodeKeystore", "assembleGameHtml") }

android {
    namespace = "com.silk.fatefoundry"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.silk.fatefoundry"
        minSdk = 26
        targetSdk = 35
        // 빌드할 때마다 versionCode 와 파일명 번호(FateFoundry-N.apk)를 함께 +1 한다.
        versionCode = 2
        versionName = "2.0.1"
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
    // 게임 본체는 app/src/main/assets/index.html 단일 파일이다 (10,792,307 bytes).
    // html 을 무압축으로 넣어 APK 가 10MB 를 넘게 하고 WebView 로딩도 빠르게 한다.
    androidResources { noCompress += "html" }
}
