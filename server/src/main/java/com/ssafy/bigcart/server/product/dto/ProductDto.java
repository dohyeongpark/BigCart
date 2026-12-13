package com.ssafy.bigcart.server.product.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** product 테이블의 한 행 (두 매장 공통 상품). 데이터는 시드 SQL 로 만든다. */
public class ProductDto {

    private Long id;
    private String name;
    private String category;
    /** 쇼퍼 화면의 매장 구역: 상온, 냉장, 냉동. */
    private String zone;
    /** 한 팩의 판매 가격. kg 단가인 정육·수산은 1kg 가격. */
    private int price;
    /** 포장 용량. 예: "1.13kg", "500ml x 40" */
    private String unitDesc;
    /** unitBasis 당 가격. 예: "100g" 당 3999. 모르면 둘 다 null. */
    private Integer unitPrice;
    private String unitBasis;
    private String image;
    /** 온디바이스 검색용 태그 (쉼표로 구분). */
    private String tags;
    private int totalOrderCount;
    private BigDecimal ratingAvg;
    private int reviewCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getZone() { return zone; }
    public void setZone(String zone) { this.zone = zone; }
    public int getPrice() { return price; }
    public void setPrice(int price) { this.price = price; }
    public String getUnitDesc() { return unitDesc; }
    public void setUnitDesc(String unitDesc) { this.unitDesc = unitDesc; }
    public Integer getUnitPrice() { return unitPrice; }
    public void setUnitPrice(Integer unitPrice) { this.unitPrice = unitPrice; }
    public String getUnitBasis() { return unitBasis; }
    public void setUnitBasis(String unitBasis) { this.unitBasis = unitBasis; }
    public String getImage() { return image; }
    public void setImage(String image) { this.image = image; }
    public String getTags() { return tags; }
    public void setTags(String tags) { this.tags = tags; }
    public int getTotalOrderCount() { return totalOrderCount; }
    public void setTotalOrderCount(int totalOrderCount) { this.totalOrderCount = totalOrderCount; }
    public BigDecimal getRatingAvg() { return ratingAvg; }
    public void setRatingAvg(BigDecimal ratingAvg) { this.ratingAvg = ratingAvg; }
    public int getReviewCount() { return reviewCount; }
    public void setReviewCount(int reviewCount) { this.reviewCount = reviewCount; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
