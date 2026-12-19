import java.util.Base64
plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
val ksFile = layout.buildDirectory.file("keystore/flymove.p12").get().asFile
tasks.register("decodeKeystore") { doLast { ksFile.parentFile.mkdirs(); ksFile.writeBytes(Base64.getDecoder().decode(rootProject.file("keystore/flymove.p12.b64").readText().trim())) } }
tasks.named("preBuild") { dependsOn("decodeKeystore") }
android {
    namespace = "com.silk.flymove"; compileSdk = 35
    defaultConfig { applicationId = "com.silk.flymove"; minSdk = 26; targetSdk = 35; versionCode = 21; versionName = "2.6" }
    signingConfigs { create("fixed") { storeFile = ksFile; storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"; storeType = "PKCS12" } }
    buildTypes { debug { signingConfig = signingConfigs.getByName("fixed") }; release { signingConfig = signingConfigs.getByName("fixed"); isMinifyEnabled = false } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}
dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui"); implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
}
