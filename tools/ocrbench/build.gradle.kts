import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application") version "8.13.0"
    id("org.jetbrains.kotlin.android") version "2.2.20"
}

android {
    namespace = "io.github.binseo771117.ocrbench"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.binseo771117.ocrbench"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // traineddata는 이미 압축된 바이너리라 APK에서 다시 압축하지 않는다
    androidResources { noCompress += "traineddata" }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    // 측정 대상: 앱 크기·권한 영향도 확인하려고 main(앱) 의존성으로 넣는다
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")

    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
