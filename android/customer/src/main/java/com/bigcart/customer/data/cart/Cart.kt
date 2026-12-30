package com.bigcart.customer.data.cart

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import com.bigcart.core.datastore.TokenStore
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.CartRule
import com.bigcart.customer.data.repository.ServerCartRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** 회원 한 명이 담은 상품 하나. 서버 장바구니(/api/cart)를 기기 안에 옮겨 둔 것이라 오프라인에서도 보고 고칠 수 있다. */
@Entity(tableName = "cart_item", primaryKeys = ["memberId", "productId"])
data class CartItemEntity(
    val productId: Long,
    val memberId: Long,
    val name: String,
    /** 표시용 단가. 실제 결제 금액은 주문서에서 서버 quote 로 받는다. */
    val price: Int,
    /** 0 이면 지웠지만 서버에는 아직 반영하지 못한 상품이다. [CartDao.getDirty] 말고는 어디서도 보이지 않는다. */
    val quantity: Int,
    /** 상품 사진 주소(서버 imageUrl). 장바구니 썸네일 표시용, 없으면 아이콘. */
    val imageUrl: String? = null,
    /** 기기에서 바꾸고 서버에는 아직 반영하지 못했다. */
    val dirty: Boolean = false,
)

@Dao
interface CartDao {
    @Query("SELECT * FROM cart_item WHERE memberId = :memberId AND quantity > 0 ORDER BY name")
    fun observe(memberId: Long): Flow<List<CartItemEntity>>

    @Query("SELECT * FROM cart_item WHERE memberId = :memberId AND quantity > 0 ORDER BY name")
    suspend fun getAll(memberId: Long): List<CartItemEntity>

    @Query("SELECT * FROM cart_item WHERE memberId = :memberId AND productId = :productId AND quantity > 0")
    suspend fun find(memberId: Long, productId: Long): CartItemEntity?

    /** 담은 상품 가짓수. 지웠지만 아직 보내지 못한 행(수량 0)은 세지 않는다. */
    @Query("SELECT COUNT(*) FROM cart_item WHERE memberId = :memberId AND quantity > 0")
    suspend fun countKinds(memberId: Long): Int

    /** 서버에 보낼 행. 지운 상품(수량 0)도 나온다. */
    @Query("SELECT * FROM cart_item WHERE memberId = :memberId AND dirty = 1")
    suspend fun getDirty(memberId: Long): List<CartItemEntity>

    /** 이 상품의 아직 보내지 못한 행. 없거나 이미 보냈으면 null. */
    @Query("SELECT * FROM cart_item WHERE memberId = :memberId AND productId = :productId AND dirty = 1")
    suspend fun findDirty(memberId: Long, productId: Long): CartItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CartItemEntity)

    /** [quantity] 를 서버에 보냈다. 보내는 사이에 수량이 또 바뀌었으면 다음에 다시 보내도록 그대로 둔다. */
    @Query("UPDATE cart_item SET dirty = 0 WHERE memberId = :memberId AND productId = :productId AND quantity = :quantity")
    suspend fun markClean(memberId: Long, productId: Long, quantity: Int)

    /** 서버 목록으로 바꾸되 아직 보내지 못한 행은 그대로 둔다. 한 트랜잭션이라 화면에 빈 장바구니가 잠깐 비치지 않는다. */
    @Transaction
    suspend fun replaceClean(memberId: Long, items: List<CartItemEntity>) {
        deleteClean(memberId)
        insertMissing(items)
    }

    @Query("DELETE FROM cart_item WHERE memberId = :memberId AND dirty = 0")
    suspend fun deleteClean(memberId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(items: List<CartItemEntity>)

    /** 주문한 상품을 사본에서 뺀다. 아직 보내지 못한 변경이 있어도 함께 버린다(서버가 주문하면서 장바구니에서 뺐다). */
    @Query("DELETE FROM cart_item WHERE memberId = :memberId AND productId IN (:productIds)")
    suspend fun deleteProducts(memberId: Long, productIds: List<Long>)

    /** 회원 탈퇴: 그 회원의 사본을 아직 보내지 못한 것까지 모두 지운다. */
    @Query("DELETE FROM cart_item WHERE memberId = :memberId")
    suspend fun deleteAll(memberId: Long)
}

