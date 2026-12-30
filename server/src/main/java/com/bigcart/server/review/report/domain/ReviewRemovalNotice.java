package com.bigcart.server.review.report.domain;

/** 관리자가 후기를 지웠을 때 작성자에게 보내는 알림 문구. */
public final class ReviewRemovalNotice {

    public static final String TITLE = "작성하신 후기가 삭제됐어요";

    /** notification.body 의 길이. */
    static final int MAX_BODY_LENGTH = 255;
    private static final String ELLIPSIS = "…";

    private ReviewRemovalNotice() {
    }

    /**
     * "신라면 후기 · 사유: 광고 글이에요". 사유는 줄이지 않고, 길면 상품 이름을 줄여 255자 안에 맞춘다.
     * 사유는 가장 길어도 200자라 상품 이름 자리가 늘 남는다.
     */
    public static String body(String productName, String reason) {
        String tail = " 후기 · 사유: " + reason;
        int room = MAX_BODY_LENGTH - tail.length();
        String name = productName == null ? "" : productName.strip();
        if (name.length() > room) {
            name = name.substring(0, Math.max(room - ELLIPSIS.length(), 0)).stripTrailing() + ELLIPSIS;
        }
        return name + tail;
    }
}
