package com.bigcart.server.global.error;

import org.springframework.http.HttpStatus;

/**
 * 서버가 돌려주는 오류 코드.
 * 이름은 앱 core/network/ApiResult.kt 의 ApiErrorCode 와 1:1 로 맞춘다. 앱은 code 문자열로 분기하므로 이름을 바꾸면 앱도 같이 바꿔야 한다.
 */
public enum ErrorCode {

    // 공통
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않아요."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "다시 로그인해 주세요."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없어요."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "찾을 수 없어요."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "잠시 후 다시 시도해 주세요."),
    /** 서버가 지금 일을 더 받지 못한다(사진을 여는 자리가 없음). 요청은 잘못이 없고 잠시 뒤 다시 보내면 된다. */
    SERVER_BUSY(HttpStatus.SERVICE_UNAVAILABLE, "지금 요청이 많아요. 잠시 후 다시 시도해 주세요."),

    // 회원
    EMAIL_DUPLICATED(HttpStatus.CONFLICT, "이미 가입된 이메일이에요."),
    // TODO: 앱 ApiErrorCode 에 NICKNAME_DUPLICATED 추가를 요청한다.
    NICKNAME_DUPLICATED(HttpStatus.CONFLICT, "이미 쓰고 있는 닉네임이에요."),
    // TODO: 앱 ApiErrorCode 에 NICKNAME_NOT_ALLOWED 추가를 요청한다.
    NICKNAME_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "사용할 수 없는 표현이 들어 있어요."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 맞지 않아요."),
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "일치하는 회원이 없어요."),
    MEMBERSHIP_NOT_APPROVED(HttpStatus.FORBIDDEN, "회원권 인증이 끝난 뒤에 이용할 수 있어요."),
    MEMBERSHIP_REVIEW_BUSY(HttpStatus.SERVICE_UNAVAILABLE, "지금은 심사 대기가 많아 사진을 받을 수 없어요. 나중에 다시 제출해 주세요."),
    INVALID_VERIFICATION_CODE(HttpStatus.BAD_REQUEST, "인증번호가 맞지 않아요."),
    VERIFICATION_CODE_EXPIRED(HttpStatus.BAD_REQUEST, "인증 시간이 지났어요. 인증번호를 다시 받아 주세요."),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "요청이 너무 많아요. 10분 뒤에 다시 시도해 주세요."),
    // 로그인한 회원이 비밀번호를 다시 넣어 확인하는 자리(회원 탈퇴)에서 틀렸을 때.
    // 401 이 아니다: 앱은 토큰을 붙인 요청의 401 을 로그인 만료로 보고 세션을 지운다.
    INVALID_PASSWORD(HttpStatus.BAD_REQUEST, "비밀번호가 맞지 않아요."),
    WITHDRAWAL_BLOCKED(HttpStatus.CONFLICT, "끝나지 않은 주문이나 모집 중인 소분 방이 있어 탈퇴할 수 없어요."),
    // TODO: 앱 ApiErrorCode 에 ADDRESS_LIMIT_EXCEEDED 추가를 요청한다.
    ADDRESS_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "배송지는 10개까지 저장할 수 있어요."),

    // 주문
    ORDER_NOT_CANCELABLE(HttpStatus.CONFLICT, "지금은 주문을 취소할 수 없어요."),
    OUT_OF_DELIVERY_RANGE(HttpStatus.BAD_REQUEST, "배달 가능 거리(20km)를 벗어났어요."),
    INVALID_STATUS(HttpStatus.CONFLICT, "지금 상태에서는 할 수 없어요. 화면을 새로 고쳐 주세요."),
    // TODO: 앱 ApiErrorCode 에 DELIVERY_SLOT_CLOSED 와 아래 소분 구매 코드 4개 추가를 요청한다.
    //  그전까지 앱은 409 를 UNKNOWN("잠시 후 다시 시도해 주세요.")으로 보여 준다.
    DELIVERY_SLOT_CLOSED(HttpStatus.CONFLICT, "고른 배송 시간을 더는 쓸 수 없어요. 다른 시간을 골라 주세요."),
    ORDER_AMOUNT_CHANGED(HttpStatus.CONFLICT, "상품 가격이나 배송비가 바뀌었어요. 금액을 다시 확인해 주세요."),
    // 한 번에 주문할 수 있는 한도를 넘은 견적·주문, 가득 찬 장바구니. 던지는 쪽이 한도 숫자를 넣은 문구를 함께 준다
    // (CartService.MAX_KINDS, PriceCalculator.MAX_ITEM_AMOUNT). 400 인 이유: 이 코드를 모르는 옛 앱은 400 을
    // INVALID_INPUT 으로 보고 장바구니의 그 변경을 버린다. 다른 상태 코드면 옛 앱의 장바구니 동기화가 거기서 멈춘다.
    ORDER_ITEM_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "한 번에 주문할 수 있는 상품 가짓수를 넘었어요."),
    ORDER_AMOUNT_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "한 번에 주문할 수 있는 상품 금액을 넘었어요."),
    CART_FULL(HttpStatus.BAD_REQUEST, "장바구니에 더 담을 수 없어요."),

    // 소분 구매
    SPLIT_ROOM_CLOSED(HttpStatus.CONFLICT, "모집이 끝난 방이에요."),
    SPLIT_QUANTITY_EXCEEDED(HttpStatus.CONFLICT, "남은 수량보다 많이 골랐어요. 수량을 다시 확인해 주세요."),
    SPLIT_ALREADY_JOINED(HttpStatus.CONFLICT, "이미 참여한 방이에요."),
    SPLIT_ROOM_HAS_MEMBERS(HttpStatus.CONFLICT, "다른 참여자가 있어 방을 지울 수 없어요."),

    // 쇼퍼
    // TODO: 앱에 ORDER_ALREADY_ASSIGNED 가 아직 없다. 앱 ApiErrorCode 에 추가를 요청한다.
    ORDER_ALREADY_ASSIGNED(HttpStatus.CONFLICT, "이미 배정된 주문이에요."),
    NOT_AT_STORE(HttpStatus.BAD_REQUEST, "매장 근처에서 다시 눌러 주세요."),
    ITEMS_PENDING(HttpStatus.CONFLICT, "아직 처리하지 않은 품목이 있어요."),
    RECEIPT_MISMATCH(HttpStatus.BAD_REQUEST, "영수증과 주문이 일치하지 않아요."),

    // 후기
    REVIEW_WRITE_EXPIRED(HttpStatus.CONFLICT, "후기를 쓸 수 있는 기간이 지났어요."),
    REVIEW_EDIT_EXPIRED(HttpStatus.CONFLICT, "후기를 고칠 수 있는 기간이 지났어요. 지우기는 할 수 있어요."),
    // TODO: 앱에 REVIEW_ALREADY_WRITTEN 이 아직 없다. 앱 ApiErrorCode 에 추가를 요청한다.
    REVIEW_ALREADY_WRITTEN(HttpStatus.CONFLICT, "이미 후기를 쓴 상품이에요."),

    // 후기 신고
    REVIEW_ALREADY_REPORTED(HttpStatus.CONFLICT, "이미 신고한 후기예요."),
    REVIEW_REPORT_OWN(HttpStatus.BAD_REQUEST, "내가 쓴 후기는 신고할 수 없어요."),
    REVIEW_REPORT_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "신고를 너무 많이 했어요. 내일 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }
}
