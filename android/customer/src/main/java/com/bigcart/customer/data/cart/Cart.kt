package com.bigcart.customer.data.cart

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** 장바구니는 로컬 Room(cart_item). 주문할 때 서버로 보낸다. */
@Entity(tableName = "cart_item")
data class CartItemEntity(
    @PrimaryKey val productId: Long,
    val storeId: Long,
    val name: String,
    /** 담을 때의 표시용 단가. 실제 결제 금액은 주문서에서 서버 quote 로 받는다. */
    val price: Int,
    val quantity: Int,
    /** 상품 사진 주소(서버 imageUrl). 장바구니 썸네일 표시용, 없으면 아이콘. DB 버전 2 에서 추가. */
    val imageUrl: String? = null,
)

@Dao
interface CartDao {
    @Query("SELECT * FROM cart_item ORDER BY name")
    fun observeAll(): Flow<List<CartItemEntity>>

    @Query("SELECT * FROM cart_item")
    suspend fun getAll(): List<CartItemEntity>

    @Query("SELECT * FROM cart_item WHERE productId = :productId")
    suspend fun find(productId: Long): CartItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CartItemEntity)

    @Query("DELETE FROM cart_item WHERE productId = :productId")
    suspend fun delete(productId: Long)

    @Query("DELETE FROM cart_item")
    suspend fun clear()
}

@Database(entities = [CartItemEntity::class], version = 2, exportSchema = false)
abstract class CustomerDatabase : RoomDatabase() {
    abstract fun cartDao(): CartDao
}

@Module
@InstallIn(SingletonComponent::class)
object CustomerDatabaseModule {
    @Provides
    @Singleton
    fun provideDb(@ApplicationContext context: Context): CustomerDatabase =
        Room.databaseBuilder(context, CustomerDatabase::class.java, "bigcart_customer.db")
            .addMigrations(MIGRATION_1_2)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideCartDao(db: CustomerDatabase): CartDao = db.cartDao()
}

@Singleton
class CartRepository @Inject constructor(private val dao: CartDao) {
    val items: Flow<List<CartItemEntity>> = dao.observeAll()

    /**
     * 장바구니 화면에서 체크한 상품 ID. 주문서는 체크한 상품만 주문한다.
     * 앱이 켜져 있는 동안만 기억한다(Room 에 저장하지 않음). 처음에는 아무것도 체크하지 않는다(시안 "0/4").
     */
    private val _selected = MutableStateFlow<Set<Long>>(emptySet())
    val selected: StateFlow<Set<Long>> = _selected.asStateFlow()

    fun toggleSelected(productId: Long) = _selected.update { if (productId in it) it - productId else it + productId }
    fun setSelected(ids: Set<Long>) { _selected.value = ids }

    /** 주문할 상품: 체크한 상품. 체크가 하나도 없으면(장바구니 화면을 거치지 않은 경우) 전체. */
    suspend fun getForOrder(): List<CartItemEntity> {
        val all = dao.getAll()
        return all.filter { it.productId in _selected.value }.ifEmpty { all }
    }

    /** 주문이 끝난 상품만 장바구니에서 지운다. 체크하지 않은 상품은 남는다. */
    suspend fun removeOrdered() {
        getForOrder().forEach { dao.delete(it.productId) }
        _selected.value = emptySet()
    }

    /** 체크한 상품을 지운다("선택 삭제"). */
    suspend fun removeSelected() {
        _selected.value.forEach { dao.delete(it) }
        _selected.value = emptySet()
    }

    suspend fun add(productId: Long, storeId: Long, name: String, price: Int, quantity: Int = 1, imageUrl: String? = null) {
        val existing = dao.find(productId)
        dao.upsert(CartItemEntity(productId, storeId, name, price, (existing?.quantity ?: 0) + quantity, imageUrl ?: existing?.imageUrl))
    }

    suspend fun setQuantity(productId: Long, quantity: Int) {
        val existing = dao.find(productId) ?: return
        if (quantity <= 0) remove(productId) else dao.upsert(existing.copy(quantity = quantity))
    }

    /** [quantity] 만큼 줄이고 0 이하면 지운다. */
    suspend fun decrease(productId: Long, quantity: Int) {
        val existing = dao.find(productId) ?: return
        setQuantity(productId, existing.quantity - quantity)
    }

    suspend fun remove(productId: Long) {
        dao.delete(productId)
        _selected.update { it - productId }
    }
    suspend fun getAll() = dao.getAll()
    suspend fun clear() = dao.clear()
}

/** 1 → 2: 상품 사진 주소 칸 추가. 담아 둔 장바구니는 그대로 둔다(기존 품목은 사진 없이 아이콘). */
internal val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE cart_item ADD COLUMN imageUrl TEXT")
    }
}
