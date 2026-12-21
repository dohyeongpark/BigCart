package com.bigcart.ai.data

import com.bigcart.ai.harness.CatalogItem
import com.bigcart.core.network.api.CatalogApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 카탈로그 동기화. A01 이 서버에 기대는 것은 이 호출 하나뿐이다.
 * - 보내는 값: 로컬 캐시 version 하나. 대화·주문 이력은 보내지 않는다.
 * - 304 면 스킵, 네트워크 오류(비행기 모드)면 기존 캐시로 계속 동작.
 */
@Singleton
class CatalogRepository @Inject constructor(
    private val api: CatalogApi,
    private val dao: CatalogDao,
) {
    enum class SyncResult { UPDATED, NOT_MODIFIED, OFFLINE }

    suspend fun sync(): SyncResult = withContext(Dispatchers.IO) {
        val local = dao.currentVersion()
        val response = runCatching { api.getCatalog(local) }.getOrNull() ?: return@withContext SyncResult.OFFLINE
        when {
            response.code() == 304 -> SyncResult.NOT_MODIFIED
            response.isSuccessful && response.body() != null -> {
                val body = response.body()!!
                dao.replaceAll(
                    body.items.map {
                        CatalogEntity(it.id, it.name, it.category, it.price, it.popularity, it.keywords.joinToString(","), it.unitDesc.orEmpty(), it.imageUrl)
                    },
                    CatalogMetaEntity(version = body.version, syncedAt = System.currentTimeMillis()),
                )
                SyncResult.UPDATED
            }
            else -> SyncResult.OFFLINE
        }
    }

    suspend fun items(): List<CatalogItem> = withContext(Dispatchers.IO) { dao.getAll().map { it.toItem() } }
}
