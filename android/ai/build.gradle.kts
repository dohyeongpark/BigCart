import java.util.Properties

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.kotlin.serialization)
    // 화면 PNG 스냅샷: ./gradlew :ai:recordPaparazziDebug (src/test 의 *ScreenshotTest)
    alias(libs.plugins.paparazzi)
}

// SSAFY GMS(GPT mini) 설정. local.properties 에만 둔다(커밋 안 됨). 키가 없으면 규칙 기반 추천으로 동작.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun gmsProp(key: String, default: String) = localProps.getProperty(key, default).trim().replace("\"", "")

android {
    namespace = "com.bigcart.ai"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        buildConfigField("String", "GMS_API_KEY", "\"${gmsProp("bigcart.gmsApiKey", "")}\"")
        // TODO(GMS): 모델명·엔드포인트는 SSAFY GMS 안내 문서 값으로 확인.
        buildConfigField("String", "GMS_MODEL", "\"${gmsProp("bigcart.gmsModel", "gpt-5.4-nano")}\"")
        buildConfigField(
            "String", "GMS_URL",
            "\"${gmsProp("bigcart.gmsUrl", "https://gms.ssafy.io/gmsapi/api.openai.com/v1/chat/completions")}\"",
        )
        // 어떤 엔진을 쓸지: ondevice(기본, LiteRT-LM) 또는 gms. local.properties 의 bigcart.aiEngine 으로 바꾼다.
        buildConfigField("String", "AI_ENGINE", "\"${gmsProp("bigcart.aiEngine", "ondevice")}\"")
        // 온디바이스 모델 파일 이름. 비우면 모델 폴더에서 처음 찾은 .litertlm 을 쓴다.
        buildConfigField("String", "ONDEVICE_MODEL", "\"${gmsProp("bigcart.onDeviceModel", "")}\"")
        // gpu(기본, 실패하면 CPU 로 전환) 또는 cpu.
        buildConfigField("String", "ONDEVICE_BACKEND", "\"${gmsProp("bigcart.onDeviceBackend", "gpu")}\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // 온디바이스 LLM 런타임. kotlin-reflect 2.4 를 끌고 와서 앱 전체 Kotlin 표준 라이브러리가 2.4 로 올라가므로 빼고,
    // 프로젝트 Kotlin 버전(2.2.21)의 kotlin-reflect 를 대신 넣는다.
    implementation(libs.litertlm.android) {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-reflect")
    }
    implementation(libs.kotlin.reflect)
    implementation(libs.androidx.core.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // 스냅샷 테스트의 가짜 CatalogApi 가 retrofit Response 를 쓴다.
    testImplementation(libs.retrofit)

    // 기기 위 성능 측정(OnDeviceEvalTest). ./gradlew :ai:connectedDebugAndroidTest
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.junit)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        // LiteRT-LM 이 Kotlin 2.4 메타데이터로 배포돼서, 이 모듈에서만 메타데이터 버전 검사를 건너뛴다.
        freeCompilerArgs.add("-Xskip-metadata-version-check")
    }
}
