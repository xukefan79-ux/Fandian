plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.kapt")
}

android {
    namespace = "com.fandian.mobile"
    compileSdk = 34

    defaultConfig {
        applicationId = if(providers.gradleProperty("isolatedTestApp").orNull=="true") "com.fandian.mobile.lab" else "com.fandian.mobile"
        minSdk = 28
        targetSdk = 34
        if (providers.gradleProperty("arm64Only").orNull == "true") ndk { abiFilters += "arm64-v8a" }
        versionCode = 12
        versionName = "1.10.0"
        val endpoint = providers.gradleProperty("mealsUrl").orElse("http://1.92.94.118:8080/").get()
        buildConfigField("String", "MEALS_URL", "\"$endpoint\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures { compose = true; buildConfig = true }
    packaging { jniLibs.useLegacyPackaging = true }
    androidResources { noCompress += listOf("onnx", "zip", "gguf") }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    val compose = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(compose)
    androidTestImplementation(compose)
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.2")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    implementation(files("libs/vosk-android-0.3.75.aar", "libs/jna-5.18.1.aar"))
    implementation(files("libs/tesseract4android-4.9.0.aar"))
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")
    kapt("androidx.room:room-compiler:2.6.1")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
