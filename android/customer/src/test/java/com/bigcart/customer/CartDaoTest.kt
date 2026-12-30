package com.bigcart.customer

import android.content.Context
import android.content.ContextWrapper
import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.bigcart.customer.data.cart.CartDao
import com.bigcart.customer.data.cart.CartItemEntity
import com.bigcart.customer.data.cart.CustomerDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File

private const val A = 1L
private const val B = 2L

/** 장바구니 SQL. 같은 검사를 진짜 Room(SQLite)과 테스트용 [MemoryCartDao] 에 돌려, 다른 테스트가 쓰는 메모리 DAO 가 SQL 과 어긋나지 않게 한다. */
@RunWith(Parameterized::class)
class CartDaoTest(private val name: String) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}") fun implementations() = listOf("Room", "MemoryCartDao")
    }

    @get:Rule val folder = TemporaryFolder()

    private fun test(vararg rows: CartItemEntity, block: suspend (CartDao) -> Unit) = runBlocking {
        if (name == "MemoryCartDao") {
            block(MemoryCartDao(rows.toList()))
        } else {
            val db = openCustomerDatabase(folder.root)
            try {
                val dao = db.cartDao()
                rows.forEach { dao.upsert(it) }
                block(dao)
            } finally {
                db.close()
            }
        }
    }

    private fun row(member: Long, product: Long, quantity: Int, dirty: Boolean = false, name: String = "상품$product") =
        CartItemEntity(product, member, name, 1_000, quantity, dirty = dirty)

    @Test fun `같은 상품을 담아도 회원마다 따로 읽힌다`() = test(row(A, 7, 1), row(B, 7, 5), row(B, 8, 2)) { dao ->
        assertEquals(listOf(row(A, 7, 1)), dao.observe(A).first())
        assertEquals(listOf(row(A, 7, 1)), dao.getAll(A))
        assertEquals(5, dao.find(B, 7)?.quantity)
        assertNull(dao.find(A, 8))
    }

    @Test fun `이름순으로 나온다`() = test(row(A, 1, 1, name = "우유"), row(A, 2, 1, name = "계란")) { dao ->
        assertEquals(listOf("계란", "우유"), dao.observe(A).first().map { it.name })
        assertEquals(listOf("계란", "우유"), dao.getAll(A).map { it.name })
    }

    @Test fun `지웠지만 못 보낸 상품은 보낼 목록에만 나온다`() = test(row(A, 7, 0, dirty = true), row(B, 7, 3, dirty = true)) { dao ->
        assertEquals(emptyList<CartItemEntity>(), dao.observe(A).first())
        assertEquals(emptyList<CartItemEntity>(), dao.getAll(A))
        assertNull(dao.find(A, 7))
        assertEquals(listOf(row(A, 7, 0, dirty = true)), dao.getDirty(A))
    }

    @Test fun `보낸 수량 그대로일 때만 보냄 표시가 되고 다른 회원의 같은 상품은 그대로다`() =
        test(row(A, 7, 2, dirty = true), row(A, 8, 2, dirty = true), row(B, 7, 2, dirty = true)) { dao ->
            dao.markClean(A, 7, 2)
            dao.markClean(A, 8, 1)
            assertEquals(listOf(8L), dao.getDirty(A).map { it.productId })
            assertEquals(listOf(7L), dao.getDirty(B).map { it.productId })
        }

    @Test fun `가짓수는 지운 상품과 다른 회원의 상품을 세지 않는다`() =
        test(row(A, 1, 1), row(A, 2, 3, dirty = true), row(A, 3, 0, dirty = true), row(B, 4, 1)) { dao ->
            assertEquals(2, dao.countKinds(A))
            assertEquals(1, dao.countKinds(B))
            assertEquals(0, dao.countKinds(3))
        }

    @Test fun `못 보낸 행만 하나씩 찾는다`() = test(row(A, 1, 1), row(A, 2, 3, dirty = true), row(A, 3, 0, dirty = true), row(B, 1, 1, dirty = true)) { dao ->
        assertNull(dao.findDirty(A, 1))
        assertEquals(3, dao.findDirty(A, 2)?.quantity)
        assertEquals(0, dao.findDirty(A, 3)?.quantity)
        assertNull(dao.findDirty(A, 9))
    }

    @Test fun `주문한 상품은 못 보낸 변경까지 지워지고 다른 상품과 다른 회원의 행은 남는다`() =
        test(row(A, 1, 1), row(A, 2, 3, dirty = true), row(A, 3, 0, dirty = true), row(A, 4, 1), row(B, 1, 9)) { dao ->
            dao.deleteProducts(A, listOf(1, 2, 3, 99))
            assertEquals(listOf(row(A, 4, 1)), dao.getAll(A))
            assertEquals(emptyList<CartItemEntity>(), dao.getDirty(A))
            assertEquals(listOf(row(B, 1, 9)), dao.getAll(B))
        }

    @Test fun `서버 목록을 덮어도 못 보낸 변경과 다른 회원의 행은 남는다`() =
        test(row(A, 1, 1), row(A, 2, 2, dirty = true), row(A, 3, 0, dirty = true), row(B, 1, 9)) { dao ->
            dao.replaceClean(A, listOf(row(A, 2, 5), row(A, 3, 5), row(A, 4, 5)))
            assertEquals(mapOf(2L to 2, 4L to 5), dao.getAll(A).associate { it.productId to it.quantity })
            assertEquals(setOf(2L, 3L), dao.getDirty(A).map { it.productId }.toSet())
            assertEquals(listOf(row(B, 1, 9)), dao.getAll(B))
        }
}

