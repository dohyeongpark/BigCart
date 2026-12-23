package com.bigcart.customer

import com.bigcart.core.designsystem.UiState
import com.bigcart.core.network.dto.PageResponse
import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.core.network.dto.ProductDto
import com.bigcart.core.network.dto.StoreDto
import com.bigcart.customer.data.StoreSelection
import com.bigcart.customer.data.location.AddressLocator
import com.bigcart.customer.data.location.LatLng
import com.bigcart.customer.data.location.distanceMeters
import com.bigcart.customer.data.location.formatDistance
import com.bigcart.customer.data.location.matchStores
import com.bigcart.customer.data.location.nearestStores
import com.bigcart.customer.data.repository.ProductRepository
import com.bigcart.customer.ui.store.StoreSelectViewModel
import com.bigcart.customer.ui.store.StaticMap
import com.bigcart.customer.ui.store.projectToUnit
import com.bigcart.customer.ui.store.staticMapFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 매장 선택 화면: 이름·동·구 검색, 거리 계산, 가까운 순 최대 5개. */
@OptIn(ExperimentalCoroutinesApi::class)
class StoreSelectTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    // 서버 GET /api/stores 값(2026-12-20)
    private val daegu = StoreDto(1, "코스트코 대구점", "대구광역시 북구 검단로 97 (산격동 1817)", 35.90637, 128.618092)
    private val innovation = StoreDto(2, "코스트코 대구혁신도시점", "대구광역시 동구 첨단로 10 (신서동 1187)", 35.877005, 128.730747)
    private val stores = listOf(daegu, innovation)
    private val nearInnovation = LatLng(35.8700, 128.7300)

    private fun found(query: String) = matchStores(stores, query).map { it.id }

    @Test fun `매장 이름과 동과 구로 찾는다`() {
        assertEquals(listOf(2L), found("혁신도시"))
        assertEquals(listOf(1L), found("산격동"))
        assertEquals(listOf(2L), found("동구"))
        assertEquals(listOf(1L), found("대구 북구"))
        assertEquals(listOf(1L), found("대구시 북구"))
        assertEquals(listOf(1L), found("코스트코대구점"))
        assertEquals(listOf(1L, 2L), found("  "))
        assertEquals(emptyList<Long>(), found("수성구"))
    }

    @Test fun `내 위치에서 가까운 순으로 최대 다섯 개만 보인다`() {
        assertEquals(listOf(2L, 1L), nearestStores(stores, nearInnovation).map { it.store.id })
        val many = (1L..8L).map { StoreDto(it, "매장$it", "주소", 35.0 + it * 0.1, 128.0) }
        assertEquals(listOf(8L, 7L, 6L, 5L, 4L), nearestStores(many, LatLng(36.0, 128.0)).map { it.store.id })
    }

    @Test fun `위치를 모르면 서버 순서로 두고 거리는 비운다`() {
        val r = nearestStores(stores, null)
        assertEquals(listOf(1L, 2L), r.map { it.store.id })
        assertNull(r.first().distanceM)
    }

    @Test fun `거리를 계산해 km 로 보여 준다`() {
        // 위도 1도는 지구 둘레(반지름 6371km)의 360분의 1인 약 111.195km
        assertEquals(111_195.0, distanceMeters(LatLng(35.0, 128.0), LatLng(36.0, 128.0)), 1.0)
        assertEquals("850m", formatDistance(850.0))
        assertEquals("1.2km", formatDistance(1_234.0))
    }

    @Test fun `약도는 북쪽이 위 동쪽이 오른쪽이다`() {
        val (a, b) = projectToUnit(listOf(LatLng(35.9, 128.6), LatLng(35.8, 128.7)))
        assertTrue(a.second < b.second && a.first < b.first)
        assertEquals(0.5f to 0.5f, projectToUnit(listOf(nearInnovation)).single())
    }

    @Test fun `지도 위 표식 자리가 카카오가 찍은 마커 자리와 같다`() {
        // 2026-12-22 카카오 정적 지도(lv 8)에 두 매장을 마커로 찍어 잰 간격: 가로 319dp, 세로 96dp
        val map = StaticMap(LatLng(35.892, 128.674), 8, 360, 240)
        val (ax, ay) = map.offsetOf(LatLng(daegu.latitude, daegu.longitude))
        val (bx, by) = map.offsetOf(LatLng(innovation.latitude, innovation.longitude))
        assertEquals(319f, bx - ax, 1.5f)
        assertEquals(96f, by - ay, 1.5f)
    }

    @Test fun `지도는 모든 표식이 여백 안에 들어오는 가장 자세한 단계를 고른다`() {
        val points = listOf(LatLng(daegu.latitude, daegu.longitude), LatLng(innovation.latitude, innovation.longitude), nearInnovation)
        fun fits(map: StaticMap) = points.all { p -> map.offsetOf(p).let { (x, y) -> x in -124f..124f && y in -60f..60f } }
        val map = staticMapFor(points, 360, 240, 56, 60)!!
        assertTrue(fits(map))
        assertTrue(!fits(map.copy(level = map.level - 1)))
        assertTrue(map.url, map.url.contains("center=128.674,35.888&size=360x240&lv=${map.level}"))
    }

    @Test fun `두 손가락 사이에 있던 곳은 확대해도 손가락을 따라간다`() {
        val map = StaticMap(LatLng(35.892, 128.674), 8, 360, 240)
        val store = LatLng(daegu.latitude, daegu.longitude)
        val (x, y) = map.offsetOf(store)
        val moved = map.camera.moved(zoom = 1.7f, panX = 10f, panY = -5f, focusX = x, focusY = y)
        assertEquals(x + 10f, moved.offsetOf(store).first, 0.01f)
        assertEquals(y - 5f, moved.offsetOf(store).second, 0.01f)
        assertEquals(1.7f, moved.scaleOf(map.camera), 0.001f)
    }

    @Test fun `손을 떼면 벌린 방향의 다음 단계 지도를 받고 보던 곳은 그대로다`() {
        val map = StaticMap(LatLng(35.892, 128.674), 8, 360, 240)
        fun settledLevel(zoom: Float) = map.camera.moved(zoom).settled(8, 0f, 0f, 360, 240).level
        assertEquals(8, settledLevel(1.05f))
        assertEquals(7, settledLevel(1.3f))
        assertEquals(6, settledLevel(4f))
        assertEquals(9, settledLevel(0.8f))
        assertEquals(1, settledLevel(100_000f))
        assertEquals(14, settledLevel(0.00001f))
        val store = LatLng(daegu.latitude, daegu.longitude)
        val (x, y) = map.offsetOf(store)
        val next = map.camera.moved(1.3f, focusX = x, focusY = y).settled(8, x, y, 360, 240)
        assertEquals(x, next.offsetOf(store).first, 0.1f)
        assertEquals(y, next.offsetOf(store).second, 0.1f)
    }

    @Test fun `받아 올 지도의 가운데 좌표가 보던 시점과 같고 국내를 벗어나지 않는다`() {
        val camera = StaticMap(LatLng(33.25, 126.56), 1, 360, 240).camera
        assertEquals(LatLng(33.25, 126.56), camera.toMap(1, 360, 240).center)
        val far = camera.copy(level = 14.0).moved(panX = 100_000f, panY = -100_000f).toMap(14, 360, 240).center
        assertTrue("$far", far.latitude > 32 && far.longitude > 123)
    }

    @Test fun `국내가 아닌 위치가 섞이면 지도 대신 약도를 쓴다`() {
        assertNull(staticMapFor(listOf(nearInnovation, LatLng(37.42, -122.08)), 360, 240, 56, 60))
        assertNull(staticMapFor(emptyList(), 360, 240, 56, 60))
    }

    private class Products(var result: Result<List<StoreDto>>) : ProductRepository {
        override suspend fun getStores() = result
        override suspend fun getProducts(storeId: Long, category: String?, keyword: String?, page: Int): Result<PageResponse<ProductDto>> = error("안 씀")
        override suspend fun getProduct(productId: Long): Result<ProductDetailDto> = error("안 씀")
    }

    @Test fun `주소에 없는 동네를 검색하면 그 동네에서 가까운 매장을 보여 준다`() = runTest(dispatcher) {
        val asked = mutableListOf<String>()
        val vm = StoreSelectViewModel(Products(Result.success(stores)), StoreSelection(), AddressLocator { asked += it; nearInnovation })
        advanceUntilIdle()
        vm.onQuery("안")
        vm.onQuery("안심")
        vm.onQuery("안심동")
        assertTrue(vm.state.value.searching)
        advanceUntilIdle()
        assertEquals(listOf("안심동"), asked)
        assertEquals(listOf(2L, 1L), vm.state.value.results.map { it.store.id })
        vm.onQuery("산격동")
        advanceUntilIdle()
        assertNull(vm.state.value.place)
        assertEquals(listOf(1L), vm.state.value.results.map { it.store.id })
        assertEquals(1, asked.size)
    }

    @Test fun `동네도 못 찾으면 결과가 없다`() = runTest(dispatcher) {
        val vm = StoreSelectViewModel(Products(Result.success(stores)), StoreSelection(), AddressLocator { null })
        advanceUntilIdle()
        vm.onQuery("ㅁㄴㅇㄹ")
        advanceUntilIdle()
        assertTrue(vm.state.value.results.isEmpty() && !vm.state.value.searching)
    }

    @Test fun `목록을 못 불러오면 오류를 보이고 다시 열면 또 불러온다`() = runTest(dispatcher) {
        val repo = Products(Result.failure(RuntimeException("끊김")))
        val vm = StoreSelectViewModel(repo, StoreSelection().apply { select(2) }, AddressLocator { null })
        advanceUntilIdle()
        assertTrue(vm.state.value.stores is UiState.Error)
        repo.result = Result.success(stores)
        vm.open()
        advanceUntilIdle()
        assertEquals(2, vm.state.value.results.size)
        assertEquals(2L, vm.state.value.selectedId)
    }
}
