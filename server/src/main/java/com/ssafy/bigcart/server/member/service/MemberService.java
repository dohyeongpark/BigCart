package com.ssafy.bigcart.server.member.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.member.dto.MeResponseDto;

public interface MemberService {

    MeResponseDto getMe(AuthUser user);

    /** 이 기기의 FCM 토큰을 저장한다. 한 사람당 마지막 기기 하나만 받는다. */
    void updateFcmToken(AuthUser user, String token);
}
