package com.bigcart.core.network

import com.bigcart.core.network.dto.ErrorResponse
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException

/**
 * 서버 오류 코드. 이름은 서버 global.error 패키지의 ErrorCode enum 과 1:1 이다(2026-12-14 대조).
 * 서버에 코드를 추가하면 여기도 같은 이름으로 추가한다. 모르는 코드는 HTTP 상태로 대신 판단한다.
 */
enum class ApiErrorCode(val message: String) {
    // 공통
    INVALID_INPUT("입력한 값을 다시 확인해 주세요."),
    UNAUTHORIZED("다시 로그인해 주세요."),
    FORBIDDEN("권한이 없어요."),
    NOT_FOUND("찾을 수 없어요."),
    INTERNAL_ERROR("잠시 후 다시 시도해 주세요."),
    // 서버가 지금 일을 더 받지 못할 때(503). 사진 올리기가 몰리면 온다. 잠시 뒤 다시 하면 된다.
    SERVER_BUSY("지금 요청이 많아요. 잠시 후 다시 시도해 주세요."),
    // 회원
    EMAIL_DUPLICATED("이미 가입된 이메일이에요."),
    NICKNAME_DUPLICATED("이미 쓰고 있는 닉네임이에요."),
    NICKNAME_NOT_ALLOWED("사용할 수 없는 표현이 들어 있어요."),
    INVALID_CREDENTIALS("이메일 또는 비밀번호가 맞지 않아요."),
    MEMBER_NOT_FOUND("일치하는 회원이 없어요."),
    MEMBERSHIP_NOT_APPROVED("회원권 인증이 끝난 뒤에 이용할 수 있어요."),
    // 전체 심사 대기가 가득 찼을 때(503). 사진은 저장되지 않았다.
    MEMBERSHIP_REVIEW_BUSY("지금은 심사 대기가 많아 사진을 받을 수 없어요. 나중에 다시 제출해 주세요."),
    // 아이디·비밀번호 찾기
    INVALID_VERIFICATION_CODE("인증번호가 맞지 않아요."),
    VERIFICATION_CODE_EXPIRED("인증 시간이 지났어요. 인증번호를 다시 받아 주세요."),
    // 로그인을 5번 틀렸거나 인증번호를 여러 번 받았을 때(429). 둘 다 10분 뒤에 풀린다.
    TOO_MANY_REQUESTS("시도 횟수를 넘었어요. 10분 뒤에 다시 시도해 주세요."),
    // 회원 탈퇴. 비밀번호가 틀리면 400 이다(401 이면 앱이 세션이 끝난 것으로 본다).
    INVALID_PASSWORD("비밀번호가 맞지 않아요."),
    WITHDRAWAL_BLOCKED("끝나지 않은 주문이나 모집 중인 소분 방이 있어 탈퇴할 수 없어요."),
    // 배송지
    ADDRESS_LIMIT_EXCEEDED("배송지는 10개까지 저장할 수 있어요. 쓰지 않는 배송지를 지워 주세요."),
    // 주문
    ORDER_NOT_CANCELABLE("지금은 주문을 취소할 수 없어요."),
    OUT_OF_DELIVERY_RANGE("배달 가능 거리(20km)를 벗어났어요."),
    INVALID_STATUS("지금 상태에서는 할 수 없어요. 화면을 새로 고쳐 주세요."),
    DELIVERY_SLOT_CLOSED("고른 배송 시간을 더는 쓸 수 없어요. 다른 시간을 골라 주세요."),
    ORDER_AMOUNT_CHANGED("상품 가격이나 배송비가 바뀌었어요. 금액을 다시 확인해 주세요."),
    // 한 번에 주문할 수 있는 한도(가짓수·상품 금액)를 넘은 견적·주문과 가득 찬 장바구니(모두 400).
    // 한도가 얼마인지는 서버 문구에 들어 있어 화면에는 그 문구를 보여 준다([ApiException.displayMessage]).
    ORDER_ITEM_LIMIT_EXCEEDED("한 번에 주문할 수 있는 상품 가짓수를 넘었어요."),
    ORDER_AMOUNT_LIMIT_EXCEEDED("한 번에 주문할 수 있는 상품 금액을 넘었어요."),
    CART_FULL("장바구니에 더 담을 수 없어요."),
    // 소분 구매
    SPLIT_ROOM_CLOSED("모집이 끝난 방이에요."),
    SPLIT_QUANTITY_EXCEEDED("남은 수량보다 많이 골랐어요. 수량을 다시 골라 주세요."),
    SPLIT_ALREADY_JOINED("이미 참여한 방이에요. 방 상세에서 수량을 바꿀 수 있어요."),
    SPLIT_ROOM_HAS_MEMBERS("다른 참여자가 있어 방을 삭제할 수 없어요."),
    // 쇼퍼
    ORDER_ALREADY_ASSIGNED("이미 다른 쇼퍼가 맡은 주문이에요."),
    NOT_AT_STORE("매장 근처에서 다시 눌러 주세요."),
    ITEMS_PENDING("아직 처리하지 않은 품목이 있어요."),
    RECEIPT_MISMATCH("영수증과 주문이 일치하지 않아요."),
    // 후기
    REVIEW_WRITE_EXPIRED("후기를 쓸 수 있는 기간이 지났어요."),
    REVIEW_EDIT_EXPIRED("후기를 고칠 수 있는 기간이 지났어요. 지우기는 할 수 있어요."),
    REVIEW_ALREADY_WRITTEN("이미 후기를 쓴 상품이에요."),
    // 후기 신고
    REVIEW_ALREADY_REPORTED("이미 신고한 상품평이에요."),
    REVIEW_REPORT_OWN("내가 쓴 상품평은 신고할 수 없어요."),
    // 한 사람이 24시간 동안 할 수 있는 신고 수를 넘었을 때(429). 횟수는 서버 설정값이다.
    REVIEW_REPORT_LIMIT_EXCEEDED("신고를 너무 많이 했어요. 내일 다시 시도해 주세요."),
    // 앱 전용(서버 응답이 없거나 알 수 없는 경우)
    NETWORK("네트워크 연결을 확인해 주세요."),
    UNKNOWN("잠시 후 다시 시도해 주세요.");

