package com.bigcart.shopper

import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.api.MemberApi
import com.bigcart.core.network.api.ShopperApi
import com.bigcart.core.network.dto.ShopperLocationRequest
import com.bigcart.core.network.dto.ShopperLocationResponse
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperOrderSummaryDto
import com.bigcart.shopper.data.fake.FakeShopperRepository
import com.bigcart.shopper.data.remote.RemoteShopperRepository
import com.bigcart.shopper.data.repository.ShopperRepository
import com.bigcart.shopper.device.DeliveryLocationReporter
import com.bigcart.shopper.device.DeviceFix
import com.bigcart.shopper.device.orNewer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy

/** 배송 중 위치 보내기: 10초마다 보내고, 서버가 배송 중인 주문이 없다고 답하면 멈춘다. */
@OptIn(ExperimentalCoroutinesApi::class)
class DeliveryLocationReporterTest {

    /** 서버 대신 [answers] 를 차례로 답한다. 다 쓰면 "배송 중인 주문 없음". 받은 좌표와 받은 시각을 적어 둔다. */
    private class Server(private val scope: TestScope, answers: List<Result<Boolean>>) : ShopperRepository by FakeShopperRepository() {
        private val left = ArrayDeque(answers)
        val received = mutableListOf<Pair<Double?, Double?>>()
        val receivedAt = mutableListOf<Long>()

        override suspend fun reportLocation(latitude: Double?, longitude: Double?): Result<Boolean> {
            received += latitude to longitude
            receivedAt += scope.currentTime
            return left.removeFirstOrNull() ?: Result.success(false)
        }
    }

    private val delivering = Result.success(true)
    private fun failure(code: ApiErrorCode) = Result.failure<Boolean>(ApiException(code))

    private fun TestScope.reporter(server: Server, latest: () -> DeviceFix?) = DeliveryLocationReporter(server, latest) { currentTime }

    @Test fun `서버가 배송 중이라고 답하는 동안 10초마다 보내고 아니라고 답하면 멈춘다`() = runTest {
        val server = Server(this, List(2) { delivering })
        reporter(server) { DeviceFix(35.9, 128.6, atMs = currentTime) }.run()

        assertEquals(listOf(0L, 10_000L, 20_000L), server.receivedAt)
        assertEquals(List(3) { 35.9 to 128.6 }, server.received)
        // 마지막 답(배송 중 아님)을 받고는 기다리지 않고 끝난다.
        assertEquals(20_000L, currentTime)
    }

    @Test fun `그때그때 가장 최근 위치를 보낸다`() = runTest {
        val server = Server(this, List(2) { delivering })
        val latitudeAt = mapOf(0L to 35.90, 10_000L to 35.91, 20_000L to 35.92)
        reporter(server) { DeviceFix(latitudeAt.getValue(currentTime), 128.6, atMs = currentTime) }.run()

        assertEquals(listOf(35.90, 35.91, 35.92), server.received.map { it.first })
    }

    @Test fun `아직 위치가 없으면 좌표 없이 보낸다`() = runTest {
        val server = Server(this, listOf(delivering))
        reporter(server) { null }.run()

        assertEquals(List(2) { null to null }, server.received)
    }

    @Test fun `신호가 끊겨 30초보다 오래된 위치는 보내지 않는다`() = runTest {
        val server = Server(this, List(4) { delivering })
        // 처음 한 번만 위치를 얻고 그 뒤로 끊겼다.
        reporter(server) { DeviceFix(35.9, 128.6, atMs = 0) }.run()

        assertEquals(listOf(0L, 10_000L, 20_000L, 30_000L, 40_000L), server.receivedAt)
        assertEquals(List(4) { 35.9 to 128.6 } + (null to null), server.received)
    }

    @Test fun `네트워크나 서버 오류는 다음 차례에 다시 보낸다`() = runTest {
        val server = Server(this, listOf(failure(ApiErrorCode.NETWORK), failure(ApiErrorCode.INTERNAL_ERROR), delivering))
        reporter(server) { null }.run()

        assertEquals(listOf(0L, 10_000L, 20_000L, 30_000L), server.receivedAt)
    }