@Database(entities = [CartItemEntity::class], version = 3, exportSchema = false)
abstract class CustomerDatabase : RoomDatabase() {
    abstract fun cartDao(): CartDao

    companion object {
        /**
         * 버전 2 까지의 장바구니는 누구 것인지 적혀 있지 않아 옮기지 않고 버린다.
         * 그래서 1·2 → 3 마이그레이션을 두지 않고, 경로가 없을 때 테이블을 새로 만드는 설정에 맡긴다.
         */
        internal fun builder(context: Context): Builder<CustomerDatabase> =
            Room.databaseBuilder(context, CustomerDatabase::class.java, "bigcart_customer.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object CustomerDatabaseModule {
    @Provides
    @Singleton
    fun provideDb(@ApplicationContext context: Context): CustomerDatabase = CustomerDatabase.builder(context).build()

    @Provides
    fun provideCartDao(db: CustomerDatabase): CartDao = db.cartDao()
}

/** 장바구니가 가득 차 새 상품을 담지 못했을 때 화면에 보여 주는 안내. */
val CART_FULL_MESSAGE = "장바구니에는 상품을 ${CartRule.MAX_KINDS}가지까지 담을 수 있어요."

/**
 * 지금 로그인한 회원의 장바구니. 화면은 로컬만 읽고 쓰고, 서버와 맞추는 일은 [scope] 에서 뒤따라 한다.
 * 그래서 화면은 네트워크를 기다리지 않고, 화면을 나가도 동기화는 이어진다.
 *
 * 동기화는 회원이 정해질 때, 로컬이 바뀔 때, 장바구니 화면을 열 때([requestSync]), 주문을 보낸 뒤([placeOrder]) 한다.
 * 연결이 끊겨 못 보낸 것은 dirty 로 남아 다음 동기화 때 나간다. 스스로 다시 시도하지는 않는다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class CartRepository internal constructor(
    private val dao: CartDao,
    private val server: ServerCartRepository,
    private val memberId: StateFlow<Long?>,
    scope: CoroutineScope,
) {
    @Inject constructor(dao: CartDao, server: ServerCartRepository, tokenStore: TokenStore) :
        this(dao, server, tokenStore.memberId, CoroutineScope(SupervisorJob() + Dispatchers.IO))

    /** 로그인하지 않았으면 비어 있다. dirty 만 바뀐 것은 알리지 않는다(화면이 서버 견적을 다시 받지 않게). */
    val items: Flow<List<CartItemEntity>> = memberId
        .flatMapLatest { member -> if (member == null) flowOf(emptyList()) else dao.observe(member) }
        .map { rows -> rows.map { it.copy(dirty = false) } }
        .distinctUntilChanged()

    /**
     * 장바구니 화면에서 체크한 상품 ID(회원별). 주문서는 체크한 상품만 주문한다.
     * 앱이 켜져 있는 동안만 기억한다(Room 에 저장하지 않음). 처음에는 아무것도 체크하지 않는다(시안 "0/4").
     */
    private val checked = MutableStateFlow<Map<Long, Set<Long>>>(emptyMap())
    val selected: Flow<Set<Long>> = combine(memberId, checked) { member, all -> all[member].orEmpty() }

    /** 로컬을 읽고 고쳐 쓰는 일이 겹쳐 수량을 잃지 않게 한 번에 하나만 한다. 서버 목록을 덮는 일도 같은 줄에 세운다. */
    private val localWrite = Mutex()

    /**
     * 서버로 가는 장바구니 요청(못 보낸 변경 하나, 목록 받기)과 주문([placeOrder])을 한 번에 하나만 보낸다.
     * 주문이 서버에 닿은 뒤에 옛 변경이 도착하면 서버가 주문하면서 뺀 상품이 장바구니에 다시 들어간다.
     */
    private val serverCalls = Mutex()

    /** 밀린 요청은 하나로 합친다. 받는 쪽이 하나라 동기화는 한 번에 하나만 돈다. */
    private val syncRequests = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            // 회원이 바뀌면 앞 회원의 동기화를 멈추고 새 회원으로 다시 시작한다.
            memberId.collectLatest { member ->
                if (member == null) return@collectLatest
                sync(member)
                for (request in syncRequests) sync(member)
            }
        }
    }

    fun requestSync() {
        syncRequests.trySend(Unit)
    }

    fun toggleSelected(productId: Long) = updateChecked { if (productId in it) it - productId else it + productId }
    fun setSelected(ids: Set<Long>) = updateChecked { ids }

    private fun updateChecked(change: (Set<Long>) -> Set<Long>) {
        val member = memberId.value ?: return
        checked.update { it + (member to change(it[member].orEmpty())) }
    }

    /**
     * 주문할 상품: 체크한 상품. 체크가 하나도 없으면(장바구니 화면을 거치지 않은 경우) 전체.
     * 체크한 상품이 그사이 다른 기기에서 빠졌으면 빠진 채로 준다. 고르지 않은 상품으로 대신 채우지 않는다.
     */
    suspend fun getForOrder(): List<CartItemEntity> {
        val member = memberId.value ?: return emptyList()
        val ids = checked.value[member].orEmpty()
        val all = dao.getAll(member)
        return if (ids.isEmpty()) all else all.filter { it.productId in ids }
    }

    /**
     * [ordered]([getForOrder] 로 받은 상품)의 주문을 [send] 로 보내고, 성공하면 그 상품을 기기 사본에서 바로 뺀다.
     * 서버가 주문을 저장하면서 서버 장바구니에서도 빼므로 지우라고 따로 보내지 않는다. 그 상품의 아직 보내지 못한 변경도 버린다.
     * 주문하는 사이에 들어온 다른 상품은 남는다. 주문이 실패하면 장바구니는 그대로다.
     * 보내는 동안 장바구니 동기화는 서버에 닿지 않고 기다린다([serverCalls]).
     */
    suspend fun <T> placeOrder(ordered: List<CartItemEntity>, send: suspend () -> Result<T>): Result<T> {
        val result = serverCalls.withLock {
            val sent = send()
            // 주문이 저장됐으면 화면을 나가 취소돼도 사본은 끝까지 맞춘다.
            if (sent.isSuccess) withContext(NonCancellable) { localWrite.withLock { forgetOrdered(ordered) } }
            sent
        }
        // 서버 목록을 받아 맞춘다(다른 기기에서 바꾼 것, 서버가 뺀 것).
        requestSync()
        return result
    }

    private suspend fun forgetOrdered(ordered: List<CartItemEntity>) {
        ordered.groupBy({ it.memberId }, { it.productId }).forEach { (member, ids) ->
            dao.deleteProducts(member, ids)
            checked.update { it + (member to it[member].orEmpty() - ids.toSet()) }
        }
    }

    /** 체크한 상품을 지운다("선택 삭제"). */
    suspend fun removeSelected() = write { member ->
        checked.value[member].orEmpty().forEach { id -> changeQuantity(member, id) { 0 } }
    }

    /**
     * 담는다. 이미 담긴 상품이면 수량을 더한다.
     * @return 담지 못했으면 false: 이미 [CartRule.MAX_KINDS] 가지가 담겨 있는데 새 상품이다([CART_FULL_MESSAGE] 로 알린다).
     */
    suspend fun add(productId: Long, name: String, price: Int, quantity: Int = 1, imageUrl: String? = null): Boolean {
        var added = true
        write { member ->
            val existing = dao.find(member, productId)
            if (existing == null && dao.countKinds(member) >= CartRule.MAX_KINDS) {
                added = false
                return@write
            }
            save(CartItemEntity(productId, member, name, price, (existing?.quantity ?: 0) + quantity, imageUrl ?: existing?.imageUrl))
        }
        return added
    }

    /** 0 이하면 지운다. 담지 않은 상품이면 아무 일도 하지 않는다. */
    suspend fun setQuantity(productId: Long, quantity: Int) = write { member -> changeQuantity(member, productId) { quantity } }

    /** [quantity] 만큼 줄이고 0 이하면 지운다. */
    suspend fun decrease(productId: Long, quantity: Int) = write { member -> changeQuantity(member, productId) { it - quantity } }

    suspend fun remove(productId: Long) = setQuantity(productId, 0)

    /**
     * 회원 탈퇴: [member] 의 장바구니 사본을 아직 보내지 못한 것까지 이 기기에서 지운다(서버 쪽은 탈퇴하면서 서버가 지운다).
     * 세션을 지운 뒤에 부른다. 그래야 돌고 있던 동기화가 지운 사본을 서버 목록으로 다시 채우지 않는다([sync]).
     */
    suspend fun deleteLocalCopy(member: Long) = withContext(NonCancellable) {
        localWrite.withLock { dao.deleteAll(member) }
        checked.update { it - member }
    }

    /** 로컬에 쓰고 동기화를 부른다. 화면을 나가 취소돼도 시작한 쓰기는 끝까지 한다. 로그인하지 않았으면 아무 일도 하지 않는다. */
    private suspend fun write(block: suspend (memberId: Long) -> Unit) {
        val member = memberId.value ?: return
        withContext(NonCancellable) {
            localWrite.withLock { block(member) }
            requestSync()
        }
    }

    private suspend fun changeQuantity(member: Long, productId: Long, change: (Int) -> Int) {
        val existing = dao.find(member, productId) ?: return
        save(existing.copy(quantity = change(existing.quantity)))
    }

    private suspend fun save(item: CartItemEntity) {
        val quantity = item.quantity.coerceIn(0, CartRule.MAX_QUANTITY)
        dao.upsert(item.copy(quantity = quantity, dirty = true))
        if (quantity == 0) checked.update { it + (item.memberId to it[item.memberId].orEmpty() - item.productId) }
    }

    /**
     * 못 보낸 변경을 보낸 뒤 서버 목록을 받아 덮는다. 보내지 못하면 거기서 끝내고 나머지는 다음 동기화에 맡긴다.
     * 쇼퍼로 로그인했을 때는 서버가 FORBIDDEN 을 줘서 여기서 끝난다.
     */
    private suspend fun sync(member: Long) {
        // 지운 것부터 보낸다. 가득 찬 장바구니에서 하나를 빼고 새 상품을 담았을 때 서버가 새 상품을 CART_FULL 로 거절하지 않게 한다.
        for (item in dao.getDirty(member).sortedBy { it.quantity != 0 }) {
            val sent = serverCalls.withLock {
                // 차례를 기다리는 사이 주문이 끝나 이 상품이 빠졌거나 수량이 또 바뀌었으면 옛 값을 보내지 않는다.
                // 바뀐 값은 그 변경이 부른 다음 동기화가 보낸다.
                if (dao.findDirty(member, item.productId)?.quantity != item.quantity) return@withLock null
                if (item.quantity == 0) server.remove(member, item.productId) else server.setQuantity(member, item.productId, item.quantity)
            } ?: continue
            val refused = (sent.exceptionOrNull() as? ApiException)?.code in REFUSED
            if (sent.isFailure && !refused) return
            // 서버가 받지 않는 상품도 더 보내지 않는다. 바로 아래에서 받은 목록에 없으니 장바구니에서 빠진다.
            dao.markClean(member, item.productId, item.quantity)
        }
        serverCalls.withLock {
            val items = server.getCart(member).getOrElse { return }
            localWrite.withLock {
                // 목록을 받는 사이에 로그아웃·탈퇴했으면 덮지 않는다(탈퇴하며 지운 사본이 다시 생기지 않게).
                if (memberId.value != member) return
                dao.replaceClean(member, items.map { CartItemEntity(it.id, member, it.name, it.price, it.quantity, it.imageUrl) })
            }
        }
    }

    private companion object {
        /**
         * 다시 보내도 결과가 같은 거절. 나머지 실패(연결·서버 오류)는 다시 보낼 수 있다.
         * CART_FULL 은 다른 기기에서 먼저 가득 채운 경우다(이 기기는 [add] 가 미리 막는다).
         */
        val REFUSED = setOf(ApiErrorCode.NOT_FOUND, ApiErrorCode.INVALID_INPUT, ApiErrorCode.CART_FULL)
    }
}
