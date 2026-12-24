plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.daggerHilt)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.googleDevtoolsKsp)
}

// ★ 최상위 레벨에 배치 (android{} 바깥)
configurations.configureEach {
    exclude(group = "com.intellij", module = "annotations")
}

kotlin {
    jvmToolchain(17)

    compilerOptions {
        // Material3 TimePickerState 같은 실험적 API 허용
        optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
        // optIn.add("androidx.compose.material.ExperimentalMaterialApi")
    }
}

android {
    namespace = "com.example.videoalarm"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.example.videoalarm.local"
        minSdk = 26
        targetSdk = 37
        versionCode = 14
        versionName = "1.10.1"
    }

    buildFeatures { compose = true }
    androidResources { noCompress += "mp4" }

    // Java 컴파일 타깃도 17로 맞추기
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }


    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    // Core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)

    // Compose (BOM 기반)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.material.icons.core)      // Icons 객체
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.material3)

    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.activity)

    // Hilt
    implementation(libs.hilt.android)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.navigation.runtime.ktx)
    implementation(libs.androidx.hilt.navigation.compose)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.hilt.compiler)

    implementation(libs.coil3)                 // core
    implementation(libs.coil3.compose)         // coil3.compose.AsyncImage
    implementation(libs.coil3.video)           // VideoFrameDecoder

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)

    // Test
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)           // ← androidx-junit
    androidTestImplementation(libs.androidx.espresso.core)   // ← androidx-espresso-core
    androidTestImplementation(libs.androidx.ui.test.junit4)  // ← androidx-ui-test-junit4


    //implementation("org.jetbrains.kotlin:kotlin-metadata-jvm:2.2.21")
}
