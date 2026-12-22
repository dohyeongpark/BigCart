package com.ssafy.bigcart.server.splitroom.dto;

import com.ssafy.bigcart.server.splitroom.domain.SplitRoomStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 소분 방. 다른 참여자의 이름과 주소는 넣지 않는다.
 *
 * @param product        이름·규격·사진은 지금 상품 값, 가격과 낱개 수는 방을 만든 때의 값
 * @param memberCount    주문한 사람 수. 방장도 주문해야 센다
 * @param collectedCount 지금까지 모인 낱개 수
 * @param deliveryFee    지금 참여하면 내는 배달비
 * @param closesAt       모집 마감. 배송일 0시
 * @param myOrderId      내 소분 주문 번호. 참여하지 않았으면 null
 * @param myQuantity     내가 고른 낱개 수. 참여하지 않았으면 null
 */
public record SplitRoomDto(
        long id,
        String title,
        SplitRoomStatus status,
        SplitStoreDto store,
        SplitProductDto product,
        int memberCount,
        int collectedCount,
        int deliveryFee,
        LocalDate deliveryDate,
        LocalDateTime closesAt,
        boolean isHost,
        Long myOrderId,
        Integer myQuantity) {

    public static SplitRoomDto of(SplitRoomViewRowDto room, long userId, int deliveryFee) {
        return new SplitRoomDto(room.getId(), room.getTitle(), room.getStatus(),
                new SplitStoreDto(room.getStoreId(), room.getStoreName()),
                new SplitProductDto(room.getProductId(), room.getProductName(), room.getProductSpec(),
                        room.getProductImage(), room.getBundlePrice(), room.getTotalCount(), room.getUnitPrice()),
                room.getMemberCount(), room.getCollectedCount(), deliveryFee,
                room.getDeliveryDate(), room.getClosesAt(),
                room.getHostId() == userId, room.getMyOrderId(), room.getMyQuantity());
    }
}
