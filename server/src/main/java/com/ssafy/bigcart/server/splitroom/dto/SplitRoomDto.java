package com.ssafy.bigcart.server.splitroom.dto;

import com.ssafy.bigcart.server.splitroom.domain.SplitRoomStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 소분 방. 다른 참여자의 이름과 주소는 넣지 않는다.
 *
 * @param products     방장이 고른 순서. 모두 차야 방이 FULL 이 된다
 * @param memberCount  주문한 사람 수. 방장도 주문해야 센다
 * @param deliveryFee  지금 참여하면 내는 배달비
 * @param closesAt     모집 마감. 배송일 0시
 * @param myOrderId    내 소분 주문 번호. 참여하지 않았으면 null
 */
public record SplitRoomDto(
        long id,
        String title,
        SplitRoomStatus status,
        SplitStoreDto store,
        List<SplitRoomProductDto> products,
        int memberCount,
        int deliveryFee,
        LocalDate deliveryDate,
        LocalDateTime closesAt,
        boolean isHost,
        Long myOrderId) {

    public static SplitRoomDto of(SplitRoomViewRowDto room, long userId, int deliveryFee) {
        return new SplitRoomDto(room.getId(), room.getTitle(), room.getStatus(),
                new SplitStoreDto(room.getStoreId(), room.getStoreName()),
                room.getProducts().stream().map(SplitRoomProductRowDto::toDto).toList(),
                room.getMemberCount(), deliveryFee,
                room.getDeliveryDate(), room.getClosesAt(),
                room.getHostId() == userId, room.getMyOrderId());
    }
}
