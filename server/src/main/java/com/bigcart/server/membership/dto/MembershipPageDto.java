package com.bigcart.server.membership.dto;

import java.util.List;

/**
 * 관리자 웹 목록의 한 쪽.
 *
 * @param page    1부터 세는 쪽 번호
 * @param hasNext 다음 쪽이 있는지
 */
public record MembershipPageDto(List<MembershipRowDto> rows, int page, boolean hasNext) {

    public boolean hasPrevious() {
        return page > 1;
    }
}
