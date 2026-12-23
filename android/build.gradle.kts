// 루트 빌드 스크립트: 플러그인 버전만 선언하고 각 모듈에서 적용한다.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.paparazzi) apply false
}

// 화면 그림 비교는 PC 의 언어에 따라 "○" 같은 글자를 다른 글꼴로 그린다. 어느 PC 에서나 같게 한국어로 고정한다.
subprojects {
    tasks.withType<Test>().configureEach {
        systemProperty("user.language", "ko")
        systemProperty("user.country", "KR")
    }
}
