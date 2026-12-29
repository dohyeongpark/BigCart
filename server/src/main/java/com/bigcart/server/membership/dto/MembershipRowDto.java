package com.bigcart.server.membership.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** shopper_membership 한 행 + 쇼퍼 이름·이메일·전화(관리자 목록용). 매퍼 조회 결과용. */
public class MembershipRowDto {

    private long id;
    private long userId;
    /** 심사가 끝나면 사진 파일은 지워지고 이 주소 값만 남는다. */
    private String cardImageUrl;
    /** PENDING / APPROVED / REJECTED / EXPIRED / REVOKED. EXPIRED·REVOKED 는 DB 에 없고 조회할 때 계산한 값이다. */
    private String status;
    private String rejectReason;
    private LocalDateTime submittedAt;
    private LocalDateTime reviewedAt;
    private LocalDate validUntil;
    /** 승인 취소 사유. 취소하지 않았으면 null. */
    private String revokeReason;
    private LocalDateTime revokedAt;
    /** 승인 취소의 효력이 생기는 날. 이날부터 status 가 REVOKED 다. 취소하지 않았으면 null. */
    private LocalDate revokeEffectiveOn;
    /** 이 행을 읽은 날(DB 시계). 만료·효력일과 같은 시계로 갱신 가능일을 따질 때 쓴다. */
    private LocalDate today;
    private String userName;
    private String userEmail;
    private String userPhone;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public long getUserId() { return userId; }
    public void setUserId(long userId) { this.userId = userId; }
    public String getCardImageUrl() { return cardImageUrl; }
    public void setCardImageUrl(String cardImageUrl) { this.cardImageUrl = cardImageUrl; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getRejectReason() { return rejectReason; }
    public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }
    public LocalDateTime getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(LocalDateTime submittedAt) { this.submittedAt = submittedAt; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
    public LocalDate getValidUntil() { return validUntil; }
    public void setValidUntil(LocalDate validUntil) { this.validUntil = validUntil; }
    public String getRevokeReason() { return revokeReason; }
    public void setRevokeReason(String revokeReason) { this.revokeReason = revokeReason; }
    public LocalDateTime getRevokedAt() { return revokedAt; }
    public void setRevokedAt(LocalDateTime revokedAt) { this.revokedAt = revokedAt; }
    public LocalDate getRevokeEffectiveOn() { return revokeEffectiveOn; }
    public void setRevokeEffectiveOn(LocalDate revokeEffectiveOn) { this.revokeEffectiveOn = revokeEffectiveOn; }
    public LocalDate getToday() { return today; }
    public void setToday(LocalDate today) { this.today = today; }
    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }
    public String getUserEmail() { return userEmail; }
    public void setUserEmail(String userEmail) { this.userEmail = userEmail; }
    public String getUserPhone() { return userPhone; }
    public void setUserPhone(String userPhone) { this.userPhone = userPhone; }
}
