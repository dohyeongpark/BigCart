package com.bigcart.customer

import com.bigcart.core.network.ApiErrorCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val A = 1L
private const val B = 2L
private val EMPTY = emptyMap<Long, Int>()

/** 회원별 장바구니가 서버와 맞춰지는지 [com.bigcart.customer.data.cart.CartRepository] 의 공개 동작으로 확인한다. */
@OptIn(ExperimentalCoroutinesApi::class)
class CartSyncTest {
    private val server = CartServer()

    private fun TestScope.device(loggedIn: Long? = A, dao: MemoryCartDao = MemoryCartDao(), to: CartServer = server) =
        CartDevice(to, CoroutineScope(StandardTestDispatcher(testScheduler)), loggedIn, dao)

    /** [block] 동안 화면에 알려진 장바구니를 순서대로 모은다. 첫 값은 시작할 때 보이던 것. */
    private suspend fun TestScope.shownDuring(phone: CartDevice, block: suspend () -> Unit): List<Map<Long, Int>> {
        val shown = mutableListOf<Map<Long, Int>>()
        val screen = launch(start = CoroutineStart.UNDISPATCHED) {
            phone.cart.items.collect { list -> shown += list.associate { it.productId to it.quantity } }
        }
        block()
        screen.cancel()
        return shown
    }

    private suspend fun CartDevice.add(productId: Long, quantity: Int = 1) = cart.add(productId, "상품$productId", 1_000, quantity)

    // ---------- 회원 구분 ----------

    @Test fun `로그인한 회원의 장바구니만 보이고 다시 로그인하면 그대로 있다`() = runTest {
        val phone = device(A)
        phone.add(1, 2); advanceUntilIdle()

        phone.member.value = B
        assertEquals(EMPTY, phone.cart.quantities())
        phone.add(1); phone.add(2, 5); advanceUntilIdle()
        assertEquals(mapOf(1L to 1, 2L to 5), phone.cart.quantities())

        phone.member.value = A
        assertEquals(mapOf(1L to 2), phone.cart.quantities())
        advanceUntilIdle()
        assertEquals(mapOf(1L to 2), phone.cart.quantities())
        assertEquals(mapOf(A to mapOf(1L to 2), B to mapOf(1L to 1, 2L to 5)), server.carts)
    }

    @Test fun `못 보낸 변경은 다음에 로그인한 회원에게 가지 않고 본인이 다시 로그인하면 서버로 간다`() = runTest {
        server.carts[B] = mapOf(9L to 1)
        server.down = ApiErrorCode.NETWORK
        val phone = device(A)
        phone.add(1); advanceUntilIdle()
        server.down = null

        phone.member.value = B; advanceUntilIdle()
        assertEquals(mapOf(9L to 1), phone.cart.quantities())
        assertEquals(mapOf(B to mapOf(9L to 1)), server.carts)

        phone.member.value = A; advanceUntilIdle()
        assertEquals(mapOf(A to mapOf(1L to 1), B to mapOf(9L to 1)), server.carts)
    }

    @Test fun `주고받는 도중 어느 순간에 로그인이 바뀌어도 장바구니가 섞이지 않는다`() {
        for (switchAt in 0L..80L) runTest {
            val at = "$switchAt ms 에 바꿈"
            val server = CartServer().apply { latencyMs = 5; carts[A] = mapOf(10L to 1); carts[B] = mapOf(20L to 2) }
            val phone = device(A, to = server)
            phone.add(11); phone.add(12)
            val leavingScreen = launch(start = CoroutineStart.UNDISPATCHED) { phone.add(13) }
            advanceTimeBy(switchAt)

            phone.member.value = B; advanceUntilIdle()
            assertTrue(leavingScreen.isCompleted)
            assertEquals(at, mapOf(20L to 2), phone.cart.quantities())
            assertEquals(at, mapOf(20L to 2), server.carts[B])

            phone.member.value = A; advanceUntilIdle()
            val mine = mapOf(10L to 1, 11L to 1, 12L to 1, 13L to 1)
            assertEquals(at, mine, phone.cart.quantities())
            assertEquals(at, mapOf(A to mine, B to mapOf(20L to 2)), server.carts)
        }
    }

    @Test fun `체크한 상품은 다른 회원에게 보이지 않고 그 회원의 주문과 선택 삭제에도 쓰이지 않는다`() = runTest {
        server.carts[A] = mapOf(1L to 1, 2L to 1)
        server.carts[B] = mapOf(1L to 1, 3L to 1)
        val phone = device(A); advanceUntilIdle()
        phone.cart.setSelected(setOf(1L))

        phone.member.value = B; advanceUntilIdle()
        assertEquals(emptySet<Long>(), phone.cart.selected.first())
        assertEquals(setOf(1L, 3L), phone.cart.getForOrder().map { it.productId }.toSet())
        phone.cart.removeSelected()
        assertEquals(mapOf(1L to 1, 3L to 1), phone.cart.quantities())
        phone.cart.toggleSelected(3)

        phone.member.value = A; advanceUntilIdle()
        assertEquals(setOf(1L), phone.cart.selected.first())
    }

