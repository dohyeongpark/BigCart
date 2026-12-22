package com.ssafy.bigcart.server.splitroom.dto;

import java.util.List;

/**
 * 방 한 행에 매장 이름과 참여 현황, 나누는 상품을 더한 것. 참여 현황은 취소되지 않은 주문만 센다.
 * myOrderId 는 조회한 고객의 주문이고, 참여하지 않았으면 null 이다.
 */
public class SplitRoomViewRowDto extends SplitRoomRowDto {

    private String storeName;
    private int memberCount;
    private Long myOrderId;
    /** 방 쿼리와 따로 읽어 서비스가 채운다. */
    private List<SplitRoomProductRowDto> products;

    public boolean isJoined() {
        return myOrderId != null;
    }

    public boolean hasOtherMembers() {
        return memberCount > (isJoined() ? 1 : 0);
    }

    /** 모든 상품이 낱개 수만큼 딱 맞게 모였는지. */
    public boolean isFilled() {
        return products.stream().allMatch(SplitRoomProductRowDto::isFilled);
    }

    public String getStoreName() { return storeName; }
    public void setStoreName(String storeName) { this.storeName = storeName; }
    public int getMemberCount() { return memberCount; }
    public void setMemberCount(int memberCount) { this.memberCount = memberCount; }
    public Long getMyOrderId() { return myOrderId; }
    public void setMyOrderId(Long myOrderId) { this.myOrderId = myOrderId; }
    public List<SplitRoomProductRowDto> getProducts() { return products; }
    public void setProducts(List<SplitRoomProductRowDto> products) { this.products = products; }
}