    @Test fun `로그아웃했거나 쇼퍼가 아니면 바로 멈춘다`() = runTest {
        for (code in listOf(ApiErrorCode.UNAUTHORIZED, ApiErrorCode.FORBIDDEN, ApiErrorCode.NOT_FOUND, ApiErrorCode.INVALID_INPUT, ApiErrorCode.UNKNOWN)) {
            val server = Server(this, listOf(failure(code), delivering))
            reporter(server) { null }.run()
            assertEquals(code.name, 1, server.received.size)
        }
        assertEquals(0L, currentTime)
    }

    @Test fun `ApiException 이 아닌 오류도 멈춘다`() = runTest {
        val server = Server(this, listOf(Result.failure(IllegalStateException("예상 못 한 오류")), delivering))
        reporter(server) { null }.run()

        assertEquals(1, server.received.size)
    }

    @Test fun `배달이 끝나지 않아도 6시간이 지나면 멈춘다`() = runTest {
        val server = Server(this, List(10_000) { delivering })
        reporter(server) { null }.run()

        assertEquals(DeliveryLocationReporter.MAX_RUN_MS, currentTime)
        assertEquals((DeliveryLocationReporter.MAX_RUN_MS / DeliveryLocationReporter.INTERVAL_MS).toInt(), server.received.size)
    }

    @Test fun `취소하면 더 보내지 않는다`() = runTest {
        val server = Server(this, List(100) { delivering })
        val job = launch { reporter(server) { null }.run() }
        advanceTimeBy(25_000); runCurrent()
        job.cancel(); advanceUntilIdle()

        assertEquals(listOf(0L, 10_000L, 20_000L), server.receivedAt)
        assertTrue(job.isCancelled)
    }

    // ---------------- GPS 와 기지국 위치 가운데 고르기 ----------------

    private fun fix(atMs: Long, accuracyM: Float) = DeviceFix(35.9, 128.6, atMs, accuracyM)

    @Test fun `처음 온 위치는 정확하지 않아도 받는다`() {
        assertEquals(fix(0, 1_500f), null.orNewer(fix(0, 1_500f)))
    }

    @Test fun `GPS 수준의 위치는 늘 최신 값으로 바꾼다`() {
        // 오차가 조금 커졌어도(5m → 30m) 새 위치다.
        assertEquals(fix(5_000, 30f), fix(0, 5f).orNewer(fix(5_000, 30f)))
        assertEquals(fix(5_000, 50f), fix(0, 5f).orNewer(fix(5_000, 50f)))
    }

    @Test fun `방금 GPS 위치를 받았으면 덜 정확한 기지국 위치로 덮지 않는다`() {
        assertEquals(fix(0, 5f), fix(0, 5f).orNewer(fix(5_000, 1_500f)))
        assertEquals(fix(0, 5f), fix(0, 5f).orNewer(fix(15_000, 1_500f)))
    }

    @Test fun `GPS 가 15초 넘게 끊기면 기지국 위치라도 받는다`() {
        assertEquals(fix(15_001, 1_500f), fix(0, 5f).orNewer(fix(15_001, 1_500f)))
    }

    @Test fun `덜 정확한 위치끼리는 더 정확하거나 같은 쪽으로 바꾼다`() {
        assertEquals(fix(5_000, 800f), fix(0, 1_500f).orNewer(fix(5_000, 800f)))
        assertEquals(fix(5_000, 1_500f), fix(0, 1_500f).orNewer(fix(5_000, 1_500f)))
        assertEquals(fix(0, 800f), fix(0, 800f).orNewer(fix(5_000, 1_500f)))
        // 오차를 모르는 위치(아주 큰 값)도 같은 규칙이다.
        assertEquals(fix(0, 800f), fix(0, 800f).orNewer(fix(5_000, Float.MAX_VALUE)))
    }

    // ---------------- 실제 저장소: 위치 보내기를 켜는 때 ----------------
    // 서버로 나가는 경로·본문은 core 의 ShopperLocationApiTest 가 확인한다(이 모듈의 테스트 환경에서는 OkHttp 를 못 띄운다).

