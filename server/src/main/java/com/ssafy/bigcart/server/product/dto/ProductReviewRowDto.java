package com.ssafy.bigcart.server.product.dto;

import com.ssafy.bigcart.server.member.domain.NameMasker;
import java.time.LocalDateTime;

/**
 * 상품 상세·후기 목록 쿼리가 읽는 후기 한 행. 작성자 닉네임과 실명을 같이 읽고,
 * 응답에는 {@link #toDto()} 가 고른 작성자 표시 이름만 남긴다.
 *
 * @param authorNickname 작성자 닉네임. 정하지 않았으면 null
 * @param authorName     작성자 실명. 응답에 그대로 내보내지 않는다
 * @param authorProfileImageUrl 작성자 프로필 사진 주소. 없으면 null
 */
public record ProductReviewRowDto(
        long id,
        String authorNickname,
        String authorName,
        String authorProfileImageUrl,
        int rating,
        String content,
        LocalDateTime createdAt) {

    /** 작성자는 닉네임이 있으면 닉네임, 없으면 이름을 가린 값("정○○")으로 보여준다. */
    public ProductReviewDto toDto() {
        String author = NameMasker.displayName(authorNickname, authorName);
        return new ProductReviewDto(id, author, authorProfileImageUrl, rating, content, createdAt);
    }
}
