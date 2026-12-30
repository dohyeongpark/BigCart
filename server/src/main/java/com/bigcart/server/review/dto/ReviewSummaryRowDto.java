package com.bigcart.server.review.dto;

import java.time.LocalDateTime;

/** review_summary 테이블의 한 행(상품당 하나인 AI 요약 캐시). */
public class ReviewSummaryRowDto {

    private long productId;
    /** 제품 특징 두 문장. 줄바꿈으로 나눈다. */
    private String features;
    private String recommendedFor;
    /** 요약을 만들 때의 후기 수. 이보다 후기가 5개 이상 늘면 다시 만든다. */
    private int basedOnCount;
    private String model;
    private LocalDateTime updatedAt;
    /** 요약을 저장한 뒤 지난 시간(초). DB 시계끼리 뺀 값이다. */
    private long ageSeconds;

    public long getProductId() { return productId; }
    public void setProductId(long productId) { this.productId = productId; }
    public String getFeatures() { return features; }
    public void setFeatures(String features) { this.features = features; }
    public String getRecommendedFor() { return recommendedFor; }
    public void setRecommendedFor(String recommendedFor) { this.recommendedFor = recommendedFor; }
    public int getBasedOnCount() { return basedOnCount; }
    public void setBasedOnCount(int basedOnCount) { this.basedOnCount = basedOnCount; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
    public long getAgeSeconds() { return ageSeconds; }
    public void setAgeSeconds(long ageSeconds) { this.ageSeconds = ageSeconds; }
}
