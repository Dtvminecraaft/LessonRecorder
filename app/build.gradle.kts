plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}

android {
    namespace = "com.example.lessonrecorder"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.example.lessonrecorder"
        minSdk = 29
        targetSdk = 34
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1   // в CI = номер запуска
        versionName = "0.1.0-stub"
        ndk { abiFilters += "arm64-v8a" }
    }
    // Один и тот же ключ для всех сборок: тогда новый APK ставится ПОВЕРХ старого, и уроки не пропадают.
    signingConfigs {
        create("shared") {
            storeFile = file("lessonrecorder.p12")
            storePassword = "lessonrecorder"
            keyAlias = "lessonrecorder"
            keyPassword = "lessonrecorder"
            storeType = "pkcs12"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("shared") }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    packaging { jniLibs { pickFirsts += "**/libonnxruntime.so" }; resources { excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/**") } }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    implementation("org.apache.commons:commons-compress:1.26.2")   // распаковка tar.bz2 моделей

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    implementation("com.google.dagger:hilt-android:2.51.1")
    ksp("com.google.dagger:hilt-compiler:2.51.1")
    implementation("androidx.hilt:hilt-work:1.2.0")
    ksp("androidx.hilt:hilt-compiler:1.2.0")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // TODO (этап B): реальные ML-зависимости
    implementation(files("libs/sherpa-onnx.aar"))                              // GigaAM (этап B, готово)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.18.0")  // Silero VAD (этап B, готово); позже ruT5
    // implementation("com.google.mediapipe:tasks-text:0.10.14")           // summaryEngine=mediapipe_text
    // implementation("<sentencepiece-android>")                           // токенизатор ruT5 (TODO: уточнить артефакт)
}
