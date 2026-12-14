package com.ssafy.bigcart.server.global.error;

/** 모든 오류 응답의 본문. 앱 core/network/dto 의 ErrorResponse(code, message) 와 같은 모양이다. */
public record ErrorResponseDto(String code, String message) {

    public static ErrorResponseDto of(ErrorCode errorCode) {
        return new ErrorResponseDto(errorCode.name(), errorCode.getMessage());
    }

    public static ErrorResponseDto of(ErrorCode errorCode, String message) {
        return new ErrorResponseDto(errorCode.name(), message);
    }
}