    /** 한 번에 주문할 수 있는 한도를 넘었다. 상품을 줄이기 전에는 같은 주문을 다시 보내도 거절된다. */
    val isOrderLimit: Boolean get() = this == ORDER_ITEM_LIMIT_EXCEEDED || this == ORDER_AMOUNT_LIMIT_EXCEEDED

    companion object {
        /** 서버 code 문자열 → enum. 모르는 코드면 null. */
        fun fromOrNull(code: String?): ApiErrorCode? = entries.firstOrNull { it.name == code }

        fun from(code: String?): ApiErrorCode = fromOrNull(code) ?: UNKNOWN

        /** 본문에 code 가 없거나 모르는 코드일 때 HTTP 상태로 판단한다. */
        fun fromHttpStatus(status: Int): ApiErrorCode = when (status) {
            400 -> INVALID_INPUT
            401 -> UNAUTHORIZED
            403 -> FORBIDDEN
            404 -> NOT_FOUND
            429 -> TOO_MANY_REQUESTS
            in 500..599 -> INTERNAL_ERROR
            else -> UNKNOWN
        }
    }
}

/**
 * 화면에는 [message](앱이 정한 문구)를 보여 준다.
 * [serverMessage] 는 서버가 준 문구로, 디버깅·로그용이다(INVALID_INPUT 은 "email: ..." 처럼 필드명이 섞여 있다).
 */
class ApiException(
    val code: ApiErrorCode,
    cause: Throwable? = null,
    val serverMessage: String? = null,
    val httpStatus: Int? = null,
) : Exception(code.message, cause) {
    /**
     * 화면에 보여 줄 문구. 한도 오류(주문 한도, 가득 찬 장바구니)는 한도 숫자가 든 서버 문구를 쓴다.
     * 한도는 서버가 정하므로 앱 문구에는 숫자를 두지 않는다. 나머지 코드는 앱 문구([message])다.
     */
    val displayMessage: String
        get() = serverMessage?.takeIf { (code.isOrderLimit || code == ApiErrorCode.CART_FULL) && it.isNotBlank() } ?: code.message
}

private val errorJson = Json { ignoreUnknownKeys = true }

/** 오류 응답 본문({code, message})과 HTTP 상태로 [ApiException] 을 만든다. 순수 함수라 JVM 테스트한다. */
internal fun parseApiError(status: Int, body: String?, cause: Throwable? = null): ApiException {
    val parsed = body?.takeIf { it.isNotBlank() }
        ?.let { runCatching { errorJson.decodeFromString<ErrorResponse>(it) }.getOrNull() }
    val code = ApiErrorCode.fromOrNull(parsed?.code) ?: ApiErrorCode.fromHttpStatus(status)
    return ApiException(code, cause, parsed?.message, status)
}

/** Retrofit 호출을 감싸 서버 오류 코드를 ApiErrorCode 로 바꾼다. */
suspend fun <T> apiCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: HttpException) {
    Result.failure(parseApiError(e.code(), e.response()?.errorBody()?.string(), e))
} catch (e: IOException) {
    Result.failure(ApiException(ApiErrorCode.NETWORK, e))
} catch (e: kotlinx.serialization.SerializationException) {
    // 응답 모양이 DTO 와 다를 때(서버·앱 DTO 불일치). 앱이 죽지 않게 실패로 돌린다.
    Result.failure(ApiException(ApiErrorCode.UNKNOWN, e))
}
