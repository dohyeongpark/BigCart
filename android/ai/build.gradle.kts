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

    // TODO(A01): 모델 붙일 때 주석 해제. 버전은 그 시점의 최신 안정판을 확인해서 넣는다.
    // implementation("com.google.mediapipe:tasks-genai:<version>")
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
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
