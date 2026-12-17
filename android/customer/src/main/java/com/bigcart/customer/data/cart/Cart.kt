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

    suspend fun add(productId: Long, storeId: Long, name: String, price: Int, quantity: Int = 1, imageUrl: String? = null) {
        val existing = dao.find(productId)
        dao.upsert(CartItemEntity(productId, storeId, name, price, (existing?.quantity ?: 0) + quantity, imageUrl ?: existing?.imageUrl))
    }

    suspend fun setQuantity(productId: Long, quantity: Int) {
        val existing = dao.find(productId) ?: return
        if (quantity <= 0) dao.delete(productId) else dao.upsert(existing.copy(quantity = quantity))
    }

    /** [quantity] 만큼 줄이고 0 이하면 지운다. */
    suspend fun decrease(productId: Long, quantity: Int) {
        val existing = dao.find(productId) ?: return
        setQuantity(productId, existing.quantity - quantity)
    }

    suspend fun remove(productId: Long) = dao.delete(productId)
    suspend fun getAll() = dao.getAll()
    suspend fun clear() = dao.clear()
}

/** 1 → 2: 상품 사진 주소 칸 추가. 담아 둔 장바구니는 그대로 둔다(기존 품목은 사진 없이 아이콘). */
internal val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE cart_item ADD COLUMN imageUrl TEXT")
    }
}
