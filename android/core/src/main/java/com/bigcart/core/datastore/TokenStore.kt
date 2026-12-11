package com.bigcart.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bigcart.core.network.dto.Role
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

private val Context.authDataStore: DataStore<Preferences> by preferencesDataStore(name = "auth")

data class Session(
    val accessToken: String,
    val role: Role,
    val approved: Boolean,
)

/** JWT·역할 저장소. 자동 로그인과 로그아웃의 기준. */
@Singleton
class TokenStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val ROLE = stringPreferencesKey("role")
        val APPROVED = booleanPreferencesKey("approved")
        val FCM_TOKEN = stringPreferencesKey("fcm_token")
    }

    val session: Flow<Session?> = context.authDataStore.data.map { p ->
        val token = p[Keys.ACCESS_TOKEN] ?: return@map null
        val role = p[Keys.ROLE]?.let { runCatching { Role.valueOf(it) }.getOrNull() } ?: return@map null
        Session(token, role, p[Keys.APPROVED] ?: true)
    }

    /** OkHttp 인터셉터가 동기적으로 읽을 수 있게 메모리에 들고 있는다. */
    private val tokenState: StateFlow<String?> = context.authDataStore.data
        .map { it[Keys.ACCESS_TOKEN] }
        .stateIn(scope, SharingStarted.Eagerly, null)

    fun cachedAccessToken(): String? = tokenState.value

    suspend fun currentSession(): Session? = session.first()

    suspend fun saveSession(session: Session) {
        context.authDataStore.edit {
            it[Keys.ACCESS_TOKEN] = session.accessToken
            it[Keys.ROLE] = session.role.name
            it[Keys.APPROVED] = session.approved
        }
    }

    suspend fun clear() {
        context.authDataStore.edit {
            it.remove(Keys.ACCESS_TOKEN)
            it.remove(Keys.ROLE)
            it.remove(Keys.APPROVED)
        }
    }

    suspend fun saveFcmToken(token: String) {
        context.authDataStore.edit { it[Keys.FCM_TOKEN] = token }
    }

    suspend fun fcmToken(): String? = context.authDataStore.data.first()[Keys.FCM_TOKEN]
}
