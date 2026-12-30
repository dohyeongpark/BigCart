package com.bigcart.server.review.report.domain;

/**
 * 후기 신고 사유. 이름은 review_report.reason 의 CHECK 값, 앱 ReviewReportReason 과 같다.
 * label 은 관리자 웹과 알림에 쓰는 한글 이름이다.
 */
public enum ReviewReportReason {
    SPAM("광고·도배"),
    ABUSE("욕설·비방"),
    PRIVACY("개인정보 노출"),
    IRRELEVANT("상품과 관계없는 내용"),
    FALSE_INFO("사실과 다른 내용"),
    OTHER("기타");

    /** 설명 글의 최대 길이. review_report.detail 의 길이와 같다. */
    public static final int MAX_DETAIL_LENGTH = 200;

    private final String label;

    ReviewReportReason(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** 사유만으로는 무엇이 문제인지 알 수 없어 설명을 꼭 받아야 하는 종류. */
    public boolean requiresDetail() {
        return this == OTHER;
    }

    /**
     * 저장할 설명. 앞뒤 공백을 떼고, 비어 있으면 null.
     *
     * @throws IllegalArgumentException 설명이 꼭 필요한 사유인데 비어 있거나, 200자를 넘을 때
     */
    public String detailToStore(String detail) {
        String stripped = detail == null ? "" : detail.strip();
        if (stripped.length() > MAX_DETAIL_LENGTH) {
            throw new IllegalArgumentException("설명은 " + MAX_DETAIL_LENGTH + "자까지 쓸 수 있어요.");
        }
        if (stripped.isEmpty()) {
            if (requiresDetail()) {
                throw new IllegalArgumentException("어떤 문제인지 설명을 적어 주세요.");
            }
            return null;
        }
        return stripped;
    }
}
