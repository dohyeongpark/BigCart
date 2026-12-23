import java.util.Properties

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.kotlin.serialization)
}

// 서버 주소 기본값은 B 가 배포한 GCP 서버(2026-12-17). 로컬 서버로 바꿀 때만 local.properties 의 bigcart.baseUrl 을 쓴다(커밋 안 됨).
// 예) bigcart.baseUrl=http://10.0.2.2:8080/  (에뮬레이터에서 PC 의 localhost)
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val baseUrl: String = localProps.getProperty("bigcart.baseUrl", "https://34-47-114-151.sslip.io/")
// 매장 선택 화면의 카카오 정적 지도용 REST API 키(커밋 안 됨). 없으면 약도로 보여 준다.
val kakaoRestApiKey: String = localProps.getProperty("kakao.restApiKey", "").trim()

android {
    namespace = "com.bigcart.core"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
        buildConfigField("String", "BASE_URL", "\"$baseUrl\"")
        buildConfigField("String", "KAKAO_REST_API_KEY", "\"$kakaoRestApiKey\"")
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
    // core 는 다른 모듈에 네트워크·DTO·저장소 API를 노출하므로 api(...) 로 둔다.
    api(libs.retrofit)
    api(libs.retrofit.kotlinx.serialization)
    api(libs.okhttp)
    implementation(libs.okhttp.logging)
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.android)
    api(libs.androidx.datastore.preferences)
    api(libs.androidx.compose.material.icons.extended)
    api(platform(libs.firebase.bom))
    api(libs.firebase.messaging)
    implementation(libs.androidx.core.ktx)
    // 프로필 사진 고르기(Photo Picker)와 회전 보정.
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.exifinterface)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    // 상품 사진. 네트워크는 Coil 기본 OkHttp 클라이언트를 쓴다(앱 API 클라이언트는 JWT 를 붙이므로 외부 이미지 서버에 쓰지 않는다).
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    // 하단 탭 바의 리퀴드 글래스 효과.
    implementation(libs.kyant.backdrop)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
