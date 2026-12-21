package com.ssafy.bigcart.server.shopper.dto;

/** 쇼퍼 API 가 읽는 주문 품목 한 행(order_item + product.zone·image). */
public class ShopperOrderItemRowDto {

    private long id;
    private long productId;
    private String productName;
    private int quantity;
    private int unitPrice;
    private String status;
    private String zone;
    private String image;
    private Integer receiptPrice;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public long getProductId() { return productId; }
    public void setProductId(long productId) { this.productId = productId; }
    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public int getUnitPrice() { return unitPrice; }
    public void setUnitPrice(int unitPrice) { this.unitPrice = unitPrice; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getZone() { return zone; }
    public void setZone(String zone) { this.zone = zone; }
    public String getImage() { return image; }
    public void setImage(String image) { this.image = image; }
    public Integer getReceiptPrice() { return receiptPrice; }
    public void setReceiptPrice(Integer receiptPrice) { this.receiptPrice = receiptPrice; }

    /** 단가 × 수량. */
    public int amount() {
        return Math.multiplyExact(unitPrice, quantity);
    }
}
