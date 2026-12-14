package com.ssafy.bigcart.server.review.dto;

import java.time.LocalDateTime;

/** review_summary 테이블의 한 행(상품당 하나인 AI 요약 캐시). */
public class ReviewSummaryRowDto {

    private long productId;
    private String pros;
    private String cons;
    private String recommendedFor;
    /** 요약을 만들 때의 후기 수. 이보다 후기가 5개 이상 늘면 다시 만든다. */
    private int basedOnCount;
    private String model;
    private LocalDateTime updatedAt;

    public long getProductId() { return productId; }
    public void setProductId(long productId) { this.productId = productId; }
    public String getPros() { return pros; }
    public void setPros(String pros) { this.pros = pros; }
    public String getCons() { return cons; }
    public void setCons(String cons) { this.cons = cons; }
    public String getRecommendedFor() { return recommendedFor; }
    public void setRecommendedFor(String recommendedFor) { this.recommendedFor = recommendedFor; }
    public int getBasedOnCount() { return basedOnCount; }
    public void setBasedOnCount(int basedOnCount) { this.basedOnCount = basedOnCount; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
