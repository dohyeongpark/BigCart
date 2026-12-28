package com.bigcart.server.order.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/** orders INSERT 값. 저장 뒤 id 에 새 주문 번호가 채워진다. */
public class OrderInsertDto {

    private Long id;
    private long customerId;
    private long storeId;
    private Long splitRoomId;
    private String clientOrderKey;
    private String address;
    private double addressLat;
    private double addressLng;
    private String requestNote;
    private LocalDate deliveryDate;
    private LocalTime deliveryTime;
    private BigDecimal feeRate;
    private BigDecimal discountRate;
    private boolean surchargeApplied;
    private int itemAmount;
    private int fee;
    private int deliveryFee;
    private int approvedAmount;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public long getCustomerId() { return customerId; }
    public void setCustomerId(long customerId) { this.customerId = customerId; }
    public long getStoreId() { return storeId; }
    public void setStoreId(long storeId) { this.storeId = storeId; }
    public Long getSplitRoomId() { return splitRoomId; }
    public void setSplitRoomId(Long splitRoomId) { this.splitRoomId = splitRoomId; }
    public String getClientOrderKey() { return clientOrderKey; }
    public void setClientOrderKey(String clientOrderKey) { this.clientOrderKey = clientOrderKey; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public double getAddressLat() { return addressLat; }
    public void setAddressLat(double addressLat) { this.addressLat = addressLat; }
    public double getAddressLng() { return addressLng; }
    public void setAddressLng(double addressLng) { this.addressLng = addressLng; }
    public String getRequestNote() { return requestNote; }
    public void setRequestNote(String requestNote) { this.requestNote = requestNote; }
    public LocalDate getDeliveryDate() { return deliveryDate; }
    public void setDeliveryDate(LocalDate deliveryDate) { this.deliveryDate = deliveryDate; }
    public LocalTime getDeliveryTime() { return deliveryTime; }
    public void setDeliveryTime(LocalTime deliveryTime) { this.deliveryTime = deliveryTime; }
    public BigDecimal getFeeRate() { return feeRate; }
    public void setFeeRate(BigDecimal feeRate) { this.feeRate = feeRate; }
    public BigDecimal getDiscountRate() { return discountRate; }
    public void setDiscountRate(BigDecimal discountRate) { this.discountRate = discountRate; }
    public boolean isSurchargeApplied() { return surchargeApplied; }
    public void setSurchargeApplied(boolean surchargeApplied) { this.surchargeApplied = surchargeApplied; }
    public int getItemAmount() { return itemAmount; }
    public void setItemAmount(int itemAmount) { this.itemAmount = itemAmount; }
    public int getFee() { return fee; }
    public void setFee(int fee) { this.fee = fee; }
    public int getDeliveryFee() { return deliveryFee; }
    public void setDeliveryFee(int deliveryFee) { this.deliveryFee = deliveryFee; }
    public int getApprovedAmount() { return approvedAmount; }
    public void setApprovedAmount(int approvedAmount) { this.approvedAmount = approvedAmount; }
}
