package com.ssafy.bigcart.server.membership.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.membership.dto.MembershipRowDto;
import com.ssafy.bigcart.server.membership.dto.MembershipStatusDto;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.springframework.web.multipart.MultipartFile;

/** 쇼퍼 회원권 사진 제출(F02)과 관리자 심사(M01). */
public interface MembershipService {

    /** 사진을 저장하고 PENDING 심사를 만든다. 이미 PENDING·APPROVED 면 INVALID_STATUS. 반려·만료 뒤에는 다시 낼 수 있다. */
    MembershipStatusDto submit(AuthUser user, MultipartFile image);

    /** 현재 회원권 상태. 제출한 적이 없으면 status 가 null 인 값을 준다. */
    MembershipStatusDto getMyStatus(AuthUser user);

    /** 지금 유효한 승인이 있는지. 로그인 응답과 주문 수락이 함께 쓴다. */
    boolean isApproved(long userId);

    /** 관리자 웹: 승인 대기 목록. */
    List<MembershipRowDto> getPending();

    /** 관리자 웹: 회원권 사진 파일. 신청이 없거나 심사가 끝나 파일이 지워졌으면 비어 있다. */
    Optional<Path> findPhoto(long membershipId);

    /** 관리자 웹: 승인(1년 유효). 사진 파일을 지운다. 이미 처리됐으면 false. */
    boolean approve(long membershipId, long adminId);

    /** 관리자 웹: 반려(사유 필수). 사진 파일을 지운다. 이미 처리됐으면 false. */
    boolean reject(long membershipId, long adminId, String reason);
}