    @Test fun `로그인하지 않으면 비어 있고 담아도 아무 데도 남지 않는다`() = runTest {
        val phone = device(loggedIn = null)
        phone.add(1); phone.cart.setSelected(setOf(1L)); phone.cart.requestSync(); advanceUntilIdle()
        assertEquals(EMPTY, phone.cart.quantities())
        assertTrue(phone.cart.getForOrder().isEmpty())
        assertTrue(server.requests.isEmpty())

        phone.member.value = A; advanceUntilIdle()
        assertEquals(EMPTY, phone.cart.quantities())
        assertEquals(emptySet<Long>(), phone.cart.selected.first())
    }

    @Test fun `쇼퍼로 로그인하면 한 번 거절당하고 더 부르지 않는다`() = runTest {
        server.shoppers += 3
        val phone = device(loggedIn = 3)
        advanceTimeBy(3_600_000); advanceUntilIdle()
        assertEquals(listOf("GET 3"), server.requests)
        assertEquals(EMPTY, phone.cart.quantities())
    }

    // ---------- 다른 기기·오프라인 ----------

    @Test fun `같은 회원은 다른 휴대폰에서도 같은 장바구니를 본다`() = runTest {
        val phone = device(A)
        phone.add(1, 3); advanceUntilIdle()
        val tablet = device(A); advanceUntilIdle()
        assertEquals(mapOf(1L to 3), tablet.cart.quantities())

        tablet.cart.setQuantity(1, 1); tablet.add(2); advanceUntilIdle()
        phone.cart.requestSync(); advanceUntilIdle() // 장바구니 화면을 연다
        assertEquals(mapOf(1L to 1, 2L to 1), phone.cart.quantities())
    }

    @Test fun `연결이 안 되거나 서버가 고장 나도 담고 고치고 지울 수 있고 다시 연결되면 그대로 서버에 간다`() {
        for (failure in listOf(ApiErrorCode.NETWORK, ApiErrorCode.INTERNAL_ERROR)) runTest {
            val server = CartServer().apply { carts[A] = mapOf(1L to 1, 2L to 1, 3L to 1) }
            val phone = device(A, to = server); advanceUntilIdle()
            server.down = failure
            phone.cart.setQuantity(1, 5); phone.cart.remove(2); phone.add(4); phone.add(5); phone.cart.remove(5)
            advanceUntilIdle()
            val mine = mapOf(1L to 5, 3L to 1, 4L to 1)
            assertEquals(mine, phone.cart.quantities())
            assertEquals(mapOf(1L to 1, 2L to 1, 3L to 1), server.carts[A])

            server.down = null
            phone.cart.requestSync(); advanceUntilIdle()
            assertEquals(mine, server.carts[A])
            assertEquals(mine, phone.cart.quantities())
        }
    }

    @Test fun `못 보내고 앱이 꺼졌으면 다시 켤 때 보낸다`() = runTest {
        server.down = ApiErrorCode.NETWORK
        val dao = MemoryCartDao()
        device(A, dao).add(1, 2); advanceUntilIdle()
        server.down = null
        val restarted = device(A, dao); advanceUntilIdle()
        assertEquals(mapOf(1L to 2), server.carts[A])
        assertEquals(mapOf(1L to 2), restarted.cart.quantities())
    }

    @Test fun `서버는 처리했는데 응답만 못 받았으면 다시 보내도 수량이 늘지 않는다`() = runTest {
        val phone = device(A); advanceUntilIdle()
        server.loseResponses = true
        phone.add(1, 2); advanceUntilIdle()
        assertEquals(mapOf(1L to 2), server.carts[A])
        server.loseResponses = false
        phone.cart.requestSync(); advanceUntilIdle()
        assertEquals(mapOf(1L to 2), server.carts[A])
        assertEquals(mapOf(1L to 2), phone.cart.quantities())
    }

    // ---------- 동시에 일어나는 일 ----------

    @Test fun `주고받는 도중 어느 순간에 고쳐도 마지막에 고친 값이 화면과 서버에 남는다`() {
        for (editAt in 0L..80L) runTest {
            val at = "$editAt ms 에 고침"
            val server = CartServer().apply { latencyMs = 5; carts[A] = mapOf(1L to 1, 2L to 2, 3L to 3) }
            val phone = device(A, to = server); advanceUntilIdle()
            phone.cart.setQuantity(1, 10); phone.cart.setQuantity(2, 20)
            advanceTimeBy(editAt)

            phone.cart.setQuantity(1, 11); phone.cart.remove(2); phone.add(4)
            val mine = mapOf(1L to 11, 3L to 3, 4L to 1)
            val shown = shownDuring(phone) { advanceUntilIdle() }
            assertEquals(at, mine, phone.cart.quantities())
            assertEquals(at, mine, server.carts[A])
            assertEquals(at, listOf(mine), shown) // 옛 수량이 잠깐이라도 되살아나지 않는다
        }
    }

