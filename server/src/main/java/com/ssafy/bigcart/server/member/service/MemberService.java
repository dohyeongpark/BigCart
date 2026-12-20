package com.ssafy.bigcart.server.member.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.member.dto.MeResponseDto;

public interface MemberService {

    MeResponseDto getMe(AuthUser user);

    /** 닉네임을 바꾼다. 규칙은 Nickname 과 같고, 다른 회원이 쓰는 닉네임이면 NICKNAME_DUPLICATED. */
    void updateNickname(AuthUser user, String nickname);

    /** 이 기기의 FCM 토큰을 저장한다. 한 사람당 마지막 기기 하나만 받고, 같은 토큰을 가진 다른 회원의 토큰은 비운다. */
    void updateFcmToken(AuthUser user, String token);
}
