package com.ssafy.bigcart.server.shopper.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 쇼퍼 API 가 읽는 주문 한 행(orders + 매장·고객 정보). */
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
    private String requestNote;
    private int itemAmount;
    private int approvedAmount;
    private int refundAmount;
    private Integer finalAmount;
    /** 잘라낸 영수증 이미지 경로. 한 번도 안 올렸으면 null. */
    private String receiptImageUrl;
    /** 폰이 인식한 영수증 합계(검증 없이 기록). */
    private Integer receiptTotal;
    /** 폰이 대조한 일치 품목 수(검증 없이 기록). */
    private Integer receiptMatchCount;
    private int itemCount;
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
    public String getReceiptImageUrl() { return receiptImageUrl; }
    public void setReceiptImageUrl(String receiptImageUrl) { this.receiptImageUrl = receiptImageUrl; }
    public Integer getReceiptTotal() { return receiptTotal; }
    public void setReceiptTotal(Integer receiptTotal) { this.receiptTotal = receiptTotal; }
    public Integer getReceiptMatchCount() { return receiptMatchCount; }
    public void setReceiptMatchCount(Integer receiptMatchCount) { this.receiptMatchCount = receiptMatchCount; }
    public int getItemCount() { return itemCount; }
    public void setItemCount(int itemCount) { this.itemCount = itemCount; }
    public LocalDateTime getArrivedAt() { return arrivedAt; }
    public void setArrivedAt(LocalDateTime arrivedAt) { this.arrivedAt = arrivedAt; }
    public LocalDateTime getPaidAt() { return paidAt; }
    public void setPaidAt(LocalDateTime paidAt) { this.paidAt = paidAt; }
    public LocalDateTime getCompletedAt() { return completedAt; }
    public void setCompletedAt(LocalDateTime completedAt) { this.completedAt = completedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