    @Test fun `처음 받아 오는 도중에 담아도 서버에 있던 것과 새로 담은 것이 모두 남는다`() {
        for (addAt in 0L..40L) runTest {
            val server = CartServer().apply { latencyMs = 5; carts[A] = mapOf(1L to 1, 2L to 2) }
            val phone = device(A, to = server)
            advanceTimeBy(addAt)
            phone.add(3); advanceUntilIdle()
            val all = mapOf(1L to 1, 2L to 2, 3L to 1)
            assertEquals("$addAt ms 에 담음", all, phone.cart.quantities())
            assertEquals("$addAt ms 에 담음", all, server.carts[A])
        }
    }

    @Test fun `빠르게 두 번 담으면 두 개가 된다`() = runTest {
        val phone = device(A)
        launch { phone.add(1) }
        launch { phone.add(1) }
        advanceUntilIdle()
        assertEquals(mapOf(1L to 2), phone.cart.quantities())
        assertEquals(mapOf(1L to 2), server.carts[A])
    }

    @Test fun `담는 도중 화면을 나가도 저장되고 서버까지 간다`() = runTest {
        val phone = device(A); advanceUntilIdle()
        val screen = launch(start = CoroutineStart.UNDISPATCHED) { phone.add(1) }
        screen.cancel(); advanceUntilIdle()
        assertEquals(mapOf(1L to 1), phone.cart.quantities())
        assertEquals(mapOf(1L to 1), server.carts[A])
    }

    /** 화면은 목록이 바뀔 때마다 서버 견적을 다시 받는다. */
    @Test fun `서버와 맞춰도 내용이 같으면 화면에 다시 알리지 않는다`() = runTest {
        server.carts[A] = mapOf(1L to 1)
        val phone = device(A); advanceUntilIdle()
        val shown = shownDuring(phone) {
            phone.cart.requestSync(); advanceUntilIdle()
            phone.add(2); advanceUntilIdle()
        }
        assertEquals(listOf(mapOf(1L to 1), mapOf(1L to 1, 2L to 1)), shown)
    }

    // ---------- 서버 규칙 ----------

    @Test fun `서버가 받지 않는 상품은 장바구니에서 빠지고 다시 보내지 않는다`() {
        for (reason in listOf(ApiErrorCode.NOT_FOUND, ApiErrorCode.INVALID_INPUT)) runTest {
            val server = CartServer().apply { refused[9] = reason }
            val phone = device(A, to = server)
            phone.add(9); phone.add(1); advanceUntilIdle()
            assertEquals(mapOf(1L to 1), phone.cart.quantities())
            assertEquals(mapOf(1L to 1), server.carts[A])
            server.requests.clear()
            phone.cart.requestSync(); advanceUntilIdle()
            assertEquals(listOf("GET $A"), server.requests)
        }
    }

    @Test fun `수량은 999 를 넘지 않는다`() = runTest {
        val phone = device(A)
        phone.add(1, 998); phone.add(1, 5)
        phone.add(2); phone.cart.setQuantity(2, 5_000)
        assertEquals(mapOf(1L to 999, 2L to 999), phone.cart.quantities())
        advanceUntilIdle()
        assertEquals(mapOf(1L to 999, 2L to 999), server.carts[A])
    }

    // ---------- 주문 ----------

    @Test fun `주문하는 사이 들어온 상품은 남고 주문한 상품만 서버에서도 빠진다`() = runTest {
        server.carts[A] = mapOf(1L to 1, 2L to 1)
        val phone = device(A); advanceUntilIdle()
        val ordered = phone.cart.getForOrder()
        server.carts[A] = server.carts.getValue(A) + (3L to 1)
        phone.cart.requestSync(); advanceUntilIdle()

        phone.cart.removeOrdered(ordered); advanceUntilIdle()
        assertEquals(mapOf(3L to 1), phone.cart.quantities())
        assertEquals(mapOf(3L to 1), server.carts[A])
    }

    @Test fun `체크한 상품이 다른 기기에서 빠지면 고르지 않은 상품으로 대신 채우지 않는다`() = runTest {
        server.carts[A] = mapOf(1L to 1, 2L to 1)
        val phone = device(A); advanceUntilIdle()
        phone.cart.setSelected(setOf(1L))
        server.carts[A] = mapOf(2L to 1)
        phone.cart.requestSync(); advanceUntilIdle()
        assertTrue(phone.cart.getForOrder().isEmpty())
    }
}
