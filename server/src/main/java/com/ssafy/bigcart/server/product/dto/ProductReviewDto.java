package com.ssafy.bigcart.server.product.dto;

import java.time.LocalDateTime;

/**
 * 상품 상세·후기 목록의 후기 한 개. JSON 필드 이름은 안드로이드 core 의 ReviewDto 와 같다
 * (createdAt 은 서버가 더 주는 값이고 앱은 모르는 필드를 무시한다).
 *
 * @param authorNickname 작성자 닉네임. 닉네임이 없으면 이름을 첫 글자만 남기고 가린 값 (예: "정○○")
 * @param authorProfileImageUrl 작성자 프로필 사진 주소(/uploads/profile/파일명). 없으면 null
 */
public record ProductReviewDto(
        long id,
        String authorNickname,
        String authorProfileImageUrl,
        int rating,
        String content,
        LocalDateTime createdAt) {
}
