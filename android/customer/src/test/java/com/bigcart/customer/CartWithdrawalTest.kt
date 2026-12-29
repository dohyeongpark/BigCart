package com.bigcart.customer

import android.content.Context
import android.content.ContextWrapper
import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.dto.CartItemDto
import com.bigcart.customer.data.cart.CartDao
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CartRepository
import com.bigcart.customer.data.cart.CustomerDatabase
import com.bigcart.customer.data.repository.ServerCartRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private const val A = 1L
private const val B = 2L

/** 회원 탈퇴 뒤 이 기기에 그 회원의 장바구니 사본이 남지 않는지. */
@OptIn(ExperimentalCoroutinesApi::class)
class CartWithdrawalTest {
    @get:Rule val folder = TemporaryFolder()

    private val server = CartServer()

    private fun TestScope.device(dao: CartDao, loggedIn: Long? = A) =
        CartDevice(server, CoroutineScope(StandardTestDispatcher(testScheduler)), loggedIn, dao)

    private fun row(member: Long, product: Long, quantity: Int, dirty: Boolean = false) =
        CartItemEntity(product, member, "상품$product", 1_000, quantity, dirty = dirty)

    /** 그 회원의 행 전부(지운 표시만 남은 행과 못 보낸 행 포함). */
    private suspend fun CartDao.allRows(member: Long) = (getAll(member) + getDirty(member)).distinct().sortedBy { it.productId }

    @Test fun `SQL 은 그 회원의 사본을 못 보낸 것까지 지우고 다른 회원의 것은 그대로 둔다`() {
        val rows = listOf(row(A, 1, 2), row(A, 2, 3, dirty = true), row(A, 3, 0, dirty = true), row(B, 1, 5), row(B, 9, 1, dirty = true))
        val memory = MemoryCartDao(rows)
        val db = openDatabase(folder.root)
        try {
            runBlocking {
                val room = db.cartDao()
                rows.forEach { room.upsert(it) }
                for (dao in listOf(room, memory)) {
                    dao.deleteAll(A)
                    assertEquals(emptyList<CartItemEntity>(), dao.allRows(A))
                    assertEquals(listOf(row(B, 1, 5), row(B, 9, 1, dirty = true)), dao.allRows(B))
                }
            }
        } finally {
            db.close()
        }
    }

    @Test fun `탈퇴하면 담아 둔 것과 아직 못 보낸 것이 기기에서 지워지고 서버로 더 나가지 않는다`() = runTest {
        val dao = MemoryCartDao(listOf(row(B, 9, 1)))
        val phone = device(dao)
        phone.cart.add(1, "상품1", 1_000, 2); advanceUntilIdle()
        server.down = ApiErrorCode.NETWORK // 연결이 끊겨 다음 변경은 못 보낸 채로 남는다
        phone.cart.add(2, "상품2", 1_000); advanceUntilIdle()
        assertEquals(listOf(row(A, 2, 1, dirty = true)), dao.getDirty(A))
        server.down = null
        val sentBefore = server.requests.size

        // 저장소가 하는 순서: 세션을 지운 뒤(로그인한 회원 없음) 사본을 지운다.
        phone.member.value = null
        phone.cart.deleteLocalCopy(A)
        advanceUntilIdle()

        assertEquals(emptyList<CartItemEntity>(), dao.allRows(A))
        assertEquals(listOf(row(B, 9, 1)), dao.allRows(B))
        assertEquals("탈퇴한 뒤에는 그 회원의 요청을 보내지 않는다", sentBefore, server.requests.size)
    }

    @Test fun `탈퇴하는 순간 받아 오던 서버 목록이 지운 사본을 다시 채우지 않는다`() = runTest {
        val dao = MemoryCartDao(listOf(row(A, 1, 2)))
        val member = MutableStateFlow<Long?>(A)
        val arrived = CompletableDeferred<Unit>()
        // 응답이 이미 기기에 도착해 취소로 멈추지 못한 요청.
        val slow = object : ServerCartRepository {
            override suspend fun getCart(memberId: Long) = withContext(NonCancellable) {
                arrived.await()
                Result.success(listOf(CartItemDto(1, "상품1", "기타", 1_000, quantity = 2), CartItemDto(5, "상품5", "기타", 1_000, quantity = 1)))
            }
            override suspend fun setQuantity(memberId: Long, productId: Long, quantity: Int) = Result.success(Unit)
            override suspend fun remove(memberId: Long, productId: Long) = Result.success(Unit)
        }
        val cart = CartRepository(dao, slow, member, CoroutineScope(StandardTestDispatcher(testScheduler)))
        advanceUntilIdle() // 로그인하자마자 도는 동기화가 서버 목록을 기다린다

        member.value = null
        cart.deleteLocalCopy(A)
        arrived.complete(Unit)
        advanceUntilIdle()

        assertEquals(emptyList<CartItemEntity>(), dao.allRows(A))
    }
}

/** 앱과 같은 설정으로 [folder] 에 DB 를 연다([CartDaoTest] 와 같은 방법). */
private fun openDatabase(folder: File): CustomerDatabase {
    val context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getDatabasePath(name: String) = File(folder, name)
    }
    return CustomerDatabase.builder(context).setDriver(BundledSQLiteDriver())
        .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING).build()
}
