package com.ssafy.bigcart.server.order.dto;

import java.math.BigDecimal;

/** 주문에 필요한 매장 값 (배송 반경 판정용). 매퍼 조회 결과용. */
public class OrderStoreRowDto {

    private long id;
    private BigDecimal lat;
    private BigDecimal lng;
    private int deliveryRadiusKm;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public BigDecimal getLat() { return lat; }
    public void setLat(BigDecimal lat) { this.lat = lat; }
    public BigDecimal getLng() { return lng; }
    public void setLng(BigDecimal lng) { this.lng = lng; }
    public int getDeliveryRadiusKm() { return deliveryRadiusKm; }
    public void setDeliveryRadiusKm(int deliveryRadiusKm) { this.deliveryRadiusKm = deliveryRadiusKm; }
}