    /** 서버 대신 [order]·[orders] 를 답한다. [order] 가 없으면 네트워크 오류. 그 밖의 요청은 이 테스트에서 부르지 않는다. */
    private class Api(var order: ShopperOrderDetailDto? = null, var orders: List<ShopperOrderSummaryDto> = emptyList()) : ShopperApi by unused() {
        val locations = mutableListOf<ShopperLocationRequest>()
        override suspend fun getMyOrders(size: Int?, beforeId: Long?) = orders
        override suspend fun getOrder(orderId: Long) = order ?: throw IOException("서버에 닿지 못함")
        override suspend fun depart(orderId: Long) = order ?: throw IOException("서버에 닿지 못함")
        override suspend fun reportLocation(body: ShopperLocationRequest): ShopperLocationResponse {
            locations += body
            return ShopperLocationResponse(delivering = locations.size < 2)
        }
    }

    private val api = Api()
    private var starts = 0
    private val remote = RemoteShopperRepository(api, unused<MemberApi>()) { starts++ }

    private fun order(status: OrderStatus) = ShopperOrderDetailDto(
        id = 7, storeName = "코스트코 대구점", status = status, customerName = "장보기왕", items = emptyList(), itemsAmount = 0, createdAt = "2026-12-23T13:00:00",
    )

    private fun summary(id: Long, status: OrderStatus) = ShopperOrderSummaryDto(id, "코스트코 대구점", status, "장보기왕", itemCount = 1, createdAt = "2026-12-23T13:00:00")

    @Test fun `위치를 보내고 서버의 답을 그대로 준다`() = runTest {
        assertEquals(true, remote.reportLocation(35.90637, 128.618092).getOrThrow())
        assertEquals(false, remote.reportLocation(null, null).getOrThrow())

        assertEquals(listOf(ShopperLocationRequest(35.90637, 128.618092), ShopperLocationRequest()), api.locations)
        // 위치를 보내는 요청이 위치 보내기를 다시 켜지는 않는다.
        assertEquals(0, starts)
    }

    @Test fun `출발하면 위치 보내기를 켠다`() = runTest {
        api.order = order(OrderStatus.DELIVERING)
        remote.depart(7).getOrThrow()

        assertEquals(1, starts)
    }

    @Test fun `앱을 다시 켜서 배송 중인 주문을 읽어도 위치 보내기를 켠다`() = runTest {
        api.order = order(OrderStatus.DELIVERING)
        remote.getOrder(7).getOrThrow()
        assertEquals(1, starts)

        api.orders = listOf(summary(6, OrderStatus.COMPLETED), summary(7, OrderStatus.DELIVERING))
        remote.getMyOrders().getOrThrow()
        assertEquals(2, starts)
    }

    @Test fun `배송 중이 아닌 주문에서는 켜지 않는다`() = runTest {
        for (status in OrderStatus.entries.filter { it != OrderStatus.DELIVERING }) {
            api.order = order(status)
            assertEquals(status, remote.getOrder(7).getOrThrow().status)
            assertEquals(status, remote.depart(7).getOrThrow().status)
            api.orders = listOf(summary(7, status))
            assertEquals(1, remote.getMyOrders().getOrThrow().size)
        }
        api.orders = emptyList()
        assertTrue(remote.getMyOrders().getOrThrow().isEmpty())

        assertEquals(0, starts)
    }

    @Test fun `주문을 못 읽으면 켜지 않는다`() = runTest {
        assertEquals(ApiErrorCode.NETWORK, (remote.getOrder(7).exceptionOrNull() as ApiException).code)
        assertEquals(ApiErrorCode.NETWORK, (remote.depart(7).exceptionOrNull() as ApiException).code)

        assertEquals(0, starts)
    }
}

/** 부르면 안 되는 API. 필요한 요청만 덮어써서 쓴다. */
private inline fun <reified T : Any> unused(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> error("부르지 않는 요청: ${method.name}") } as T
