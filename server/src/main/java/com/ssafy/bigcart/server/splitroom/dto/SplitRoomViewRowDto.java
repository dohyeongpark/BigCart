package com.ssafy.bigcart.server.splitroom.dto;

/**
 * 방 한 행에 화면에 보일 매장·상품 값과 참여 현황을 더한 것. 참여 현황은 취소되지 않은 주문만 센다.
 * myOrderId 와 myQuantity 는 조회한 고객의 주문이고, 참여하지 않았으면 둘 다 null 이다.
 */
public class SplitRoomViewRowDto extends SplitRoomRowDto {

    private String storeName;
    private String productName;
    private String productSpec;
    private String productImage;
    private int memberCount;
    private int collectedCount;
    private Long myOrderId;
    private Integer myQuantity;

    public boolean isJoined() {
        return myOrderId != null;
    }

    public boolean hasOtherMembers() {
        return memberCount > (isJoined() ? 1 : 0);
    }

    /** 내가 고를 수 있는 가장 큰 수량. 이미 참여했으면 내 수량도 다시 고를 수 있다. */
    public int selectableCount() {
        return getTotalCount() - collectedCount + (isJoined() ? myQuantity : 0);
    }

    public String getStoreName() { return storeName; }
    public void setStoreName(String storeName) { this.storeName = storeName; }
    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }
    public String getProductSpec() { return productSpec; }
    public void setProductSpec(String productSpec) { this.productSpec = productSpec; }
    public String getProductImage() { return productImage; }
    public void setProductImage(String productImage) { this.productImage = productImage; }
    public int getMemberCount() { return memberCount; }
    public void setMemberCount(int memberCount) { this.memberCount = memberCount; }
    public int getCollectedCount() { return collectedCount; }
    public void setCollectedCount(int collectedCount) { this.collectedCount = collectedCount; }
    public Long getMyOrderId() { return myOrderId; }
    public void setMyOrderId(Long myOrderId) { this.myOrderId = myOrderId; }
    public Integer getMyQuantity() { return myQuantity; }
    public void setMyQuantity(Integer myQuantity) { this.myQuantity = myQuantity; }
}
