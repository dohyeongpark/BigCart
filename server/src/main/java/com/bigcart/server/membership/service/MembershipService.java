package com.bigcart.server.membership.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.membership.dto.MembershipPageDto;
import com.bigcart.server.membership.dto.MembershipStatusDto;
import java.nio.file.Path;
import java.util.Optional;
import org.springframework.web.multipart.MultipartFile;

/** 쇼퍼 회원권 사진 제출(F02)과 관리자 심사·승인 취소(M01). */
public interface MembershipService {

    /**
     * 사진을 저장하고 PENDING 심사를 만든다. 반려·만료·승인 취소 뒤에는 다시 낼 수 있다.
     * 승인이 유효한 동안에는 만료가 가까워졌거나(갱신) 승인 취소가 예정돼 있을 때만 낼 수 있고, 그동안 기존 승인은 그대로 유효하다.
     * 이미 심사 중이거나 아직 갱신할 수 없으면 INVALID_STATUS, 전체 심사 대기가 상한에 닿았으면 MEMBERSHIP_REVIEW_BUSY.
     */
    MembershipStatusDto submit(AuthUser user, MultipartFile image);

    /** 현재 회원권 상태. 제출한 적이 없으면 status 가 null 인 값을 준다. */
    MembershipStatusDto getMyStatus(AuthUser user);

    /** 지금 유효한 승인이 있는지. 로그인 응답과 주문 수락이 함께 쓴다. */
    boolean isApproved(long userId);

    /** 관리자 웹: 승인 대기 목록의 한 쪽(page 는 1부터). */
    MembershipPageDto getPending(int page);

    /** 관리자 웹: 전체 승인 대기 건수. */
    int countPending();

    /** 관리자 웹: 지금 유효한 회원권 목록의 한 쪽(page 는 1부터). 취소 예정인 것이 먼저 나온다. */
    MembershipPageDto getApproved(int page);

    /** 관리자 웹: 회원권 사진 파일. 신청이 없거나 심사가 끝나 파일이 지워졌으면 비어 있다. */
    Optional<Path> findPhoto(long membershipId);

    /** 관리자 웹: 승인(1년 유효, 갱신이면 기존 만료일에서 이어서 1년). 사진 파일을 지운다. 이미 처리됐으면 false. */
    boolean approve(long membershipId, long adminId);

    /** 관리자 웹: 반려(사유 필수). 사진 파일을 지운다. 이미 처리됐으면 false. */
    boolean reject(long membershipId, long adminId, String reason);

    /**
     * 관리자 웹: 승인 취소(사유 필수). 효력은 대비 기간 뒤에 생기고 그때까지 쇼퍼는 그대로 주문을 받는다. 쇼퍼에게 바로 알린다.
     * 그 쇼퍼의 지금 회원권이 아니거나, 이미 취소했거나, 유효하지 않으면 false.
     */
    boolean revoke(long membershipId, long adminId, String reason);

    /** 관리자 웹: 승인 취소 되돌리기. 효력이 생기기 전에만 된다. 되돌릴 취소가 없으면 false. */
    boolean undoRevoke(long membershipId, long adminId);

    /** 회원 탈퇴: 그 회원의 심사 대기 건을 닫고 사진을 지운다. 알림은 보내지 않는다. 닫은 건수를 돌려준다. */
    int closePendingForWithdrawal(long userId);

    /** 심사 대기 행이 가리키지 않는 회원권 사진(저장이 실패해 남았거나 지우지 못한 것)을 지운다. 지운 파일 수를 돌려준다. */
    int cleanUpPhotos();
}
