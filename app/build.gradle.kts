import java.util.Base64
plugins { id("com.android.application") }
val ksFile = layout.buildDirectory.file("keystore/linkonly.p12").get().asFile
tasks.register("decodeKeystore") { doLast { ksFile.parentFile.mkdirs(); ksFile.writeBytes(Base64.getDecoder().decode(rootProject.file("keystore/linkonly.p12.b64").readText().trim())) } }
tasks.named("preBuild") { dependsOn("decodeKeystore") }
android {
    namespace = "com.silk.linkonly"; compileSdk = 35
    defaultConfig { applicationId = "com.silk.linkonly"; minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "1.0" }
    signingConfigs { create("fixed") { storeFile = ksFile; storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"; storeType = "PKCS12" } }
    buildTypes { debug { signingConfig = signingConfigs.getByName("fixed") }; release { signingConfig = signingConfigs.getByName("fixed"); isMinifyEnabled = false } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
