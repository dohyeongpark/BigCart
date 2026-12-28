# BigCart 다른 PC 테스트 세팅

새 Windows PC에서 저장소를 받아 폰이나 에뮬레이터로 앱(AI 장보기 포함)을 테스트하기 위한 안내다. 2026-12-23 master(`a4d04a8`) 기준.

서버는 배포 서버에 바로 붙으므로 새 PC에 띄우지 않아도 된다. 명령은 모두 PowerShell 기준이다.

## 1. git에 없어서 따로 챙길 것

아래 파일은 저장소에 없다. 키 값과 비밀번호는 이 문서에도 적지 않는다.

| 챙길 것 | 새 PC에서 둘 곳 | 구하는 곳 | 없으면 |
| --- | --- | --- | --- |
| AI 모델 `gemma-4-E2B-it.litertlm` (약 2.5GB) | `models/` 에 받아 두고, 폰에 넣는다(5장) | [Hugging Face 모델 페이지](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm) 또는 PC005의 `C:\SSAFY\final_project\models` | AI 장보기가 규칙 기반의 간단한 추천만 한다 |
| 카카오 REST API 키 | `android/local.properties` 의 `kakao.restApiKey` | [카카오 개발자 콘솔](https://developers.kakao.com)의 앱 키, 또는 PC005의 같은 파일 | 매장 선택 화면에 지도 대신 약도가 나온다 |
| `google-services.json` | `android/app/google-services.json` | [Firebase 콘솔](https://console.firebase.google.com) → 프로젝트 설정 → 내 앱(`com.bigcart.app`), 또는 PC005의 같은 파일 | 푸시 알림을 받지 못한다 |
| `debug.keystore` (이미 앱이 깔린 폰을 쓸 때만) | `C:\Users\<사용자>\.android\debug.keystore` | 그 폰에 앱을 설치했던 PC의 같은 경로 | 덮어 설치가 안 된다(4장) |
| 시연 계정 비밀번호 | 파일에 두지 않는다 | 팀 내부 공유 | 시연 계정으로 로그인할 수 없다 |

모델, 카카오 키, `google-services.json` 이 없어도 빌드와 실행은 된다. PC005에서 옮길 때는 USB 등으로 직접 옮기고, 메신저 공개 방이나 git에는 올리지 않는다.

커밋과 push를 하지 않은 코드도 새 PC로 넘어오지 않는다. 옮기기 전에 원래 PC에서 `git status` 를 확인한다.

## 2. 프로그램 설치와 코드 받기

1. [Git](https://git-scm.com/download/win)과 [Android Studio](https://developer.android.com/studio) 2026.1.x를 설치한다. JDK는 Android Studio에 든 것을 쓰므로 따로 설치하지 않는다.
2. Android Studio의 SDK Manager에서 **Android SDK Platform 36**과 **Android SDK Platform-Tools**를 설치한다. 에뮬레이터를 쓰면 **Android Emulator**도 설치한다.
3. 저장소를 받는다. 경로에는 한글을 넣지 않는다.

```powershell
git clone https://github.com/dohyeongpark/BigCart.git C:\SSAFY\final_project
```

4. Android Studio에서 저장소 루트가 아니라 **`C:\SSAFY\final_project\android`** 폴더를 연다. 이때 `android/local.properties` 가 생기고 `sdk.dir` 이 자동으로 들어간다.
5. AGP나 Gradle을 올리라는 알림이 떠도 올리지 않는다. Gradle 9.1.0, AGP 8.13.0, Kotlin 2.2.21로 고정돼 있다.

## 3. 설정 파일 넣고 빌드하기

1. `android/local.properties` 에서 `sdk.dir` 줄은 그대로 두고 아래 줄을 더한다. PC005의 파일을 통째로 덮어쓰면 `sdk.dir` 이 달라질 수 있으니 필요한 줄만 옮긴다.

```properties
kakao.restApiKey=<카카오 REST API 키>
```

2. `google-services.json` 을 `android/app/` 에 넣는다.
3. Android Studio에서 Gradle Sync를 한다. 두 파일은 빌드할 때 앱에 들어가므로, 나중에 넣었다면 다시 빌드하고 설치해야 한다.
4. 빌드한다. 명령줄에서는 아래처럼 한다.

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
```

```powershell
cd C:\SSAFY\final_project\android
```

```powershell
.\gradlew.bat assembleDebug
```

만들어진 앱은 `android\app\build\outputs\apk\debug\app-debug.apk` 이다. 첫 빌드는 라이브러리를 내려받느라 오래 걸린다.

서버 주소는 넣지 않아도 배포 서버(`https://34-47-114-151.sslip.io/`)로 붙는다. 여기서 만든 주문과 회원은 **배포 서버에 실제로 남는다.**

## 4. 폰에 설치하기

폰에서 개발자 옵션의 **USB 디버깅**을 켜고 연결한 뒤, 폰 화면에 뜨는 허용 창을 누른다.

새 PowerShell 창을 열 때마다 `adb` 경로를 먼저 잡는다.

```powershell
$env:Path += ";$env:LOCALAPPDATA\Android\Sdk\platform-tools"
```

```powershell
adb devices
```

기기가 `device` 로 보이면 설치한다. 두 대 이상이면 `adb -s <시리얼>` 로 고른다.

```powershell
adb install -r C:\SSAFY\final_project\android\app\build\outputs\apk\debug\app-debug.apk
```

### 이미 앱이 깔린 폰이라면 (S23 등)

디버그 앱은 PC마다 다른 `debug.keystore` 로 서명된다. 다른 PC에서 설치한 앱 위에 그냥 설치하면 `INSTALL_FAILED_UPDATE_INCOMPATIBLE` 오류로 막힌다. Android Studio의 Run은 이때 **기존 앱을 지울지** 묻는데, 확인을 누르면 앱과 함께 **폰에 넣어 둔 AI 모델도 지워진다.**

**권장: 서명 파일을 맞춘다.** 원래 PC의 `C:\Users\<사용자>\.android\debug.keystore` 를 새 PC의 같은 위치에 복사하고, 다시 빌드해 `adb install -r` 로 설치한다. 새 PC에 이미 이 파일이 있으면 먼저 다른 이름으로 백업한다. 바꾼 뒤에는 새 PC에서 예전 서명으로 설치했던 다른 앱이 덮어 설치되지 않는다.

**서명 파일을 못 구하면** 앱을 지우고 새로 설치한 뒤 5장으로 모델을 다시 넣는다. 로그인도 다시 해야 한다.

```powershell
adb uninstall com.bigcart.app
```

모델을 지키려면 `adb uninstall`, `pm clear`, 폰 설정의 "데이터 삭제"를 쓰지 않는다.

## 5. AI 모델 넣기

1. 모델을 받는다. 로그인 없이 받을 수 있다. 끊기면 같은 명령을 다시 실행하면 이어서 받는다. 이름이 비슷한 `-gpu`, `-web` 파일이 아니라 아래 파일을 받는다.

```powershell
mkdir C:\SSAFY\final_project\models -Force
```

```powershell
curl.exe -L -C - -o C:\SSAFY\final_project\models\gemma-4-E2B-it.litertlm https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm
```

2. 파일이 온전한지 확인한다. 크기는 `2,481,831,936` 바이트이고, 해시는 `3BBD6AF6E175FEC302CF1A0EBBBF13A0DD15A446215E20ABEC980042D9F27415` 이어야 한다.

```powershell
Get-FileHash C:\SSAFY\final_project\models\gemma-4-E2B-it.litertlm
```

3. 폰에서 앱을 한 번 열어 로그인하고 AI 장보기 화면까지 들어간다. 모델을 둘 폴더가 이때 만들어진다.
4. 모델을 폰에 넣는다. **파일 이름은 바꾸지 않는다.** 앱이 이 이름만 찾는다.

```powershell
adb push C:\SSAFY\final_project\models\gemma-4-E2B-it.litertlm /sdcard/Android/data/com.bigcart.app/files/llm/
```

5. 폰에 들어간 크기가 `2481831936` 인지 확인한다. S23은 이 파일을 넣다가 USB 연결이 자주 끊겼다. 크기가 다르면 4번을 다시 한다.

```powershell
adb shell ls -l /sdcard/Android/data/com.bigcart.app/files/llm/
```

6. 앱을 완전히 껐다가 다시 연다.

```powershell
adb shell am force-stop com.bigcart.app
```

## 6. 에뮬레이터로 테스트하기

Device Manager에서 Pixel 8을 만든다. 집 PC에서 쓴 기종이다. 이후 설치와 모델 넣기는 4장, 5장과 같다.

- 시스템 이미지는 **Google Play가 포함된 x86_64**를 고른다. 푸시 알림에 Google Play 서비스가 필요하다.
- AI까지 테스트하려면 RAM을 6GB 이상, 내부 저장 공간을 10GB 이상으로 잡는다. RAM 값은 모델 크기로 어림한 것이고 재 본 값은 아니다. PC005의 Pixel 10 에뮬레이터는 RAM이 2GB로 만들어져 있었다.
- 에뮬레이터는 GPU를 못 써서 CPU로 답한다. 폰보다 느리니 속도는 폰에서 잰다.
- 에뮬레이터의 Wipe Data도 앱과 모델을 지운다.

## 7. 잘 됐는지 확인하기

| 확인할 것 | 정상 | 안 되면 |
| --- | --- | --- |
| 로그인, 상품 목록 | 상품과 사진이 나온다 | 폰 브라우저로 [카탈로그 API](https://34-47-114-151.sslip.io/api/catalog)가 열리는지 본다 |
| 매장 선택 지도 | 카카오 지도가 나온다 | 약도면 `kakao.restApiKey` 를 확인하고 다시 빌드한다 |
| AI 장보기 | 모델 안내 문구 없이 답한다 | "AI 모델이 없어 지금은 간단한 추천만 할 수 있어요"가 보이면 5장의 이름, 폴더, 크기를 확인한다 |
| 푸시 알림 | 주문 상태가 바뀌면 알림이 온다 | `google-services.json` 위치와 앱 알림 권한을 확인한다 |

AI가 GPU로 도는지는 아래 명령을 켜 두고 AI 장보기에서 말을 걸어 본다. `init gemma-4-E2B-it.litertlm GPU` 가 나오면 GPU, `CPU` 가 나오면 CPU다.

```powershell
adb logcat -s LiteRtLmEngine
```

### 테스트할 때 알아 둘 것

- 시연 계정 이메일은 [DB 설계 문서](<BigCart DB 설계.md>) 1장에 있다. 고객과 쇼퍼 흐름을 모두 보려면 두 계정이 필요하다.
- 주문은 배송지가 매장에서 20km 이내여야 한다. 대구점이나 대구혁신도시점 근처 주소를 쓴다.
- 쇼퍼의 [매장 도착]은 매장 200m 안에서만 된다. Python이 있으면 저장소 루트에서 위치를 바꿔 테스트하고, 끝나면 반드시 끈다.

```powershell
python scripts/mock_gps.py daegu
```

```powershell
python scripts/mock_gps.py off
```

## 8. 자주 만나는 문제

| 증상 | 원인과 해결 |
| --- | --- |
| `SDK location not found` | `android/local.properties` 에 `sdk.dir` 이 없다. Android Studio로 `android` 폴더를 한 번 연다 |
| `JAVA_HOME is not set` | 3장의 `JAVA_HOME` 명령을 같은 창에서 실행한다 |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | 서명이 다르다. 4장을 본다 |
| `adb` 를 찾을 수 없음 | 4장의 경로 명령을 같은 창에서 실행한다 |
| `adb devices` 에 `unauthorized` | 폰의 USB 디버깅 허용 창을 누른다 |

## 9. (선택) 서버도 새 PC에서 띄우기

서버 코드를 고쳐 보거나 배포 서버에 데이터를 남기고 싶지 않을 때만 한다. Docker Desktop과 JDK 21이 필요하다.

1. `server/.env.example` 을 `server/.env` 로 복사하고 DB 비밀번호 두 개를 정해 넣는다. 나머지는 비워도 실행된다.
   - 관리자 웹(`/admin`)을 쓰려면 `BIGCART_ADMIN_EMAIL` 과 `BIGCART_ADMIN_PASSWORD`(8자 이상)도 넣는다. 서버가 뜰 때 그 계정을 만든다. 시드에는 관리자 계정이 없다.
   - 메일 계정을 비워 두면 비밀번호 재설정 인증번호는 메일 대신 서버 로그에 찍힌다(`local` 프로필에서만).
   - 2026-12-28 전에 만든 DB 가 남아 있으면 `docker compose down -v` 로 지우고 다시 띄운다(`users.token_version` 컬럼이 없으면 로그인이 안 된다).
2. `server` 폴더에서 DB와 서버를 차례로 띄운다.

```powershell
docker compose up -d
```

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

3. `android/local.properties` 에 서버 주소를 넣고 앱을 다시 빌드한다.
   - 에뮬레이터: `bigcart.baseUrl=http://10.0.2.2:8080/`
   - USB로 연결한 폰: `bigcart.baseUrl=http://localhost:8080/` 을 넣고, 폰을 연결할 때마다 아래 명령을 실행한다.

```powershell
adb reverse tcp:8080 tcp:8080
```

배포 서버로 돌아가려면 `bigcart.baseUrl` 줄을 지우고 다시 빌드한다.

## 확인한 범위

- **확인함(2026-12-23, PC005):** git에서 받은 코드만으로, 1장의 파일 없이 `assembleDebug` 성공. PC005의 모델 파일과 Hugging Face 파일의 크기와 해시 일치. 배포 서버 응답.
- **확인하지 않음:** 완전히 새로운 PC에서 처음부터 끝까지 따라 하기, `debug.keystore` 를 옮겨 덮어 설치하기, 9장의 로컬 서버 실행.
