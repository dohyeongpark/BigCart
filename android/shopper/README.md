# shopper 모듈

쇼퍼 앱(화면 + 버튼 동작·기기 기능). A(국가희) 담당. 서버 API 는 B(박도형).

| 화면 | 파일 | 기획서 |
|---|---|---|
| 승인 대기 | `ui/pending/ShopperPendingScreen.kt` | - |
| 하단 탭(오늘 주문·피킹·배달·마이) | `ui/main/ShopperMainScreen.kt`, `ui/home/ShopperHomeScreen.kt` | - |
| 주문 화면(서버 status 별: 수락 전 / 매장 이동 / 장보기 / 결제 완료 / 배송 중 / 완료·취소) | `ui/order/ShopperOrderScreen.kt` | ⑤ 품목별 장보기 |
| 영수증 촬영·대조·결제 완료 | `ui/receipt/ReceiptScreen.kt` | 피그마 receipt 흐름 |

## 버튼 동작

모든 동작은 ViewModel → `ShopperRepository` → 서버 API 순서이고, 화면은 서버가 돌려준 주문을 다시 그린다(앱은 다음 상태·금액을 정하지 않음). 요청 중에는 버튼을 막고, 실패하면 서버 오류 문구(`ApiErrorCode`)를 토스트로 띄운다.

| 버튼 | 동작 | API(추정, `TODO(명세 9장)`) |
|---|---|---|
| 주문 수락 | 수락 | `POST api/shopper/orders/{id}/accept` |
| 매장 도착 · 장보기 시작 | 위치 권한 → 현재 위치(최대 5초) → 전송. 거절·실패하면 좌표 없이 보내고 서버가 판단 | `POST .../arrive` |
| 담음 / 품절(확인 시트) | 품목 상태 변경. 환불액·전 품목 품절 취소는 서버 | `POST .../items/{itemId}/pick`, `.../sold-out` |
| 영수증 사진 추가 | 영수증 화면으로 이동 | - |
| 영수증: 카메라 촬영 | CameraX 로 찍어 긴 변 1600px JPEG 로 줄여 모음 | - |
| 영수증: 갤러리에서 추가 | Photo Picker(권한 불필요) 여러 장 → 확인 화면에서 빼기/추가 | - |
| 영수증: 사진 N장 인식하기 | 모은 사진을 기기(ML Kit)에서 한 건으로 읽어 주문과 대조 → 대조 결과 또는 "일부 누락". 사진은 보내지 않음 | - |
| 영수증: 직접 확인(금액 수정) | 숫자 입력 → 기기에서 다시 계산. 서버로 보내지 않음 | - |
| 영수증: 결제 완료 처리 | 영수증 요약(일치 품목 수·품목별 금액·합계)을 JSON 으로 저장(실패해도 계속) → 결제 완료. 대기 품목이 남았으면 서버가 ITEMS_PENDING | `POST .../receipt`, `POST .../pay` |
| 배송 출발 | PAID → DELIVERING | `POST .../depart` |
| 문 앞 사진 찍고 배달 완료 | 카메라 권한 → 시스템 카메라(FileProvider) → JPEG 전송 | `POST .../door-delivered` (multipart `photo`) |
| 고객에게 전화 | 전화 앱 다이얼 화면(ACTION_DIAL, 통화 권한 불필요) | - |
| 마이: 완료한 배달 / 정산 내역 / 알림 설정 / 고객센터 | 완료한 배달 목록 화면 / 배달비 정산 화면 / 시스템 앱 알림 설정 / 번호 확정 전 안내 | 정산 금액은 `GET /api/shopper/settlements` 값 |

- 기기 기능 모음: `device/DeviceActions.kt`(전화·위치·사진 줄이기·권한), `device/ReceiptCamera.kt`(CameraX).
- 권한: `CAMERA`, `ACCESS_FINE/COARSE_LOCATION` 은 실행 중에 묻는다. 카메라·GPS 는 `required=false`(고객 앱과 같은 APK).

## 가짜 서버로 흐름 확인

- `data/fake/FakeShopperRepository.kt` 가 서버 대신 상태를 바꿔 준다. 앱 실행 후 가짜 로그인 `shopper*` 로 들어가면 수락 → 도착 → 담음/품절 → 영수증 → 결제 → 배송 → 완료까지 눌러 볼 수 있다.
- 영수증은 가짜 저장소에서도 기기 ML Kit 로 읽는다. 가짜 저장소는 서버처럼 결제 전(SHOPPING)에만 영수증 요약을 받아 주문에 기록한다.
- 서버가 열리면 `di/ShopperRepositoryModule.kt` 의 `@Binds` 만 `RemoteShopperRepository` 로 바꾼다.
- 동작 테스트: `src/test/.../ShopperActionsTest.kt`(`./gradlew :shopper:testDebugUnitTest`).
