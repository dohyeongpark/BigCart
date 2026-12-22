package com.ssafy.bigcart.server.splitroom.dto;

/** split_room_product 한 행에 지금 상품의 이름·규격·사진과 참여 현황을 더한 것. 참여 현황은 취소되지 않은 주문만 센다. */
public record SplitRoomProductRowDto(
        long splitRoomId,
        long productId,
        String name,
        String spec,
        String imageUrl,
        int bundlePrice,
        int bundleCount,
        int unitPrice,
        int collectedCount,
        int myQuantity) {

    /** 내가 고를 수 있는 가장 큰 수량. 이미 고른 내 수량도 다시 고를 수 있다. */
    public int selectableCount() {
        return bundleCount - collectedCount + myQuantity;
    }

    public boolean isFilled() {
        return collectedCount == bundleCount;
    }

    public SplitRoomProductDto toDto() {
        return new SplitRoomProductDto(
                new SplitProductDto(productId, name, spec, imageUrl, bundlePrice, bundleCount, unitPrice),
                collectedCount, myQuantity);
    }
}
