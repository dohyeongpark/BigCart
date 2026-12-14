package com.ssafy.bigcart.server.membership.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.membership.dto.MembershipRowDto;
import com.ssafy.bigcart.server.membership.dto.MembershipStatusDto;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;

/** 쇼퍼 회원권 사진 제출(F02)과 관리자 심사(M01). */
public interface MembershipService {

    /** 사진을 저장하고 PENDING 심사를 만든다. 이미 PENDING·APPROVED 면 INVALID_STATUS. */
    MembershipStatusDto submit(AuthUser user, MultipartFile image);

    /** 최근 심사 상태. 제출한 적이 없으면 status 가 null 인 값을 준다. */
    MembershipStatusDto getMyStatus(AuthUser user);

    /** 관리자 웹: 승인 대기 목록. */
    List<MembershipRowDto> getPending();

    /** 관리자 웹: 승인. 이미 처리됐으면 false. */
    boolean approve(long membershipId, long adminId);

    /** 관리자 웹: 반려(사유 필수). 이미 처리됐으면 false. */
    boolean reject(long membershipId, long adminId, String reason);
}
