package com.ssafy.bigcart.server.product.dto;

import java.time.LocalDateTime;

/**
 * 상품 상세·후기 목록 쿼리가 읽는 후기 한 행. 작성자 닉네임과 실명을 같이 읽고,
 * 응답에는 {@link #toDto()} 가 고른 작성자 표시 이름만 남긴다.
 *
 * @param authorNickname 작성자 닉네임. 정하지 않았으면 null
 * @param authorName     작성자 실명. 응답에 그대로 내보내지 않는다
 */
public record ProductReviewRowDto(
        long id,
        String authorNickname,
        String authorName,
        int rating,
        String content,
        LocalDateTime createdAt) {

    /** 작성자는 닉네임이 있으면 닉네임, 없으면 이름을 가린 값("정○○")으로 보여준다. */
    public ProductReviewDto toDto() {
        String author = authorNickname != null ? authorNickname : maskName(authorName);
        return new ProductReviewDto(id, author, rating, content, createdAt);
    }

    /** 앱 NameMasker 와 같은 규칙: 첫 글자만 남기고 ○ 로 가린다. "정하늘" → "정○○" */
    private static String maskName(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            return "";
        }
        if (n.length() == 1) {
            return "○";
        }
        return n.charAt(0) + "○".repeat(n.length() - 1);
    }
}
