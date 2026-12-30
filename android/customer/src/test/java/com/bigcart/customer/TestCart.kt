package com.bigcart.customer

import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.CartItemDto
import com.bigcart.core.network.dto.CartRule
import com.bigcart.customer.data.cart.CartDao
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.fake.FakeServerCartRepository
import com.bigcart.customer.data.repository.ServerCartRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.yield

/** 화면·ViewModel 테스트용 장바구니. 회원 1 로 로그인했고 [items] 가 담겨 있다. 서버에는 닿지 않아 넣은 그대로 보인다. */
internal fun offlineCart(items: List<CartItemEntity> = emptyList()) =
    CartRepository(MemoryCartDao(items), FakeServerCartRepository(), MutableStateFlow(1L), CoroutineScope(Dispatchers.Unconfined))

/** 지금 화면에 보이는 장바구니: 상품 id → 수량. */
internal suspend fun CartRepository.quantities(): Map<Long, Int> = items.first().associate { it.productId to it.quantity }

/** 휴대폰 한 대. [member] 를 바꾸면 로그인·로그아웃이고, 로컬 장바구니는 계속 남는다. */
internal class CartDevice(server: CartServer, scope: CoroutineScope, loggedIn: Long?, dao: CartDao = MemoryCartDao()) {
    val member = MutableStateFlow(loggedIn)
    val cart = CartRepository(dao, server.connect(member), member, scope)
}

/** 서버 흉내: 회원별 장바구니를 기억하고 여러 휴대폰이 같이 쓴다. 규칙은 서버 CartServiceImpl 과 같다. */
internal class CartServer {
    /** 회원 id → (상품 id → 수량) */
    val carts = mutableMapOf<Long, Map<Long, Int>>()
    /** 서버에 닿은 요청. "GET 회원", "PUT 회원/상품=수량", "DELETE 회원/상품" */
    val requests = mutableListOf<String>()
    /** 모든 요청이 이 오류로 끝난다. null 이면 정상. */
    var down: ApiErrorCode? = null
    /** 서버는 처리했는데 응답만 잃어버린다. */
    var loseResponses = false
    /** 서버가 받지 않는 상품 id → 거절 코드. */
    val refused = mutableMapOf<Long, ApiErrorCode>()
    val shoppers = mutableSetOf<Long>()
    /** 요청이 서버까지, 응답이 휴대폰까지 가는 데 각각 걸리는 시간. */
    var latencyMs = 0L

    /**
     * 주문 저장(POST /api/orders). 서버 OrderServiceImpl 처럼 주문한 상품을 그 회원의 장바구니에서 뺀다.
     * 요청은 "ORDER 회원/상품,상품" 으로 남는다.
     */
    suspend fun order(memberId: Long, productIds: Collection<Long>): Result<Long> {
        if (latencyMs > 0) delay(latencyMs)
        down?.let { return Result.failure(ApiException(it)) }
        requests += "ORDER $memberId/${productIds.sorted().joinToString(",")}"
        carts[memberId] = carts[memberId].orEmpty() - productIds.toSet()
        if (latencyMs > 0) delay(latencyMs)
        return if (loseResponses) Result.failure(ApiException(ApiErrorCode.NETWORK)) else Result.success(1L)
    }

    /** [loggedIn] 휴대폰에서 부르는 서버. 앱의 AuthInterceptor 처럼, 지금 로그인한 회원의 요청이 아니면 보내지 않는다. */
    fun connect(loggedIn: StateFlow<Long?>): ServerCartRepository = object : ServerCartRepository {
        override suspend fun getCart(memberId: Long) = call(memberId, "GET $memberId") {
            Result.success(carts[memberId].orEmpty().map { (id, quantity) -> CartItemDto(id, "상품$id", "기타", 1_000, quantity = quantity) })
        }

        override suspend fun setQuantity(memberId: Long, productId: Long, quantity: Int) = call(memberId, "PUT $memberId/$productId=$quantity") {
            when {
                quantity !in 1..999 -> failure(ApiErrorCode.INVALID_INPUT)
                productId in refused -> failure(refused.getValue(productId))
                productId !in carts[memberId].orEmpty() && carts[memberId].orEmpty().size >= CartRule.MAX_KINDS -> failure(ApiErrorCode.CART_FULL)
                else -> Result.success(Unit).also { carts[memberId] = carts[memberId].orEmpty() + (productId to quantity) }
            }
        }

        override suspend fun remove(memberId: Long, productId: Long) = call(memberId, "DELETE $memberId/$productId") {
            carts[memberId] = carts[memberId].orEmpty() - productId
            Result.success(Unit)
        }

        private suspend fun <T> call(memberId: Long, request: String, handle: () -> Result<T>): Result<T> {
            if (loggedIn.value != memberId) return failure(ApiErrorCode.NETWORK)
            if (latencyMs > 0) delay(latencyMs)
            down?.let { return failure(it) }
            requests += request
            val response = if (memberId in shoppers) failure(ApiErrorCode.FORBIDDEN) else handle()
            if (latencyMs > 0) delay(latencyMs)
            return if (loseResponses) failure(ApiErrorCode.NETWORK) else response
        }

        private fun <T> failure(code: ApiErrorCode): Result<T> = Result.failure(ApiException(code))
    }
}

/** 메모리 DAO. SQL 과 같게 움직이는지는 [CartDaoTest] 가 진짜 Room 과 나란히 확인한다. */
internal class MemoryCartDao(initial: List<CartItemEntity> = emptyList()) : CartDao {
    private val rows = MutableStateFlow(initial.associateBy { it.memberId to it.productId })

    private fun Map<Pair<Long, Long>, CartItemEntity>.visible(memberId: Long) =
        values.filter { it.memberId == memberId && it.quantity > 0 }.sortedBy { it.name }

    override fun observe(memberId: Long): Flow<List<CartItemEntity>> = rows.map { it.visible(memberId) }
    override suspend fun getAll(memberId: Long) = rows.value.visible(memberId)
    /** 읽은 뒤 한 번 쉰다. Room 처럼 읽기와 쓰기 사이에 다른 코루틴이 끼어들 수 있게. */
    override suspend fun find(memberId: Long, productId: Long) =
        rows.value[memberId to productId]?.takeIf { it.quantity > 0 }.also { yield() }
    override suspend fun countKinds(memberId: Long) = rows.value.visible(memberId).size
    override suspend fun getDirty(memberId: Long) = rows.value.values.filter { it.memberId == memberId && it.dirty }
    override suspend fun findDirty(memberId: Long, productId: Long) = rows.value[memberId to productId]?.takeIf { it.dirty }
    override suspend fun deleteProducts(memberId: Long, productIds: List<Long>) {
        rows.value = rows.value.filterKeys { (member, product) -> member != memberId || product !in productIds }
    }
    override suspend fun upsert(item: CartItemEntity) { rows.value += (item.memberId to item.productId) to item }
    override suspend fun markClean(memberId: Long, productId: Long, quantity: Int) {
        val row = rows.value[memberId to productId] ?: return
        if (row.quantity == quantity) upsert(row.copy(dirty = false))
    }
    override suspend fun deleteClean(memberId: Long) { rows.value = rows.value.filterValues { it.memberId != memberId || it.dirty } }
    override suspend fun insertMissing(items: List<CartItemEntity>) { rows.value = items.associateBy { it.memberId to it.productId } + rows.value }
    override suspend fun deleteAll(memberId: Long) { rows.value = rows.value.filterValues { it.memberId != memberId } }
}
