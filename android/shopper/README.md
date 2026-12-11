# shopper 모듈 (B 담당)

쇼퍼 앱 화면이 들어갈 자리입니다. A는 이 모듈의 내용을 작성하지 않습니다.

연결 방법(제안):
- `fun NavGraphBuilder.shopperGraph(navController: NavController)` 를 이 모듈에 만들고
- `app/.../BigCartNavHost.kt` 의 `Route.ShopperHome` 자리 표시 화면을 그 그래프로 바꿉니다.
- 공통 경로(`core/navigation/Routes.kt`)·Retrofit 인터페이스(`core/network/api`)에 쇼퍼용 항목이 필요하면 A에게 요청해 주세요.
