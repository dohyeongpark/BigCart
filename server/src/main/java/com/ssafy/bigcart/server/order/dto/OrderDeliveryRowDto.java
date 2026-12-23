package com.ssafy.bigcart.server.order.dto;

import com.ssafy.bigcart.server.order.domain.DeliveryRangeChecker;

/** 배송 중인 길 위의 주문 한 건 (배송지·고객·쇼퍼 사진·지난 시간). 매퍼 조회 결과용. */
public class OrderDeliveryRowDto {

    private long orderId;
    private double addressLat;
    private double addressLng;
    private double storeLat;
    private double storeLng;
    private String customerName;
    private String customerNickname;
    private String customerProfileImageUrl;
    private String shopperProfileImageUrl;
    private Long secondsSinceDeparted;
    private Long secondsSinceDelivered;

    /** 매장에서 배송지까지 직선 거리 (m). 배송 순서를 정한다. */
    public int distanceFromStoreM() {
        return DeliveryRangeChecker.distanceM(storeLat, storeLng, addressLat, addressLng);
    }

    public long getOrderId() { return orderId; }
    public void setOrderId(long orderId) { this.orderId = orderId; }
    public double getAddressLat() { return addressLat; }
    public void setAddressLat(double addressLat) { this.addressLat = addressLat; }
    public double getAddressLng() { return addressLng; }
    public void setAddressLng(double addressLng) { this.addressLng = addressLng; }
    public double getStoreLat() { return storeLat; }
    public void setStoreLat(double storeLat) { this.storeLat = storeLat; }
    public double getStoreLng() { return storeLng; }
    public void setStoreLng(double storeLng) { this.storeLng = storeLng; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerNickname() { return customerNickname; }
    public void setCustomerNickname(String customerNickname) { this.customerNickname = customerNickname; }
    public String getCustomerProfileImageUrl() { return customerProfileImageUrl; }
    public void setCustomerProfileImageUrl(String customerProfileImageUrl) { this.customerProfileImageUrl = customerProfileImageUrl; }
    public String getShopperProfileImageUrl() { return shopperProfileImageUrl; }
    public void setShopperProfileImageUrl(String shopperProfileImageUrl) { this.shopperProfileImageUrl = shopperProfileImageUrl; }
    /** 배송 출발 뒤 지난 초. */
    public Long getSecondsSinceDeparted() { return secondsSinceDeparted; }
    public void setSecondsSinceDeparted(Long secondsSinceDeparted) { this.secondsSinceDeparted = secondsSinceDeparted; }
    /** 문 앞 배달 완료 뒤 지난 초. 아직 배달하지 않았으면 null. */
    public Long getSecondsSinceDelivered() { return secondsSinceDelivered; }
    public void setSecondsSinceDelivered(Long secondsSinceDelivered) { this.secondsSinceDelivered = secondsSinceDelivered; }
}
