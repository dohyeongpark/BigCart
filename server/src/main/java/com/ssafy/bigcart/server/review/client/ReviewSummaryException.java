package com.ssafy.bigcart.server.review.client;

/** 요약 생성 실패. 사용자에게 보이지 않고 로그로만 남는다(요약 카드를 숨긴다). */
public class ReviewSummaryException extends RuntimeException {

    public ReviewSummaryException(String message) {
        super(message);
    }

    public ReviewSummaryException(String message, Throwable cause) {
        super(message, cause);
    }
}
