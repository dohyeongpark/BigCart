package com.bigcart.core.network

import com.bigcart.core.network.dto.ErrorResponse
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException

/**
 * 명세서 9장 오류 코드 표를 그대로 옮긴 enum.
 * TODO(명세 9장): 표에 있는 코드를 빠짐없이 추가하고 문구를 맞춘다.
 */
enum class ApiErrorCode(val message: String) {
    EMAIL_DUPLICATED("이미 가입된 이메일이에요."),
    INVALID_CREDENTIALS("이메일 또는 비밀번호가 맞지 않아요."),
    UNAUTHORIZED("다시 로그인해 주세요."),
    FORBIDDEN("권한이 없어요."),
    NOT_FOUND("찾을 수 없어요."),
    ORDER_NOT_CANCELABLE("지금은 주문을 취소할 수 없어요."),
    OUT_OF_DELIVERY_RANGE("배달 가능 거리(20km)를 벗어났어요."),
    NETWORK("네트워크 연결을 확인해 주세요."),
    UNKNOWN("잠시 후 다시 시도해 주세요.");

    companion object {
        fun from(code: String?): ApiErrorCode = entries.firstOrNull { it.name == code } ?: UNKNOWN
    }
}

class ApiException(val code: ApiErrorCode, cause: Throwable? = null) : Exception(code.message, cause)

private val errorJson = Json { ignoreUnknownKeys = true }

/** Retrofit 호출을 감싸 서버 오류 코드를 ApiErrorCode 로 바꾼다. */
suspend fun <T> apiCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: HttpException) {
    val body = e.response()?.errorBody()?.string()
    val code = runCatching { errorJson.decodeFromString<ErrorResponse>(body.orEmpty()).code }.getOrNull()
    val mapped = when {
        code != null -> ApiErrorCode.from(code)
        e.code() == 401 -> ApiErrorCode.UNAUTHORIZED
        e.code() == 403 -> ApiErrorCode.FORBIDDEN
        e.code() == 404 -> ApiErrorCode.NOT_FOUND
        else -> ApiErrorCode.UNKNOWN
    }
    Result.failure(ApiException(mapped, e))
} catch (e: IOException) {
    Result.failure(ApiException(ApiErrorCode.NETWORK, e))
}
