package com.bigcart.server.review.dto;

/** review_summary_state 한 행(상품당 하나). 행이 없는 상품은 고쳐진 적도 실패한 적도 없는 것으로 본다. */
public class ReviewSummaryStateRowDto {

    private long changeSeq;
    private long summarizedSeq;
    private int failCount;
    /** retry_after 가 아직 지나지 않았는지(DB 시계로 비교한 값). */
    private boolean waiting;

    public long getChangeSeq() { return changeSeq; }
    public void setChangeSeq(long changeSeq) { this.changeSeq = changeSeq; }
    public long getSummarizedSeq() { return summarizedSeq; }
    public void setSummarizedSeq(long summarizedSeq) { this.summarizedSeq = summarizedSeq; }
    public int getFailCount() { return failCount; }
    public void setFailCount(int failCount) { this.failCount = failCount; }
    public boolean isWaiting() { return waiting; }
    public void setWaiting(boolean waiting) { this.waiting = waiting; }
}
