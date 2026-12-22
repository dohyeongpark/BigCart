package com.bigcart.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bigcart.core.fcm.AccountNotifier
import com.bigcart.core.network.dto.Role
import com.bigcart.core.util.memberIdOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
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

/** JWT·역할 저장소. 자동 로그인과 로그아웃의 기준. 계정이 바뀌면(로그인·로그아웃·만료) 앞 계정의 상단바 알림도 지운다. */
@Singleton
class TokenStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notifier: AccountNotifier,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val ROLE = stringPreferencesKey("role")
        val APPROVED = booleanPreferencesKey("approved")
        val FCM_TOKEN = stringPreferencesKey("fcm_token")
        /** 로그인 화면의 "자동 로그인" 체크. false 면 다음 실행 때 저장된 토큰을 쓰지 않는다. */
        val AUTO_LOGIN = booleanPreferencesKey("auto_login")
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

    /**
     * 지금 로그인한 회원의 id. 로그인하지 않았으면 null. 기기 안 데이터(장바구니)를 회원별로 나누는 열쇠다.
     * [tokenState] 뒤에 이어서, 새 회원이 여기 보일 때는 [cachedAccessToken] 도 이미 그 회원의 토큰이다.
     */
    val memberId: StateFlow<Long?> = tokenState
        .map { it?.let(::memberIdOf) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    suspend fun currentSession(): Session? = session.first()

    /**
     * 로그인 성공 시 저장한다. [autoLogin] 이 false 여도 이번 실행 동안은 토큰을 쓰고(API 인증),
     * 다음 실행의 [restoreSession] 에서 지운다.
     */
    suspend fun saveSession(session: Session, autoLogin: Boolean = true) {
        context.authDataStore.edit {
            it[Keys.ACCESS_TOKEN] = session.accessToken
            it[Keys.ROLE] = session.role.name
            it[Keys.APPROVED] = session.approved
            it[Keys.AUTO_LOGIN] = autoLogin
        }
        notifier.clear()
    }

    /**
     * 앱 시작(스플래시) 때 부른다. 자동 로그인을 켜고 로그인했으면 그 세션을, 아니면 남은 토큰을 지우고 null.
     * 자동 로그인 값이 없던 예전 설치는 켜진 것으로 본다.
     */
    suspend fun restoreSession(): Session? {
        val prefs = context.authDataStore.data.first()
        if (prefs[Keys.AUTO_LOGIN] == false) {
            clear()
            return null
        }
        return currentSession()
    }

    private val _sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** 토큰이 만료·무효라 서버가 401 을 준 순간. app 의 NavHost 가 구독해 로그인 화면으로 보낸다. */
    val sessionExpired: SharedFlow<Unit> = _sessionExpired.asSharedFlow()

    /**
     * OkHttp 스레드(AuthInterceptor)에서 부른다. [token] 이 아직 저장된 토큰과 같을 때만 지운다
     * (만료된 요청이 늦게 돌아와서 새로 로그인한 세션을 지우지 않게).
     */
    fun expireSession(token: String) {
        scope.launch {
            var cleared = false
            context.authDataStore.edit {
                if (it[Keys.ACCESS_TOKEN] == token) {
                    it.remove(Keys.ACCESS_TOKEN)
                    it.remove(Keys.ROLE)
                    it.remove(Keys.APPROVED)
                    cleared = true
                }
            }
            if (cleared) {
                notifier.clear()
                _sessionExpired.emit(Unit)
            }
        }
    }

    /** 로그아웃: 세션과 자동 로그인 설정을 함께 지운다. */
    suspend fun clear() {
        context.authDataStore.edit {
            it.remove(Keys.ACCESS_TOKEN)
            it.remove(Keys.ROLE)
            it.remove(Keys.APPROVED)
            it.remove(Keys.AUTO_LOGIN)
        }
        notifier.clear()
    }

    suspend fun saveFcmToken(token: String) {
        context.authDataStore.edit { it[Keys.FCM_TOKEN] = token }
    }

    suspend fun fcmToken(): String? = context.authDataStore.data.first()[Keys.FCM_TOKEN]
}
