# App

Android 앱의 성능 개선, 구조 변경, 기술 선택 근거를 수치로 남긴다.

## 대상

- 성능: 앱 시작 시간, 화면 첫 렌더링 시간, 리컴포지션 횟수, APK 크기, 메모리
- 구조: `core`, `customer`, `shopper`, `ai` 모듈 분리 전후 빌드 시간, 가짜 Repository와 실제 Repository를 바꾸는 방식
- 기술 선택: Compose, Hilt, Room, Retrofit 등을 다른 선택지와 비교한 이유

## 기록 항목

- 변경 전과 변경 후 수치
- 측정 도구: Android Studio Profiler, Macrobenchmark, Gradle build scan 중 쓴 것
- 반복 횟수
- 환경: 기기 모델, Android 버전, debug 또는 release 빌드
- 결론: 얼마나 나아졌고 무엇을 포기했는지

## 파일 이름

`YYYY-MM-DD-주제.md` 형식으로 쓴다. 예시: `2026-12-14-cold-start.md`
