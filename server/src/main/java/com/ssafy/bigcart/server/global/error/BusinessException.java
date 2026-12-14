package com.ssafy.bigcart.server.global.error;

/** 서비스가 규칙 위반을 알릴 때 던진다. GlobalExceptionHandler 가 ErrorCode 의 HTTP 상태와 본문으로 바꾼다. */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    /** 기본 문구 대신 상황에 맞는 문구를 보여줄 때 쓴다. */
    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
