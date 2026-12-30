package com.bigcart.server.review.dto;

import java.time.LocalDate;

/**
 * 받은 품목에 후기를 쓸 수 있는 기한. 주문 상세가 품목마다 붙인다.
 *
 * @param until 후기를 쓸 수 있는 마지막 날(한국 날짜)
 * @param open  지금 그 기한 안인지
 */
public record ReviewWriteWindowDto(LocalDate until, boolean open) {
}
