package com.bigcart.server.product.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class PageResponseDtoTest {

    @Test
    void 이_페이지까지의_개수가_전체_개수_이상이면_마지막_페이지다() {
        assertThat(PageResponseDto.of(List.of(), 0, 20, 0).last()).isTrue();
        assertThat(PageResponseDto.of(List.of(), 0, 20, 20).last()).isTrue();
        assertThat(PageResponseDto.of(List.of(), 0, 20, 21).last()).isFalse();
        assertThat(PageResponseDto.of(List.of(), 1, 20, 21).last()).isTrue();
        assertThat(PageResponseDto.of(List.of(), 5, 20, 21).last()).isTrue();
    }

    @Test
    void 페이지_번호가_int_최댓값이어도_마지막_페이지로_계산한다() {
        // (page + 1) 을 int 로 먼저 더하면 음수로 넘쳐서 last 가 false 가 된다.
        assertThat(PageResponseDto.of(List.of(), Integer.MAX_VALUE, 1, 401).last()).isTrue();
        assertThat(PageResponseDto.of(List.of(), Integer.MAX_VALUE, 100, 401).last()).isTrue();
        assertThat(PageResponseDto.of(List.of(), Integer.MAX_VALUE - 1, 100, 401).last()).isTrue();
    }
}
