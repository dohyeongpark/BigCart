package com.bigcart.server.product.dto;

import java.util.List;

/**
 * 페이지 응답. JSON 필드 이름은 안드로이드 core 의 PageResponse 와 같다.
 * TODO: 주문 목록 등 다른 기능도 쓰게 되면 global 로 옮긴다.
 *
 * @param page 0부터 시작
 */
public record PageResponseDto<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        boolean last) {

    /** last 는 이 페이지까지의 개수가 전체 개수 이상인지다. page 가 int 최댓값이어도 넘치지 않게 long 으로 바꾼 뒤 더한다. */
    public static <T> PageResponseDto<T> of(List<T> content, int page, int size, long totalElements) {
        return new PageResponseDto<>(content, page, size, totalElements, ((long) page + 1) * size >= totalElements);
    }
}
