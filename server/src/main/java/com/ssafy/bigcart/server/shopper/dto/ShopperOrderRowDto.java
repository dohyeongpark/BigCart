package com.ssafy.bigcart.server.shopper.dto;

import com.ssafy.bigcart.server.splitroom.domain.SplitRoomStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 쇼퍼 API 가 읽는 주문 한 행(orders + 매장·고객·소분 방 정보). */
public class ShopperOrderRowDto {

    private long id;
    private long customerId;
    private Long shopperId;
    private String storeName;
    private BigDecimal storeLat;
    private BigDecimal storeLng;
    private int arriveRadiusM;
    private String status;
    /** 고객 실명. 응답에 그대로 내보내지 않고 닉네임이 없을 때 가려서 쓴다. */
    private String customerName;
    /** 고객 닉네임. 정하지 않았으면 null. */
    private String customerNickname;
    private String customerPhone;
    private String address;
    private BigDecimal addressLat;
    private BigDecimal addressLng;
    private String requestNote;
    private int itemAmount;
    private int approvedAmount;
    private int refundAmount;
    private Integer finalAmount;
    /** 기기가 읽은 영수증 합계(검증 없이 기록). */
    private Integer receiptTotal;
    /** 기기가 주문과 일치로 본 품목 수(검증 없이 기록). */
    private Integer receiptMatchCount;
    private int itemCount;
    /** 품목 수량의 합. 소분 주문은 품목이 하나라 그 사람이 받을 수량이다. */
    private int totalQuantity;
    private LocalDate deliveryDate;
    private String deliverySlot;
    /** 소분 방 id. 일반 주문은 null 이고, 아래 다섯 값도 비어 있다. */
    private Long splitRoomId;
    private SplitRoomStatus splitRoomStatus;
    private String splitRoomTitle;
    private String splitRoomProductName;
    private int bundlePrice;
    private int bundleCount;
    /** 상태 이력에서 SHOPPING 이 된 시각. */
    private LocalDateTime arrivedAt;
    private LocalDateTime paidAt;
    private LocalDateTime completedAt;
    private LocalDateTime createdAt;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public long getCustomerId() { return customerId; }
    public void setCustomerId(long customerId) { this.customerId = customerId; }
    public Long getShopperId() { return shopperId; }
    public void setShopperId(Long shopperId) { this.shopperId = shopperId; }
    public String getStoreName() { return storeName; }
    public void setStoreName(String storeName) { this.storeName = storeName; }
    public BigDecimal getStoreLat() { return storeLat; }
    public void setStoreLat(BigDecimal storeLat) { this.storeLat = storeLat; }
    public BigDecimal getStoreLng() { return storeLng; }
    public void setStoreLng(BigDecimal storeLng) { this.storeLng = storeLng; }
    public int getArriveRadiusM() { return arriveRadiusM; }
    public void setArriveRadiusM(int arriveRadiusM) { this.arriveRadiusM = arriveRadiusM; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerNickname() { return customerNickname; }
    public void setCustomerNickname(String customerNickname) { this.customerNickname = customerNickname; }
    public String getCustomerPhone() { return customerPhone; }
    public void setCustomerPhone(String customerPhone) { this.customerPhone = customerPhone; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public BigDecimal getAddressLat() { return addressLat; }
    public void setAddressLat(BigDecimal addressLat) { this.addressLat = addressLat; }
    public BigDecimal getAddressLng() { return addressLng; }
    public void setAddressLng(BigDecimal addressLng) { this.addressLng = addressLng; }
    public String getRequestNote() { return requestNote; }
    public void setRequestNote(String requestNote) { this.requestNote = requestNote; }
    public int getItemAmount() { return itemAmount; }
    public void setItemAmount(int itemAmount) { this.itemAmount = itemAmount; }
    public int getApprovedAmount() { return approvedAmount; }
    public void setApprovedAmount(int approvedAmount) { this.approvedAmount = approvedAmount; }
    public int getRefundAmount() { return refundAmount; }
    public void setRefundAmount(int refundAmount) { this.refundAmount = refundAmount; }
    public Integer getFinalAmount() { return finalAmount; }
    public void setFinalAmount(Integer finalAmount) { this.finalAmount = finalAmount; }
    public Integer getReceiptTotal() { return receiptTotal; }
    public void setReceiptTotal(Integer receiptTotal) { this.receiptTotal = receiptTotal; }
    public Integer getReceiptMatchCount() { return receiptMatchCount; }
    public void setReceiptMatchCount(Integer receiptMatchCount) { this.receiptMatchCount = receiptMatchCount; }
    public int getItemCount() { return itemCount; }
    public void setItemCount(int itemCount) { this.itemCount = itemCount; }
    public int getTotalQuantity() { return totalQuantity; }
    public void setTotalQuantity(int totalQuantity) { this.totalQuantity = totalQuantity; }
    public LocalDate getDeliveryDate() { return deliveryDate; }
    public void setDeliveryDate(LocalDate deliveryDate) { this.deliveryDate = deliveryDate; }
    public String getDeliverySlot() { return deliverySlot; }
    public void setDeliverySlot(String deliverySlot) { this.deliverySlot = deliverySlot; }
    public Long getSplitRoomId() { return splitRoomId; }
    public void setSplitRoomId(Long splitRoomId) { this.splitRoomId = splitRoomId; }
    public SplitRoomStatus getSplitRoomStatus() { return splitRoomStatus; }
    public void setSplitRoomStatus(SplitRoomStatus splitRoomStatus) { this.splitRoomStatus = splitRoomStatus; }
    public String getSplitRoomTitle() { return splitRoomTitle; }
    public void setSplitRoomTitle(String splitRoomTitle) { this.splitRoomTitle = splitRoomTitle; }
    public String getSplitRoomProductName() { return splitRoomProductName; }
    public void setSplitRoomProductName(String splitRoomProductName) { this.splitRoomProductName = splitRoomProductName; }
    public int getBundlePrice() { return bundlePrice; }
    public void setBundlePrice(int bundlePrice) { this.bundlePrice = bundlePrice; }
    public int getBundleCount() { return bundleCount; }
    public void setBundleCount(int bundleCount) { this.bundleCount = bundleCount; }
    public LocalDateTime getArrivedAt() { return arrivedAt; }
    public void setArrivedAt(LocalDateTime arrivedAt) { this.arrivedAt = arrivedAt; }
    public LocalDateTime getPaidAt() { return paidAt; }
    public void setPaidAt(LocalDateTime paidAt) { this.paidAt = paidAt; }
    public LocalDateTime getCompletedAt() { return completedAt; }
    public void setCompletedAt(LocalDateTime completedAt) { this.completedAt = completedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