/** 진짜 Room 에서만 확인할 수 있는 것: 앱을 업데이트한 폰의 옛 DB, 여러 스레드에서 읽고 쓸 때의 화면. */
class CustomerDatabaseTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun `서버 목록을 덮는 동안 화면에 빈 장바구니가 비치지 않는다`() = runBlocking {
        val db = openCustomerDatabase(folder.root)
        try {
            val dao = db.cartDao()
            fun list(quantity: Int) = (1L..3L).map { CartItemEntity(it, A, "상품$it", 1_000, quantity) }
            dao.replaceClean(A, list(1))
            val sizes = mutableListOf<Int>()
            val screen = launch(Dispatchers.Default) { dao.observe(A).collect { sizes += it.size } }
            repeat(300) { dao.replaceClean(A, list(it + 2)) }
            screen.cancelAndJoin()
            assertTrue(sizes.isNotEmpty())
            assertEquals(setOf(3), sizes.toSet())
        } finally {
            db.close()
        }
    }

    // 주인을 알 수 없는 옛 장바구니는 버리고, 업데이트한 앱에서 새로 담을 수 있어야 한다.
    @Test fun `버전 1 에서 올리면 옛 장바구니는 사라지고 새로 담을 수 있다`() = upgradesFrom(1, imageUrl = "")
    @Test fun `버전 2 에서 올리면 옛 장바구니는 사라지고 새로 담을 수 있다`() = upgradesFrom(2, imageUrl = "`imageUrl` TEXT, ")

    private fun upgradesFrom(version: Int, imageUrl: String) = runBlocking {
        val old = BundledSQLiteDriver().open(File(folder.root, DB_NAME).path)
        old.execSQL(
            "CREATE TABLE `cart_item` (`productId` INTEGER NOT NULL, `storeId` INTEGER NOT NULL, `name` TEXT NOT NULL, " +
                "`price` INTEGER NOT NULL, `quantity` INTEGER NOT NULL, ${imageUrl}PRIMARY KEY(`productId`))",
        )
        old.execSQL("INSERT INTO cart_item (productId, storeId, name, price, quantity) VALUES (7, 1, '옛 상품', 1000, 3)")
        old.execSQL("PRAGMA user_version = $version")
        old.close()

        val db = openCustomerDatabase(folder.root)
        try {
            val dao = db.cartDao()
            assertEquals(emptyList<CartItemEntity>(), dao.getAll(A))
            assertEquals(emptyList<CartItemEntity>(), dao.getDirty(A))
            val item = CartItemEntity(7, A, "새 상품", 2_000, 1, dirty = true)
            dao.upsert(item)
            assertEquals(listOf(item), dao.getAll(A))
        } finally {
            db.close()
        }
    }
}

private const val DB_NAME = "bigcart_customer.db"

/**
 * 앱과 같은 설정으로 [folder] 에 DB 를 연다. 기기가 없으므로 SQLite 만 PC 용으로 바꾼다.
 * 저널 방식은 폰의 메모리를 보고 정해지는데, 여기서는 물어볼 폰이 없어 보통 폰이 쓰는 WAL 로 정해 준다.
 */
private fun openCustomerDatabase(folder: File): CustomerDatabase {
    val context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getDatabasePath(name: String) = File(folder, name)
    }
    return CustomerDatabase.builder(context).setDriver(BundledSQLiteDriver())
        .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING).build()
}
