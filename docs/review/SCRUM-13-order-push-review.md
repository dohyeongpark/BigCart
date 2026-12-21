# SCRUM-13 주문 알림(FCM) 연결: 검토 안내

- 브랜치: `feature/SCRUM-13-order-push` → `master`
- 검토자: 박도형(서버), 작성: 국가희(앱). 서버 코드도 바뀌어서 서버 담당자의 검토가 필요합니다.
- **`master` 에 머지하면 `server/` 변경이 운영 VM 에 자동 배포됩니다.** 브랜치 push 와 MR 에서는 테스트만 돕니다.

## 1. 무엇이 바뀌나

| 상황 | 전 | 후 |
| --- | --- | --- |
| 고객이 주문 | 쇼퍼에게 알림 없음(코드에 TODO) | 승인된 쇼퍼 모두에게 "새 주문이 들어왔어요" FCM |
| 쇼퍼가 수락, 고객이 취소 | 다른 쇼퍼 목록에 주문이 남아 있음 | 제목 없는 FCM 으로 쇼퍼 목록만 다시 조회 |
| 쇼퍼가 수락 전 주문 상세를 엶 | 403 `FORBIDDEN` (수락 버튼을 볼 수 없음) | 승인된 쇼퍼는 조회 가능, 개인정보는 뺌 |
| 알림을 누름 | 반응 없음 | 로그인한 역할의 주문 화면이 열림 |
| 앱을 보는 중에 푸시가 옴 | 주문 상세와 쇼퍼 홈만 갱신 | 고객 홈 알림 점·주문내역·알림함, 쇼퍼 인증 화면도 갱신 |

고객에게 가는 기존 알림(수락·장보기·품절·결제·배송·완료·취소)의 시점과 문구는 바꾸지 않았습니다. DB 스키마 변경과 마이그레이션도 없습니다.

## 2. 서버에서 꼭 봐 주세요

### 2-1. 수락 전 주문 상세의 공개 범위 (가장 중요)
`shopper/service/ShopperOrderServiceImpl.java` 의 `getOrder`, `detail`

- `PLACED` 이고 담당 쇼퍼가 없을 때만, 회원권이 승인된 쇼퍼에게 엽니다. 나머지는 전처럼 담당 쇼퍼만 볼 수 있습니다.
- 담당이 정해지기 전에는 `customerPhone`, `requestNote` 가 `null` 이고 `address` 는 앞 두 단어(예: 대구광역시 북구)입니다.
- [ ] 이 공개 범위가 괜찮은가? 요청 사항은 공동현관 비밀번호가 들어갈 수 있어 뺐습니다.
- [ ] 상품 목록과 가린 고객 이름은 수락 전에도 보입니다. 괜찮은가?

### 2-2. 새 주문 푸시를 받는 쇼퍼
`mapper/membership/MembershipMapper.xml` 의 `selectApprovedShopperTokens`

- 최근 심사 행이 승인이고 1년이 지나지 않았으며 FCM 토큰이 있는 쇼퍼 **모두**입니다. 매장이나 거리로 거르지 않습니다.
- 만료 규칙은 기존 `membershipSelect` 를 그대로 써서 한 곳에만 있습니다.
- [ ] 모든 승인 쇼퍼에게 보내는 정책이 맞는가?

### 2-3. 발송 방식
`notification/service/NotificationServiceImpl.java` 의 `notifyNewOrder`, `refreshAvailableOrders`

- 기존 `sendAfterCommit` 을 써서 커밋 뒤에만 보냅니다.
- 새 주문은 쇼퍼 알림함(`notification` 테이블)에 저장하지 않습니다.
- 주문 생성·수락·취소마다 승인 쇼퍼 수만큼 FCM 을 보냅니다. 발송 스레드는 2개, 대기열은 200개이고, 넘치면 요청 스레드가 직접 보냅니다.
- [ ] 쇼퍼가 많아지기 전에 타임아웃(SCRUM-72)과 무효 토큰 정리(SCRUM-86)를 먼저 할지 정해 주세요. 이 MR 에는 없습니다.
- [ ] `NotificationServiceImpl` 이 `MembershipMapper` 를 직접 씁니다. `MembershipServiceImpl` 이 이미 `NotificationService` 를 쓰고 있어 순환 참조를 피하려고 이렇게 했습니다. 괜찮은가?

### 2-4. 작은 변경
- `OrderStoreRowDto` 와 `selectStore` 에 매장 이름 추가(알림 문구용)
- `ShopperOrderController` 의 Swagger 설명
- `docs/BigCart 서버 구조.md` 의 해당 설명

## 3. 앱 변경 (참고)

- `core/fcm/BigCartMessagingService.kt`: 알림을 누르면 주문 번호를 넘겨 앱을 열고, 회원권 결과도 화면에 전달
- `app/MainActivity.kt`, `navigation/BigCartNavHost.kt`: 자동 로그인이 끝난 뒤 역할에 맞는 주문 화면으로 이동
- `HomeScreen`, `OrderScreens`, `NotificationScreen`, `ShopperPendingScreen`: 푸시가 오면 다시 조회

## 4. 확인한 것과 남은 것

확인함
- 서버 테스트 124개 통과. 추가한 테스트는 2개입니다.
  - `NotificationApiIntegrationTest`: 새 주문 푸시가 승인된 쇼퍼에게만 가고, 취소하면 갱신 FCM 이 감
  - `ShopperOrderApiIntegrationTest`: 수락 전에는 개인정보가 빠지고, 승인 대기 쇼퍼는 403
- 작업한 PC 에 Docker 가 없어 Testcontainers 대신 임시 MySQL 8.0 으로 돌렸습니다. 운영과 같은 8.4 결과는 MR 파이프라인의 `test-server` 로 확인해 주세요.
- 앱 디버그 빌드와 단위 테스트 통과
- 서비스 계정 키로 FCM 인증 통과(가짜 기기 토큰으로 호출)

아직 확인하지 못함
- 실제 폰에서 푸시를 받고 눌러 보는 것(SCRUM-54). 앱 쪽 변경에는 새 자동 테스트가 없습니다.

## 5. 푸시가 실제로 나가려면

VM 에 Firebase 키와 환경 변수가 있어야 합니다. 없어도 서버는 뜨고 주문도 되지만 FCM 은 로그만 남깁니다.

1. 키 파일을 `/srv/bigcart/secrets/firebase.json` 에 둡니다(소유자 `gitlab-runner`, 권한 600).
2. `/srv/bigcart/.env` 에 `BIGCART_FCM_CREDENTIALS=/app/secrets/firebase.json` 을 넣습니다.
3. **파일을 먼저 두고 값을 넣어 주세요.** 값만 있고 파일이 없으면 서버가 시작하지 못합니다.

자세한 순서는 `docs/BigCart 서버 배포.md` 3장에 있습니다. 키 파일은 저장소에 올리지 않습니다.

## 6. 머지 뒤 확인 순서

1. 승인된 쇼퍼 폰과 고객 폰에서 각각 로그인합니다.
2. 고객이 주문하면 쇼퍼 폰에 새 주문 알림이 오고, 누르면 주문 화면이 열리는지 봅니다.
3. 쇼퍼가 수락하면 고객 폰에 "쇼퍼가 배정됐어요" 가 오는지 봅니다.
4. 고객 화면을 켠 채로 장보기·결제·배송을 진행해 화면이 저절로 바뀌는지 봅니다.
