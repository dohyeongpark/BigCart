package com.bigcart.server.order.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** orders 한 행 + 매장 이름·담당 쇼퍼·품목 수·소분 방. 매퍼 조회 결과용. */
public class OrderRowDto {

    private long id;
    private long customerId;
    private Long shopperId;
    private String status;
    private String storeName;
    private String shopperName;
    private String shopperNickname;
    private String shopperPhone;
    private String address;
    private String requestNote;
    private int itemAmount;
    private int fee;
    private int deliveryFee;
    private int approvedAmount;
    private int refundAmount;
    private int itemCount;
    private LocalDateTime createdAt;
    /** 수령 완료 시각. 완료 전이거나 완료 시각이 없는 옛 주문은 null. */
    private LocalDateTime completedAt;
    private LocalDate deliveryDate;
    private LocalTime deliveryTime;
    private OrderSplitRoomDto splitRoom;

    /** 지금 기준 결제 금액 = 승인 금액 − 환불액. */
    public int currentAmount() {
        return approvedAmount - refundAmount;
    }

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public long getCustomerId() { return customerId; }
    public void setCustomerId(long customerId) { this.customerId = customerId; }
    public Long getShopperId() { return shopperId; }
    public void setShopperId(Long shopperId) { this.shopperId = shopperId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getStoreName() { return storeName; }
    public void setStoreName(String storeName) { this.storeName = storeName; }
    public String getShopperName() { return shopperName; }
    public void setShopperName(String shopperName) { this.shopperName = shopperName; }
    public String getShopperNickname() { return shopperNickname; }
    public void setShopperNickname(String shopperNickname) { this.shopperNickname = shopperNickname; }
    public String getShopperPhone() { return shopperPhone; }
    public void setShopperPhone(String shopperPhone) { this.shopperPhone = shopperPhone; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getRequestNote() { return requestNote; }
    public void setRequestNote(String requestNote) { this.requestNote = requestNote; }
    public int getItemAmount() { return itemAmount; }
    public void setItemAmount(int itemAmount) { this.itemAmount = itemAmount; }
    public int getFee() { return fee; }
    public void setFee(int fee) { this.fee = fee; }
    public int getDeliveryFee() { return deliveryFee; }
    public void setDeliveryFee(int deliveryFee) { this.deliveryFee = deliveryFee; }
    public int getApprovedAmount() { return approvedAmount; }
    public void setApprovedAmount(int approvedAmount) { this.approvedAmount = approvedAmount; }
    public int getRefundAmount() { return refundAmount; }
    public void setRefundAmount(int refundAmount) { this.refundAmount = refundAmount; }
    public int getItemCount() { return itemCount; }
    public void setItemCount(int itemCount) { this.itemCount = itemCount; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getCompletedAt() { return completedAt; }
    public void setCompletedAt(LocalDateTime completedAt) { this.completedAt = completedAt; }
    public LocalDate getDeliveryDate() { return deliveryDate; }
    public void setDeliveryDate(LocalDate deliveryDate) { this.deliveryDate = deliveryDate; }
    public LocalTime getDeliveryTime() { return deliveryTime; }
    public void setDeliveryTime(LocalTime deliveryTime) { this.deliveryTime = deliveryTime; }
    public OrderSplitRoomDto getSplitRoom() { return splitRoom; }
    public void setSplitRoom(OrderSplitRoomDto splitRoom) { this.splitRoom = splitRoom; }
}
